"""Jeep Auto - panel admina (Windows).

Tylko biblioteka standardowa: mniejszy .exe i nic do instalowania. Sieć działa w osobnych
wątkach, a wyniki wracają przez kolejkę, bo tkinter wolno obsługiwać tylko z głównego wątku.
Hasło nie jest nigdzie zapisywane.
"""
import json
import queue
import threading
import time
import tkinter as tk
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from tkinter import ttk

API_KEY = "AIzaSyCbCzUUK2jVd534AOt4zr_uaZXS8O_KgRQ"
DOCS = "https://firestore.googleapis.com/v1/projects/jeep-auto-a61f2/databases/(default)/documents/devices"

ERRORS = {
    "INVALID_LOGIN_CREDENTIALS": "Zły e-mail lub hasło.",
    "EMAIL_NOT_FOUND": "Nie ma konta z tym e-mailem (krok 3 w Firebase).",
    "INVALID_PASSWORD": "Złe hasło.",
    "OPERATION_NOT_ALLOWED": "Włącz logowanie Email/Password w Firebase (krok 2).",
    "PASSWORD_LOGIN_DISABLED": "Włącz logowanie Email/Password w Firebase (krok 2).",
    "Missing or insufficient permissions.": "Brak dostępu. Sprawdź, czy w zasadach Firestore jest Twój UID (krok 5).",
}


def http(url, data=None, headers=None):
    req = urllib.request.Request(url, data=data, headers=headers or {})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        try:
            msg = json.load(e)["error"]["message"]
        except Exception:
            msg = str(e)
        raise RuntimeError(ERRORS.get(msg, msg))
    except urllib.error.URLError as e:
        raise RuntimeError("Brak połączenia: %s" % e.reason)


class Session:
    def __init__(self, email, password):
        body = json.dumps({"email": email, "password": password, "returnSecureToken": True}).encode()
        r = http("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + API_KEY,
                 body, {"Content-Type": "application/json"})
        self._store(r["idToken"], r["refreshToken"], r["expiresIn"])

    def _store(self, token, refresh, expires):
        self.id_token, self.refresh = token, refresh
        self.expires = time.time() + int(expires) - 60

    def token(self):
        if time.time() > self.expires:
            body = urllib.parse.urlencode({"grant_type": "refresh_token", "refresh_token": self.refresh}).encode()
            r = http("https://securetoken.googleapis.com/v1/token?key=" + API_KEY, body,
                     {"Content-Type": "application/x-www-form-urlencoded"})
            self._store(r["id_token"], r["refresh_token"], r["expires_in"])
        return self.id_token

    def devices(self):
        result, page = [], ""
        while True:
            url = DOCS + "?pageSize=100" + ("&pageToken=" + urllib.parse.quote(page) if page else "")
            r = http(url, headers={"Authorization": "Bearer " + self.token()})
            for d in r.get("documents", []):
                item = {k: v.get("stringValue", v.get("timestampValue", "")) for k, v in d.get("fields", {}).items()}
                item["id"] = d["name"].rsplit("/", 1)[-1]
                result.append(item)
            page = r.get("nextPageToken", "")
            if not page:
                return sorted(result, key=lambda x: x.get("updated", ""), reverse=True)


def local_time(stamp):
    try:
        return datetime.fromisoformat(stamp.replace("Z", "+00:00")).astimezone().strftime("%d.%m %H:%M")
    except ValueError:
        return stamp


class App:
    def __init__(self, root):
        self.root, self.session, self.devices, self.busy = root, None, {}, False
        self.results = queue.Queue()
        self.only_errors = tk.BooleanVar()
        root.title("Jeep Auto - panel admina")
        root.geometry("1100x700")
        self.status = ttk.Label(root, padding=6)
        self.status.pack(side="bottom", fill="x")
        self.login_view()
        self.poll()

    def run(self, work, done):
        def job():
            try:
                self.results.put((done, work(), None))
            except Exception as e:
                self.results.put((done, None, str(e)))
        self.busy = True
        threading.Thread(target=job, daemon=True).start()

    def poll(self):
        while not self.results.empty():
            done, value, error = self.results.get()
            self.busy = False
            if error:
                self.status.config(text=error)
            else:
                done(value)
        self.root.after(200, self.poll)

    def login_view(self):
        self.login = ttk.Frame(self.root, padding=40)
        self.login.pack(expand=True)
        ttk.Label(self.login, text="Zaloguj się kontem admina z Firebase").grid(columnspan=2, pady=(0, 16))
        ttk.Label(self.login, text="E-mail").grid(row=1, column=0, sticky="w")
        ttk.Label(self.login, text="Hasło").grid(row=2, column=0, sticky="w")
        email = ttk.Entry(self.login, width=34)
        password = ttk.Entry(self.login, width=34, show="•")
        email.grid(row=1, column=1, pady=4)
        password.grid(row=2, column=1, pady=4)

        def submit(_=None):
            if self.busy:
                return
            e, p = email.get().strip(), password.get()
            self.status.config(text="Logowanie…")
            self.run(lambda: Session(e, p), self.logged_in)

        ttk.Button(self.login, text="Zaloguj", command=submit).grid(row=3, column=1, sticky="e", pady=12)
        password.bind("<Return>", submit)
        email.focus()

    def logged_in(self, session):
        self.session = session
        self.login.destroy()
        bar = ttk.Frame(self.root, padding=6)
        bar.pack(fill="x")
        ttk.Button(bar, text="Odśwież", command=self.refresh).pack(side="left")
        ttk.Button(bar, text="Kopiuj raport", command=self.copy).pack(side="left", padx=6)
        ttk.Checkbutton(bar, text="Tylko błędy i ostrzeżenia", variable=self.only_errors,
                        command=self.show).pack(side="left")
        panes = ttk.PanedWindow(self.root, orient="horizontal")
        panes.pack(fill="both", expand=True)
        columns = ("name", "version", "updated", "problems")
        self.tree = ttk.Treeview(panes, columns=columns, show="headings", selectmode="browse")
        for col, title, width in zip(columns, ("Nazwa", "Wersja", "Ostatnio", "Problemy"), (130, 60, 100, 70)):
            self.tree.heading(col, text=title)
            self.tree.column(col, width=width)
        self.tree.bind("<<TreeviewSelect>>", lambda _: self.show())
        panes.add(self.tree, weight=1)
        right = ttk.Frame(panes)
        scroll = ttk.Scrollbar(right)
        scroll.pack(side="right", fill="y")
        self.text = tk.Text(right, wrap="word", font=("Consolas", 10), yscrollcommand=scroll.set)
        self.text.pack(fill="both", expand=True)
        scroll.config(command=self.text.yview)
        self.text.tag_config("bad", foreground="#c62828")
        panes.add(right, weight=3)
        self.refresh()
        self.auto()

    def auto(self):
        self.root.after(60000, self.auto)
        self.refresh()

    def refresh(self):
        if not self.busy:
            self.status.config(text="Pobieranie…")
            self.run(self.session.devices, self.loaded)

    def loaded(self, devices):
        selected = self.tree.selection()
        self.devices = {d["id"]: d for d in devices}
        self.tree.delete(*self.tree.get_children())
        for d in devices:
            self.tree.insert("", "end", iid=d["id"], values=(
                d.get("name", "?"), d.get("version", ""), local_time(d.get("updated", "")), d.get("problems", "")))
        if selected and selected[0] in self.devices:
            self.tree.selection_set(selected[0])
        self.status.config(text="Urządzeń: %d, pobrano %s" % (len(devices), datetime.now().strftime("%H:%M:%S")))

    def current(self):
        sel = self.tree.selection()
        return self.devices.get(sel[0]) if sel else None

    def show(self):
        d = self.current()
        self.text.config(state="normal")
        self.text.delete("1.0", "end")
        if d:
            self.text.insert("end", "%s | %s | Android %s | v%s\n\nSTAN\n" % (
                d.get("name"), d.get("model"), d.get("android"), d.get("version")))
            for line in d.get("checks", "").splitlines():
                self.text.insert("end", line + "\n", "bad" if line.startswith("✗") else "")
            self.text.insert("end", "\nDZIENNIK (najnowsze na górze)\n")
            for line in reversed(d.get("log", "").splitlines()):
                bad = "[BŁĄD]" in line or "[UWAGA]" in line
                if bad or not self.only_errors.get():
                    self.text.insert("end", line + "\n", "bad" if bad else "")
        self.text.config(state="disabled")

    def copy(self):
        if self.current():
            self.root.clipboard_clear()
            self.root.clipboard_append(self.text.get("1.0", "end"))
            self.status.config(text="Skopiowano raport")


if __name__ == "__main__":
    window = tk.Tk()
    App(window)
    window.mainloop()

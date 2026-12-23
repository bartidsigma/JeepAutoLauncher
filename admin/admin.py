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
import sys
from tkinter import font as tkfont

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


def http(url, data=None, headers=None, method=None):
    req = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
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

    def update(self, device):
        """Zapisuje polecenie aktualizacji; telefon odczyta je przy najbliższym połączeniu z bazą."""
        body = {"fields": {"updateAt": {"timestampValue": datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%SZ")}}}
        url = DOCS.replace("/devices", "/commands") + "/" + urllib.parse.quote(device)
        http(url, json.dumps(body).encode(),
             {"Authorization": "Bearer " + self.token(), "Content-Type": "application/json"}, "PATCH")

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


BG, PANEL, CARD, LINE = "#0E1116", "#12161D", "#171B22", "#262C37"
TEXT, DIM, ACCENT, OK, WARN, BAD = "#F2F5F9", "#8A94A6", "#4C7DFF", "#3DDC97", "#FFB020", "#FF6B7A"
FONT = "Segoe UI" if sys.platform == "win32" else "Inter"


def label(parent, text="", size=10, color=TEXT, bold=False, **kw):
    kw.setdefault("bg", parent["bg"])
    return tk.Label(parent, text=text, fg=color, font=(FONT, size, "bold" if bold else "normal"), anchor="w", **kw)


class Button(tk.Canvas):
    """Zaokrąglony przycisk rysowany na Canvas: zwykły tk.Button na Windows wygląda jak z lat 90."""

    def __init__(self, parent, text, command, color="#232A36"):
        f = tkfont.Font(family=FONT, size=10, weight="bold")
        w, h, r = f.measure(text) + 36, f.metrics("linespace") + 18, 12
        super().__init__(parent, width=w, height=h, bg=parent["bg"], highlightthickness=0, cursor="hand2")
        pts = [r, 0, w - r, 0, w, 0, w, r, w, h - r, w, h, w - r, h, r, h, 0, h, 0, h - r, 0, r, 0, 0]
        self.create_polygon(pts, smooth=True, fill=color)
        self.create_text(w / 2, h / 2, text=text, fill=TEXT, font=f)
        self.bind("<Button-1>", lambda _: command())


class Scroll(tk.Frame):
    def __init__(self, parent, bg, width):
        super().__init__(parent, bg=bg)
        canvas = tk.Canvas(self, bg=bg, highlightthickness=0, width=width)
        canvas.pack(fill="both", expand=True)
        self.body = tk.Frame(canvas, bg=bg)
        win = canvas.create_window(0, 0, window=self.body, anchor="nw")
        canvas.bind("<Configure>", lambda e: canvas.itemconfig(win, width=e.width))
        self.body.bind("<Configure>", lambda _: canvas.config(scrollregion=canvas.bbox("all")))

        def wheel(e):
            if self.body.winfo_height() > canvas.winfo_height():
                canvas.yview_scroll(-1 if e.delta > 0 else 1, "units")
        self.bind("<Enter>", lambda _: canvas.bind_all("<MouseWheel>", wheel))
        self.bind("<Leave>", lambda _: canvas.unbind_all("<MouseWheel>"))


class App:
    def __init__(self, root):
        self.root, self.session, self.devices, self.busy = root, None, {}, False
        self.selected, self.shown, self.only_errors = None, None, False
        self.results = queue.Queue()
        root.title("Jeep Auto – panel admina")
        root.geometry("1180x800")
        root.minsize(980, 680)
        root.configure(bg=BG)
        self.status = label(root, color=DIM, size=9, padx=16, pady=6)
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
                self.status.config(text=error, fg=BAD)
            else:
                done(value)
        self.root.after(200, self.poll)

    def entry(self, parent, title, **kw):
        label(parent, title, 9, DIM).pack(fill="x", pady=(14, 4))
        e = tk.Entry(parent, bg="#10141A", fg=TEXT, insertbackground=TEXT, relief="flat", font=(FONT, 11),
                     width=30, highlightthickness=1, highlightbackground=LINE, highlightcolor=ACCENT, **kw)
        e.pack(fill="x", ipady=8)
        return e

    def login_view(self):
        self.login = tk.Frame(self.root, bg=CARD, padx=40, pady=36, highlightthickness=1, highlightbackground=LINE)
        self.login.place(relx=.5, rely=.46, anchor="center")
        label(self.login, "Jeep Auto", 22, bold=True).pack(fill="x")
        label(self.login, "Panel administratora", 11, DIM).pack(fill="x", pady=(0, 10))
        email = self.entry(self.login, "E-mail")
        password = self.entry(self.login, "Hasło", show="•")

        def submit(_=None):
            if self.busy:
                return
            e, p = email.get().strip(), password.get()
            self.status.config(text="Logowanie…", fg=DIM)
            self.run(lambda: Session(e, p), self.logged_in)

        Button(self.login, "Zaloguj się", submit, ACCENT).pack(anchor="e", pady=(22, 0))
        password.bind("<Return>", submit)
        email.focus()

    def logged_in(self, session):
        self.session = session
        self.login.destroy()
        side = tk.Frame(self.root, bg=PANEL)
        side.pack(side="left", fill="y")
        label(side, "Jeep Auto", 16, bold=True, padx=18).pack(fill="x", pady=(18, 0))
        label(side, "Urządzenia", 9, DIM, padx=18).pack(fill="x", pady=(0, 10))
        self.list = Scroll(side, PANEL, 290)
        self.list.pack(fill="both", expand=True)
        self.main = tk.Frame(self.root, bg=BG, padx=24, pady=18)
        self.main.pack(side="left", fill="both", expand=True)
        self.refresh()
        self.auto()

    def auto(self):
        self.root.after(60000, self.auto)
        self.refresh()

    def refresh(self):
        if not self.busy:
            self.status.config(text="Pobieranie…", fg=DIM)
            self.run(self.session.devices, self.loaded)

    def loaded(self, devices):
        self.devices = {d["id"]: d for d in devices}
        if self.selected not in self.devices:
            self.selected = devices[0]["id"] if devices else None
        self.draw_list()
        if self.devices.get(self.selected) != self.shown or not self.shown:
            self.show()
        self.status.config(text="Urządzeń: %d · pobrano %s" % (len(devices), datetime.now().strftime("%H:%M:%S")), fg=DIM)

    def draw_list(self):
        for w in self.list.body.winfo_children():
            w.destroy()
        for key, d in self.devices.items():
            card = tk.Frame(self.list.body, bg=CARD, padx=14, pady=10, cursor="hand2", highlightthickness=1,
                            highlightbackground=ACCENT if key == self.selected else LINE)
            card.pack(fill="x", padx=12, pady=4)
            n = d.get("problems", "0")
            label(card, d.get("name", "?"), 12, bold=True).pack(fill="x")
            label(card, d.get("model", ""), 9, DIM).pack(fill="x")
            label(card, ("● OK" if n == "0" else "● Do sprawdzenia: " + n) + "   " + local_time(d.get("updated", "")),
                  9, OK if n == "0" else WARN).pack(fill="x", pady=(4, 0))
            for w in [card] + card.winfo_children():
                w.bind("<Button-1>", lambda _, k=key: self.select(k))

    def select(self, key):
        self.selected = key
        self.draw_list()
        self.show()

    def show(self):
        for w in self.main.winfo_children():
            w.destroy()
        d = self.shown = self.devices.get(self.selected)
        if not d:
            label(self.main, "Brak urządzeń. Włącz wysyłanie w aplikacji na telefonie.", 12, DIM).pack(expand=True)
            return
        top = tk.Frame(self.main, bg=BG)
        top.pack(fill="x")
        Button(top, "Odśwież", self.refresh, ACCENT).pack(side="right")
        Button(top, "Kopiuj raport", self.copy).pack(side="right", padx=8)
        Button(top, "Zaktualizuj telefon", self.send_update).pack(side="right")
        label(top, d.get("name", "?"), 22, bold=True).pack(side="left")
        tiles = tk.Frame(self.main, bg=BG)
        tiles.pack(fill="x", pady=14)
        n = d.get("problems", "0")
        values = [("Problemy", n, OK if n == "0" else WARN), ("Wersja", d.get("version", ""), TEXT),
                  ("Android", d.get("android", ""), TEXT), ("Ostatni kontakt", local_time(d.get("updated", "")), TEXT)]
        for i, (title, value, color) in enumerate(values):
            tile = tk.Frame(tiles, bg=CARD, padx=16, pady=10)
            tile.grid(row=0, column=i, sticky="nsew", padx=(0 if i == 0 else 8, 0))
            tiles.columnconfigure(i, weight=1, uniform="t")
            label(tile, title, 9, DIM).pack(fill="x")
            label(tile, value, 17, color, True).pack(fill="x")
        grid = tk.Frame(self.main, bg=CARD, padx=16, pady=10)
        grid.pack(fill="x")
        checks = sorted(d.get("checks", "").splitlines(), key=lambda x: x.startswith("✓"))
        half = (len(checks) + 1) // 2
        for i, line in enumerate(checks):
            title, _, detail = line[2:].partition("\t")
            cell = tk.Frame(grid, bg=CARD)
            cell.grid(row=i % half, column=i // half, sticky="w", pady=1)
            label(cell, "●", 10, OK if line.startswith("✓") else BAD).pack(side="left")
            label(cell, title, 10).pack(side="left", padx=(6, 8))
            label(cell, detail[:30], 9, DIM).pack(side="left")
        grid.columnconfigure((0, 1), weight=1, uniform="c")
        bar = tk.Frame(self.main, bg=BG)
        bar.pack(fill="x", pady=(14, 8))
        label(bar, "Dziennik", 13, bold=True).pack(side="left")
        for text, value in (("Problemy", True), ("Wszystko", False)):
            Button(bar, text, lambda v=value: self.filter(v),
                   ACCENT if self.only_errors == value else "#232A36").pack(side="right", padx=(8, 0))
        self.text = tk.Text(self.main, bg=CARD, fg=TEXT, relief="flat", wrap="word", font=(FONT, 10),
                            padx=14, pady=10, spacing1=3, spacing3=3, highlightthickness=0, height=5)
        self.text.pack(fill="both", expand=True)
        for tag, color in (("t", DIM), ("[OK]", OK), ("[INFO]", ACCENT), ("[UWAGA]", WARN), ("[BŁĄD]", BAD)):
            self.text.tag_config(tag, foreground=color)
        for line in reversed(d.get("log", "").splitlines()):
            parts = line.split(" ", 3)
            if len(parts) < 4 or (self.only_errors and parts[2] not in ("[UWAGA]", "[BŁĄD]")):
                continue
            self.text.insert("end", parts[0] + " " + parts[1] + "   ", "t")
            self.text.insert("end", parts[2].strip("[]").ljust(7) + "  ", parts[2])
            self.text.insert("end", parts[3] + "\n")
        self.text.config(state="disabled")

    def send_update(self):
        if self.busy or not self.shown:
            return
        device = self.shown["id"]
        self.status.config(text="Wysyłam polecenie…", fg=DIM)
        self.run(lambda: self.session.update(device), lambda _: self.status.config(
            text="Polecenie wysłane. Telefon wykona je przy najbliższym połączeniu (zwykle do 3 godzin), "
                 "jeśli ma włączone zdalne aktualizacje.", fg=OK))

    def filter(self, value):
        self.only_errors = value
        self.show()

    def copy(self):
        d = self.shown
        self.root.clipboard_clear()
        self.root.clipboard_append("%s | %s | v%s\n%s\n\n%s" % (
            d.get("name"), d.get("model"), d.get("version"), d.get("checks"), d.get("log")))
        self.status.config(text="Skopiowano raport", fg=OK)


def windows_setup(before, window=None):
    """Ostry tekst na skalowanych ekranach i ciemny pasek tytułu (tylko Windows)."""
    if sys.platform != "win32":
        return
    try:
        import ctypes
        if before:
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        else:
            window.update()
            hwnd = ctypes.windll.user32.GetParent(window.winfo_id())
            on = ctypes.c_int(1)
            ctypes.windll.dwmapi.DwmSetWindowAttribute(hwnd, 20, ctypes.byref(on), 4)
    except Exception:
        pass


if __name__ == "__main__":
    windows_setup(True)
    window = tk.Tk()
    App(window)
    windows_setup(False, window)
    window.mainloop()

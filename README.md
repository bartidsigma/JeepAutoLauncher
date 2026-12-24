# Jeep Auto Launcher v1.9.0

Aplikacja na Androida, która po połączeniu telefonu z Bluetooth samochodu sama uruchamia Spotify, Yanosika i nawigację, a po wyjściu z auta zamyka Yanosika. Powstała z myślą o Jeepie Compass z Android Auto, ale działa z każdym autem, które łączy się z telefonem przez Bluetooth.

## Funkcje

**Automatyczny start po połączeniu z autem**
Gdy telefon połączy się z wybranym autem, aplikacja uruchamia po kolei Spotify, Yanosika i nawigację (Mapy Google). Każdą z tych aplikacji możesz osobno włączyć lub wyłączyć. Samochód zgłasza zwykle kilka połączeń naraz (audio, telefon), więc start następuje najwyżej raz na minutę.

**Automatyczny cel nawigacji**
Dwie niezależne reguły (np. rano do pracy, po południu do domu). Każda ma:
- przedział godzin, także przechodzący przez północ,
- opcję „tylko dni robocze" (pn–pt),
- adres lub współrzędne celu.

Jeśli w podanych godzinach nie ma aktywnej trasy, Mapy od razu ruszają do celu. Trwającą trasę aplikacja nie nadpisuje. Wykrywa ją po powiadomieniu nawigacji Map (wymaga dostępu do powiadomień, patrz niżej).

**Podpowiedzi adresów**
Podczas wpisywania celu pod polem pojawiają się pasujące adresy. Wybranie jednego zapisuje dokładne współrzędne, więc nawigacja trafia w to samo miejsce, które widziałeś na liście. Komunikat pod polem mówi, czy adres został znaleziony. Można też wpisać współrzędne z kropką, np. `51.7592,19.4560`.

**Zamknięcie Yanosika po wyjściu z auta**
Po rozłączeniu z autem aplikacja najpierw prosi system o zakończenie procesów Yanosika w tle, a potem (jeśli włączone są ułatwienia dostępu) otwiera jego ekran w Ustawieniach i klika „Wymuś zatrzymanie". Zwykła aplikacja nie może zamknąć innej w żaden prostszy sposób. Szczegóły i ograniczenia niżej.

**Praca przy wyłączonym ekranie**
Na czas startu aplikacja krótko trzyma procesor na chodzie, żeby sekwencja uruchamiania nie urwała się po zgaszeniu ekranu. Opcjonalnie wybudza ekran na kilka sekund. Jeśli telefon jest zablokowany w chwili rozłączenia, zamknięcie Yanosika czeka na odblokowanie (do 3 godzin).

**Play w Spotify (eksperymentalne)**
Po uruchomieniu Spotify aplikacja wysyła polecenie „odtwarzaj". Działa zależnie od tego, czy Spotify zdążył wystartować.

**Diagnostyka**
W sekcji „Samochód" widać ostatnie zdarzenie Bluetooth: połączono lub rozłączono, nazwę urządzenia, jego adres i godzinę. Przyciski w sekcji „Test" pozwalają sprawdzić uruchamianie i zamykanie bez wsiadania do auta.

## Panel admina

Dotknij 7 razy szybko nagłówka na górze ekranu. Panel pokazuje stan uprawnień, serwisów i aplikacji, wynik ostatniego zatrzymania Yanosika oraz dziennik zdarzeń i błędów, który można skopiować lub udostępnić. Można w nim też zmienić nazwę użytkownika. Wyłącza się go przełącznikiem na górze panelu. Dziennik zostaje na telefonie, chyba że go udostępnisz albo zgodzisz się na wysyłanie diagnostyki.

## Panel zdalny (Windows)

`JeepAutoAdmin-v….exe` z zakładki **Releases** pokazuje administratorowi stan uprawnień i dzienniki telefonów, których właściciele wyrazili na to zgodę. Logowanie e-mailem i hasłem konta administratora z Firebase. Windows może ostrzec przed niepodpisanym programem.

## Aktualizacje

Przycisk **Automatycznie aktualizuj** sprawdza najnowsze wydanie, a jeśli jest nowsze, pobiera je, instaluje i otwiera aplikację ponownie. Za pierwszym razem trzeba zezwolić aplikacji na instalowanie pakietów, a system może poprosić o potwierdzenie. Po włączeniu **Zdalnych aktualizacji** (domyślnie wyłączone) administrator może zlecić to samo z panelu Windows.

W panelu admina 7 dotknięć nagłówka otwiera logowanie administratora z tym samym podglądem co program Windows.

## Wymagania

- Android 10 lub nowszy (projekt przygotowany z myślą o Androidzie 16).
- Zainstalowane aplikacje, które mają być uruchamiane: Mapy Google, Yanosik, Spotify.
- Auto sparowane z telefonem przez Bluetooth.

## Instalacja

Pobierz najnowszy plik `.apk` z zakładki **Releases** i zainstaluj go. Android poprosi o zgodę na instalację z nieznanych źródeł dla przeglądarki lub menedżera plików, z którego instalujesz. Kolejne wersje instalują się jako zwykła aktualizacja, z zachowaniem ustawień i uprawnień.

## Konfiguracja krok po kroku

1. **Uprawnienia.** W sekcji „Uprawnienia" przy każdej pozycji, która ma bursztynową kropkę, dotknij „Przyznaj" i zezwól w ustawieniach systemu. Kropka robi się zielona, gdy uprawnienie działa.
2. **Auto.** W sekcji „Samochód" dotknij „Wybierz auto z listy" i wskaż swoje auto spośród sparowanych urządzeń.
3. **Aplikacje.** W sekcji „Po połączeniu" włącz to, co ma się uruchamiać.
4. **Zamknięcie Yanosika.** W sekcji „Po wyjściu z auta" włącz „Zamknij Yanosika" (wymaga ułatwień dostępu).
5. **Cele nawigacji.** W sekcji „Automatyczny cel nawigacji" włącz regułę, ustaw godziny, wpisz adres i wybierz podpowiedź z listy.
6. **Automatyka.** Upewnij się, że przełącznik „Automatyka" w nagłówku jest włączony.
7. **Test.** Dotknij „Uruchom teraz", żeby zobaczyć, czy wszystko startuje.

### Uprawnienia

| Uprawnienie | Po co |
|---|---|
| Bluetooth | Wykrycie połączenia i rozłączenia z autem oraz lista sparowanych urządzeń. |
| Wyświetlanie nad innymi aplikacjami | Android blokuje uruchamianie aplikacji z tła. Z tym uprawnieniem aplikacja na kilka sekund pokazuje niewidoczne okienko 1×1 px, co pozwala je ominąć. |
| Dostęp do powiadomień | Sprawdzenie, czy Mapy mają trwającą nawigację. Bez niego aplikacja zakłada, że trasy nie ma. |
| Bez ograniczeń baterii | Zapobiega uśpieniu odbiornika Bluetooth przez system oszczędzania energii. |
| Ułatwienia dostępu | Kliknięcie „Wymuś zatrzymanie" dla Yanosika. Serwis reaguje tylko na okna Ustawień. |

### Android 13 i nowszy: ustawienia z ograniczeniami

Dla aplikacji zainstalowanych spoza Sklepu Play system może wyszarzać opcję włączenia ułatwień dostępu. Wejdź w **Ustawienia → Aplikacje → Jeep Auto**, w menu ⋮ w prawym górnym rogu wybierz **Zezwól na ustawienia z ograniczeniami** i wróć do włączania ułatwień dostępu.

### Oppo / ColorOS

Nakładka ColorOS bywa agresywna wobec aplikacji w tle. W **Ustawienia → Aplikacje → Jeep Auto** włącz autostart oraz ustaw zużycie baterii na „Bez ograniczeń".

## Bateria

Aplikacja nie ma żadnej usługi działającej w tle i niczego nie odpytuje. System budzi ją tylko w chwili połączenia lub rozłączenia Bluetooth, na kilka sekund. Blokady procesora trwają dokładnie tyle co sekwencja startu (kilka–kilkanaście sekund), a wybudzenie ekranu najwyżej 6 sekund. Serwisy dostępu do powiadomień i ułatwień dostępu są podpięte stale, ale praktycznie nic nie robią: ułatwienia reagują tylko na okna Ustawień i tylko gdy czeka zadanie zamknięcia Yanosika. Zdecydowanie większe zużycie generują uruchamiane aplikacje (GPS w Mapach i Yanosiku, Spotify) niż sama aplikacja. Realne zużycie sprawdzisz w Ustawienia → Bateria.

## Prywatność

- Ustawienia, w tym cele nawigacji, są zapisane na telefonie.
- Wysyłanie diagnostyki jest wyłączone, dopóki nie wyrazisz zgody. Po zgodzie do bazy Google Firebase trafiają: nazwa użytkownika, model telefonu, wersja Androida i aplikacji, stan uprawnień, nazwy i adresy urządzeń Bluetooth oraz dziennik zdarzeń i błędów. Czyta je tylko administrator. Wyłączysz to i usuniesz dane w panelu admina.
- Podpowiedzi adresów obsługuje wbudowany mechanizm Androida (Geocoder).
- Z powiadomień aplikacja sprawdza wyłącznie, czy Mapy mają trwającą nawigację.
- Serwis ułatwień dostępu służy tylko do zamknięcia Yanosika.

## Rozwiązywanie problemów

| Objaw | Możliwa przyczyna i co zrobić |
|---|---|
| Po połączeniu z autem nic się nie dzieje | Sprawdź linię „Ostatnie zdarzenie" w sekcji „Samochód". Jeśli jest pusta lub dotyczy innego urządzenia, wybierz właściwe auto z listy i sprawdź uprawnienie Bluetooth. Włącz „Automatykę" w nagłówku i ustaw baterię na „Bez ograniczeń". Na Oppo włącz też autostart. |
| Zdarzenie jest widoczne, ale aplikacje się nie otwierają | Brakuje uprawnienia „Wyświetlanie nad innymi aplikacjami" albo system blokuje start z tła. Przy zablokowanym telefonie z PIN-em Android nie pokaże aplikacji na ekranie telefonu, choć usługi w tle (np. nawigacja na ekranie Android Auto) mogą działać. |
| Mapy nie ruszają do celu | Sprawdź, czy reguła jest włączona, czy bieżąca godzina i dzień mieszczą się w ustawieniach oraz czy adres jest wpisany. Jeśli Mapy mają trwającą trasę, aplikacja jej nie zmienia. |
| Brak podpowiedzi adresów | Podpowiedzi wymagają usług Google na telefonie i połączenia z internetem. Gdy są niedostępne, pole pokaże komunikat, a adres trafi do Map w takiej postaci, w jakiej go wpisano. |
| „Nie znaleziono takiego adresu" | Sprawdź pisownię, dopisz miejscowość albo wpisz współrzędne. |
| Yanosik się nie zamyka | Włącz „Ułatwienia dostępu" (przy wyszarzonej opcji zobacz ustawienia z ograniczeniami wyżej). Przy zablokowanym ekranie zadanie czeka na odblokowanie. Powrót do auta odwołuje zamknięcie. Nazwy przycisków mogą się różnić w niektórych nakładkach systemu. |
| Spotify nie gra od razu | Opcja „Play w Spotify" jest eksperymentalna. Upewnij się, że jesteś zalogowany w Spotify i że aplikacja zdążyła wystartować. |
| „Aplikacja nie została zainstalowana" | Wersje starsze niż 1.3.0 były podpisane innym kluczem. Odinstaluj taką wersję i zainstaluj aktualną. Od tej wersji aktualizacje instalują się na wierzch. |

## Ograniczenia

- Android nie pozwala zwykłej aplikacji zamknąć innej bez roota. Dlatego zamknięcie Yanosika opiera się na klikaniu w Ustawieniach i wymaga włączonego, odblokowanego ekranu.
- Przy ekranie blokady z PIN-em system nie pozwala aplikacjom trzecim wyświetlać się nad blokadą.
- Wykrywanie trasy opiera się na powiadomieniu Map Google. Inne aplikacje nawigacyjne nie są obsługiwane.

## Dla programistów

Kotlin, bez zewnętrznych bibliotek, minSdk 29, targetSdk 35. Budowanie odbywa się automatycznie w GitHub Actions, a podpisany plik `.apk` trafia do zakładki Releases.

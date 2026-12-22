<p align="center"><img src="docs/icon.png" alt="reFunkZero" width="96"></p>

# reFunkZero – Handbuch (Version 0.0.4)

## 1. Installation und Berechtigungen

1. Fertige APK von den [Releases](https://github.com/bagueDev/reFunkZero/releases/latest)
   laden (oder selbst bauen, siehe [README](README.md)) und aufs Handy bringen:
   per Antippen mit erlaubter „Installation aus unbekannten Quellen“ oder per
   `adb install -r`.
2. Beim ersten Start fragt Android nach Berechtigungen. Wofür sie da sind:

| Berechtigung | Wofür |
|---|---|
| Standort | Android verlangt sie für WLAN-, BLE- und Mobilfunk-Scans und für GPS |
| Kamera | IR-Kamera-Vorschau (kein Speichern) |
| Mikrofon | Schallpegel und Frequenzbild (keine Aufnahme) |
| Speicher | CSV-/KML-Export |
| NFC, IR, Bluetooth, WLAN | die jeweiligen Tabs |
| Internet | nur für die Web-Ansicht im Heimnetz und den DNS-Log |

Standort, NFC und Bluetooth müssen in den Android-Einstellungen eingeschaltet
sein, sonst bleibt der jeweilige Tab leer.

## 2. Bedienung

Oben die Tab-Leiste (WLAN … Sensor), rechts oben das Menü ⋮ mit **Web-Ansicht**,
**Dunkles Design** (Umschalten zwischen hell und dunkel, wird gemerkt) und der Export-Knopf. Im Querformat wandern die Bedienelemente nach links, die
Grafik nach rechts; die Leisten blenden sich nach einigen Sekunden aus und
kommen über den runden Knopf unten rechts zurück. Gemessen wird nur im
gerade offenen Tab.

## 3. Die Tabs

### WLAN
Liste aller Netze mit dBm, Kanal, Frequenz und Band, darunter ein Kanalgraph.
Der **WLAN-Wächter** meldet auffällige Änderungen. Nützlich, um den besten Kanal
für den eigenen Router zu finden.

### GPS
<p align="center"><img src="docs/screenshots/gps.png" alt="GPS-Himmelsansicht" width="260"></p>

Himmelsansicht der Satelliten (Norden oben), Zahl der sichtbaren und der im Fix
genutzten Satelliten. Drinnen gibt es meist keinen Fix, das ist normal.

- **Zeit bis Fix:** Nach dem ersten Fix zeigt die App, wie lange er gedauert hat, mit
  grober Einordnung (bis 10 s Heißstart, bis 40 s Warmstart, sonst Kaltstart) und dem
  Zeitpunkt. Gemerkt wird nur Dauer und Zeit, nie die Position.
- **A-GPS-Daten aktualisieren:** Fordert beim GPS-Anbieter aktuelle Zeit- und
  Satellitenhilfsdaten an (Zeit-Injektion und XTRA). Das verkürzt den nächsten Start,
  braucht Internet und wirkt nur, wenn der Chip es unterstützt. „Angefordert“ heißt:
  Android hat den Befehl angenommen, nicht, dass sich der Start nachweislich verkürzt
  hat. Die Hilfsdaten selbst hält der GPS-Chip bzw. Android, nicht die App.

### NFC
Tag ans Handy-Rückteil halten: Typ, UID und NDEF-Inhalt werden angezeigt, ein
Verlauf merkt sich die letzten Tags.
- **Schreiben** geht nur bei NTAG/Ultralight-Tags, vorhandene Daten werden nur
  mit gesetzter Überschreiben-Checkbox ersetzt.
- MIFARE Classic wird nie formatiert, es wird kein Schreibschutz gesetzt.
- Bankkarten werden nicht ausgelesen, es werden keine Befehle an Karten gesendet.

**NFC-Postkarte:** „Auf Tag schreiben“ → **Postkarte**. Absender (optional) und Nachricht
eintippen, das Datum trägt die App automatisch ein. Gespeichert wird ein einziger
Text-Eintrag (UTF-8, Sprache „de“), z. B.:

    Von: Anna
    Datum: 15.12.2026

    Hallo! Schön, dass du da warst.

Ein Zähler zeigt die Größe in Byte. Zum Vergleich: NTAG213 fasst etwa 137 Byte, NTAG215
etwa 492, NTAG216 etwa 868. Zum Lesen den Tag einfach ans Handy halten, die Postkarte
erscheint im NFC-Tab, jedes Handy mit NFC zeigt den Text ebenfalls an. Schreiben
funktioniert nur auf leere oder freigegebene NTAG-/Ultralight-Tags, nicht auf Bankkarten.
Das Schreiben auf einen echten Tag ist mit dem Note 4 getestet.
Wichtig: Jeder mit einem NFC-Handy kann den Text lesen, schreibe nichts Geheimes hinein.

**Visitenkarte:** „Visitenkarte …“ öffnet Felder für Name, Telefon, E-Mail,
Webseite und Firma; nur der Name ist Pflicht. **Auf Tag** schreibt den Kontakt (vCard) auf
einen NFC-Tag, **QR-Code** zeigt ihn auf dem Display. Unter den Feldern steht, auf welche
Tags die Karte passt und ob sie für den QR-Code kurz genug ist (bis 180 Byte).
Für den Tag gibt es zwei Arten:
- **Für alle Handys (Link):** öffnet eine kleine Kontaktseite mit „Kontakt speichern“, auch auf
  iPhones, die Links von Tags ohne Zusatz-App lesen. Braucht Internet. Die Angaben stehen im
  Link hinter dem `#`; diesen Teil schickt der Browser nicht an den Server.
- **Nur für Android (ohne Internet):** schreibt den Kontakt direkt auf den Tag. iPhones
  reagieren darauf nicht von selbst.

Der QR-Code enthält immer den Kontakt selbst. QR-Code und Kontaktseite wurden mit einem iPhone
geprüft, der Kontakt ließ sich speichern.
Soll ein Tag direkt zu einer Webseite, einem Kanal oder einer Telefonnummer führen, nimm
stattdessen „Auf Tag schreiben …“ → **Link**; dann steht nur diese Adresse auf dem Tag.

Die Angaben bleiben auf
dem Handy gespeichert; zum Löschen alle Felder leeren und den Dialog schließen. Wer den Tag oder Code liest, sieht alles, was darauf steht.

**Warum nicht auf Bankkarten?** Eine Bank- oder Kreditkarte enthält einen geschützten
Chip (Secure Element). Seine Daten lassen sich ohne die Schlüssel der Bank weder
überschreiben noch umprogrammieren, und die App versucht es nicht. Wer eine
Postkarte im Kartenformat will, kauft leere NFC-Karten (NTAG213/215, wenige Cent bis
ein Euro pro Stück).

### BLE
Radar der Bluetooth-LE-Geräte in der Nähe nach Signalstärke (nah/fern). Bekannte
Tracker-Typen werden markiert. Es werden keine Geräte gekoppelt oder verbunden.

### Mobil
Aktuelle Mobilfunk-Technik und Signalstärke samt Nachbarzellen, mit Zell-ID, LAC
und MCC/MNC. Das ist nur Beobachten (kein Senden, keine Funktion eines
IMSI-Catchers). In der Web-Ansicht werden die Zell-Kennungen weggelassen, im
CSV-Export stehen sie mit drin.

### Netz
Vier Ansichten:
- **Jetzt** – aktive Verbindungen mit App-Namen und Ziel.
- **Pro App** – dieselben Verbindungen nach App gruppiert.
- **Log** – Verlauf auch beendeter Verbindungen. Namen-Schalter (Rückwärts-DNS)
  ist optional und standardmäßig aus.
- **DNS** – Namensanfragen mitschreiben. Dafür „DNS-Log starten“ antippen, den
  Erklärdialog mit „Weiter“ bestätigen und die VPN-Anfrage von Android erlauben
  (Schlüssel-Symbol in der Statusleiste = läuft). Nur DNS-Verkehr läuft durch den
  lokalen VPN, alles andere nicht. Mit **Sperren** werden bekannte Werbe- und
  Tracking-Domains blockiert; ein Antippen eines Eintrags sperrt oder gibt ihn frei.
  Rückwärtsabfragen erscheinen als „Wer ist 8.8.4.4? → dns.google“.

Grenzen: keine Zuordnung zu Apps (Android 6), Apps mit eigenem verschlüsseltem
DNS (DoH) oder fest eingetragenen DNS-Servern umgehen den Log. Der Log bleibt auf
dem Gerät und kommt in den Export nur, wenn man das einschaltet.

### IR
<p align="center"><img src="docs/screenshots/ir.png" alt="IR-Fernbedienung" width="260"></p>

Sendet Fernbedienungs-Codes über die IR-LED des Handys (nur wenn vorhanden, beim
Note 4 ja). Gedacht für eigene Geräte, z. B. den eigenen Fernseher.

### Sensor
<p align="center"><img src="docs/screenshots/sensor_magnetfeld.png" alt="Magnetfeld" width="260"></p>

<p align="center"><img src="docs/screenshots/sensor_hoehe.png" alt="Höhe" width="260"></p>

<p align="center"><img src="docs/screenshots/sensor_schall.png" alt="Schall" width="260"></p>

Sechs Unterreiter:
- **Magnetfeld** – Feldstärke in µT. Erdfeld normal ist 25–65 µT; Metall, Magnete
  und Strom verändern den Wert. „Nullen“ setzt den Bezugspunkt, optional mit Ton.
- **Höhe** – Luftdruck und Höhe relativ zum Start (Barometer, falls vorhanden).
  Absolute Höhe ist wetterabhängig und ungenau.
- **IR-Kamera** – Kameravorschau, die helle Punkte meldet. Infrarot-LEDs (etwa in
  Fernbedienungen) erscheinen weiß-violett. Kamera vorn/hinten umschaltbar,
  Vorschau nur, nichts wird gespeichert.
- **Schall** – geschätzter Pegel in dB(A), stärkster Ton mit Notenname, Frequenzbild
  (0–22 kHz) mit Ultraschall-Marke ab 17 kHz (experimentell, noch nicht mit einer echten Quelle geprüft). **Eichen** gleicht den Pegel an ein
  Referenzgerät an (Handy-Mikrofone sind nur Schätzer, nicht für amtliche
  Messungen). **Karte** zeichnet eine Lärmkarte mit GPS-Position.
- **Stimme** (Stimmgerät) – erkennt den Grundton aus dem Mikrofon (ca. 50–1200 Hz), zeigt Note,
  Frequenz und die Abweichung in **Cent** auf einer Skala (grün = gestimmt, ±5 Cent). Der Kammerton
  (A4) ist wählbar (432–444 Hz). Einen einzelnen Ton spielen, nah ans Mikrofon, Umgebung ruhig.
  Das Mikrofon wird nur ausgewertet, nichts aufgenommen. Geprüft mit Testtönen und an einer
  Gitarre (Ergebnis stimmte mit einem Referenz-Stimmgerät überein).
- **Bewegung** (Bewegungszähler) – zählt, wie oft sich im Kamerabild etwas bewegt (z. B. am
  Futterplatz oder an einer Tür), mit Zeitpunkten und einem Verlauf je Stunde der letzten 24 h.
  **Empfindlichkeit** (hoch/mittel/niedrig) bestimmt die Mindestgröße der Bewegung; nach einem
  Ereignis wird 3 Sekunden pausiert, damit ein Vorgang nur einmal zählt. Licht an/aus und
  langsame Helligkeitsänderungen zählen nicht. Es werden **nur Zahlen und Zeiten** gehalten, keine
  Bilder; die Zeiten erscheinen im Export (`bewegung_….csv`). Gezählt wird nur, solange dieser
  Reiter offen und der Bildschirm an ist. Gedacht für Tiere und Dinge, nicht zum Überwachen von
  Personen.

**Station-Modus** (Menü ⋮): dimmt den Bildschirm stark, damit das Handy zum Messen hingelegt werden
kann (am Strom lassen). Die Systemhelligkeit bleibt unverändert; die App hält den Bildschirm ohnehin an.
Ein Dauerbetrieb über viele Stunden ist noch nicht getestet.

### Gerät

Zeigt den Zustand des Handys selbst, aktualisiert alle 2 Sekunden, solange der Tab offen ist:

- **Akku:** Ladestand, Status, Quelle (USB am PC oder Netzteil), **Ladestrom in mA** mit Leistung in Watt
  und einer Einordnung („sehr langsam“ bis „schnell“), Spannung, Temperatur, Zustand und ein Verlauf der
  letzten 3 Minuten. Ein USB-Anschluss am PC liefert oft nur rund 500 mA, ein Netzteil mehr.
- **Arbeitsspeicher:** frei und belegt, ob Android gerade knapp an Speicher ist, und was die App selbst braucht.
- **Speicher:** Platz im Gerät und, falls vorhanden, auf der SD-Karte.
- **Prozessor:** Kerne und aktueller Takt je Kern (nur, wenn das System ihn freigibt).
- **Sicherheits-Check:** bewertet Patchstand, Bluetooth, USB-Debugging und Verschlüsselung mit Gut, Achtung
  oder Risiko, erklärt kurz warum, und „Öffnen“ führt zur passenden Android-Einstellung. Die App ändert dort
  selbst nichts. Der Check liest nur Einstellungen; er sucht keine Lücken und kann keine schließen.
- **System:** Android-Version, Sicherheits-Patchstand, Modell, Display und Laufzeit seit dem Start.

Der Tab braucht keine Berechtigung und sendet nichts. Wie der Ladestrom gemeldet wird, hängt vom Hersteller
ab (manche melden mA, andere µA); die App rechnet das um. Meldet ein Gerät den Wert gar nicht, steht das dort.

## 4. Export

Menü oder Knopf **Export (CSV + KML)** schreibt die gesammelten Daten in eine
Datei pro Bereich (CSV) und eine KML-Datei für Karten. **Achtung:** Exporte
enthalten genaue GPS-Koordinaten und gehören nicht unbedacht ins Internet. Netz-
und DNS-Daten sind nur dabei, wenn du sie im Netz-Tab dafür freigibst.

Enthält der Export Standorte (Koordinaten, WLAN- oder Zell-Kennungen), fragt die App vorher nach. Die Dateien
liegen meist im Ordner Download, den auch andere Apps mit Speicher-Berechtigung lesen können.

Beginnt ein fremder Name (WLAN, App, Gerät) mit `=`, `+`, `-` oder `@`, steht im CSV ein `'` davor. So behandelt
Excel oder LibreOffice ihn als Text und nicht als Formel.

## 5. Web-Ansicht

<p align="center"><img src="docs/screenshots/web-ansicht.png" alt="Web-Ansicht" width="800"></p>

1. Menü ⋮ → **Web-Ansicht** → **Einschalten**.
2. Im Dialog stehen Adresse mit Zugangscode und ein QR-Code. Im Browser eines
   Rechners im **selben WLAN** öffnen (oder QR-Code abfotografieren).
3. Die Seite zeigt live: WLAN (mit Kanal/MHz), GPS-Himmel, Magnetfeld, Höhe,
   Schall mit Frequenzbild, Stimmgerät, Bewegungszähler (nur Zahlen und Zeiten), Gerät (Akku, Speicher, Takt), BLE-Radar, Mobilfunk, NFC (gelesene Tags der Sitzung mit
   gekürzter UID, ohne NDEF-Inhalt); jede Karte hat „CSV speichern“,
   oben „Alles als JSON speichern“.
4. Zwei Freigaben, standardmäßig **gesperrt**: **Netz** (Verbindungen und DNS-Log)
   und **Kamerabild**. Antippen = freigeben/sperren.
5. **Zuklappen:** Ein Klick auf die Überschrift einer Karte klappt sie zu oder auf, oben
   gibt es „Alle zuklappen“ und „Alle aufklappen“. Der Browser merkt sich den Zustand.
6. **Ausschalten** beendet den Server und setzt die Freigaben zurück.

Die Verbindung ist **unverschlüsselt** (HTTP, nur lokales Netz) und nur durch den
Zugangscode geschützt. Wer im selben WLAN mitliest, kann Code, Messwerte und ein
freigegebenes Kamerabild sehen. Nur im eigenen WLAN verwenden und danach ausschalten.

Der Server ist nur über WLAN, Hotspot oder Netzwerkkabel erreichbar, nicht über Mobilfunk.
Wechselt das Handy das WLAN, zieht er nach einigen Sekunden auf die neue Adresse um; der
Code bleibt gleich. Nach 10 verschiedenen falschen Codes ist das Gerät eine Minute gesperrt.

## 6. Fehlersuche

| Problem | Lösung |
|---|---|
| WLAN-/BLE-Liste leer | Standort in den Android-Einstellungen einschalten, Berechtigung prüfen |
| NFC reagiert nicht | NFC einschalten; Tag mittig am Rückteil halten |
| Kein GPS-Fix | Nach draußen gehen, Geduld (Kaltstart dauert Minuten) |
| DNS-Log leer | VPN-Erlaubnis bestätigen; Apps mit eigenem DNS erscheinen nicht |
| Web-Ansicht nicht erreichbar | Beide Geräte im selben WLAN? Adresse samt `?t=Code` verwenden |
| Web-Ansicht meldet „Zu viele falsche Codes“ | Eine Minute warten, dann die Adresse aus der App neu öffnen |
| Eine gesperrte Domain geht nach Freigabe weiter nicht | Android merkt sich die Absage kurz; etwas warten |
| Layout nach Drehen falsch | Dialog neu öffnen |

## 7. Sicherheit auf alten Handys

Das größte Risiko ist meist das alte Android, nicht die App: Der Hersteller schließt neue Lücken nicht mehr.

- Kein Banking, keine wichtigen Konten und kein normales Surfen auf dem alten Handy.
- Am besten ins Gäste-WLAN. Für die Web-Ansicht muss der Computer dann auch dort sein.
- Bluetooth und USB-Debugging nur bei Bedarf einschalten.
- Die App nur von der [GitHub-Seite](https://github.com/bagueDev/reFunkZero/releases/latest) laden und die
  Prüfsumme vergleichen. Sehr alte Android-Versionen erkennen manipulierte APKs nicht immer.

## 8. Grenzen und Haftung

Altes Handy, einfache Sensoren: Pegel, Höhe und Signalwerte sind Schätzungen. Die
App ist ein Lernwerkzeug und dient nur für eigene Geräte und Netze. Fremde Geräte
oder Netze dürfen nicht ausgespäht, gestört oder angegriffen werden.

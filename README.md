<p align="center"><img src="docs/icon.png" alt="reFunkZero App-Icon" width="128"></p>

<h1 align="center">reFunkZero</h1>

<p align="center"><b>Altes Handy, neues Leben: Funk-Werkzeug für ausgediente Smartphones.</b><br>
von bagueDev · Version 0.0.6</p>

reFunkZero macht aus einem alten Android-Handy ein Scan- und Analysewerkzeug für
Funk und Sensoren. Gedacht als Demo: Was geht mit alter Hardware, wenn man sich
keinen Flipper Zero leisten kann? Entwickelt und getestet auf einem
Samsung Galaxy Note 4 (SM-N910F, Android 6.0.1, API 23).

Ausführliche Anleitung: **[HANDBUCH.md](HANDBUCH.md)**

## Die Idee dahinter

Sie sagten: „Dein Handy ist zu alt.“
Sie sagten: „Das braucht man nicht mehr.“
Sie sagten: „Die Software wird nicht mehr unterstützt.“
Sie sagten: „Die Hardware ist zu schwach, kauf was Neues.“

Aber in diesem Handy stecken immer noch WLAN, GPS, NFC, Bluetooth, Mobilfunk,
Mikrofon, Kamera, Magnetfeld- und Drucksensor, eine IR-LED und ein Prozessor.
Das ist ein ganzes Funklabor, und es liegt in der Schublade.

Alt heißt nicht kaputt. Veraltet ist meistens nur die Software, die Hardware kann
noch lange mehr, als man ihr zutraut. Man muss ihr nur eine Aufgabe geben.
reFunkZero ist der Beweis, dass man für den Einstieg in Funk und Messtechnik kein
teures Spezialgerät braucht: Neugier, ein ausgedientes Smartphone und ein
USB-Kabel reichen.

Nicht wegwerfen. Weiterbauen.

## Funktionen

| Tab | Was er kann |
|---|---|
| **WLAN** | Netze mit Signalstärke, Kanal, Band; Kanalgraph; WLAN-Wächter |
| **GPS** | Satelliten-Himmelsansicht (Skyplot), Position, Eignung für Messungen |
| **NFC** | Tags lesen (UID, Typ, NDEF), Verlauf, NDEF schreiben (nur NTAG/Ultralight), Visitenkarte als NFC-Tag oder QR-Code |
| **BLE** | Bluetooth-LE-Radar, Tracker-Erkennung |
| **Mobil** | Mobilfunk-Technik, Signalstärke und Nachbarzellen (in der Web-Ansicht ohne Zell-Kennungen) |
| **Netz** | Verbindungen je App, Verlauf, DNS-Log mit Sperrliste (lokaler VPN, wie ein Mini-Pi-hole) |
| **IR** | Infrarot-Fernbedienung senden (falls das Handy eine IR-LED hat) |
| **Sensor** | Magnetfeld-Detektor, Höhe/Luftdruck, IR-Kamera (findet IR-LEDs), Schallpegel und Frequenzbild, Lärmkarte, Stimmgerät (Note und Cent), Bewegungszähler (zählt Bewegungen im Kamerabild, speichert keine Bilder) |
| **Gerät** | Akku mit Ladestrom in mA und Verlauf, Arbeitsspeicher, Speicher, Prozessortakt, Android- und Patchstand, Sicherheits-Check (Patchstand, Bluetooth, USB-Debugging, Verschlüsselung) |

Dazu: **CSV- und KML-Export**, helles und **dunkles Design**, Querformat-Layout und eine **Web-Ansicht**
(kleiner Server in der App): Live-Daten im Browser des PCs im selben WLAN, per
Zugangscode oder QR-Code.

## Screenshots

<p align="center">
<img src="docs/screenshots/wlan_kanal.png" alt="WLAN: Kanalgrafik (Namen unkenntlich)" width="220">
<img src="docs/screenshots/netz.png" alt="Netz: Verbindungen pro App" width="220">
<img src="docs/screenshots/sensor_schall.png" alt="Sensor: Schall" width="220">
<img src="docs/screenshots/sensor_magnetfeld.png" alt="Sensor: Magnetfeld" width="220">
<img src="docs/screenshots/gps.png" alt="GPS-Himmelsansicht" width="220">
<img src="docs/screenshots/ir.png" alt="IR-Fernbedienung" width="220">
</p>

Die **Web-Ansicht** zeigt dieselben Messwerte live im Browser des PCs (WLAN-Namen und
Gerätenamen im Bild unkenntlich gemacht):

<p align="center">
<img src="docs/screenshots/web-ansicht.png" alt="Web-Ansicht im Browser: WLAN, GPS, Magnetfeld, Höhe, Schall, Bluetooth, Mobilfunk, NFC" width="900">
</p>

## Grundsätze

- Alles bleibt auf dem Gerät. Die Web-Ansicht ist standardmäßig aus; Netz-Daten
  und Kamerabild sind darin zusätzlich gesperrt, bis man sie freigibt.
- Das Mikrofon wird nur analysiert, nie aufgenommen. Die Kamera zeigt nur eine
  Vorschau, es wird nichts gespeichert.
- Keine Angriffs-, Stör- oder Abhörfunktionen, keine IMSI-Catcher-Funktion,
  keine Bankkarten-Auslese. Der DNS-Log braucht deine ausdrückliche
  VPN-Bestätigung.

## Download

Die fertige, signierte APK gibt es unter
**[Releases](https://github.com/bagueDev/reFunkZero/releases/latest)**:
`reFunkZero-0.0.6.apk` (etwa 0,9 MB, Android 6.0 oder neuer).

SHA-256 zum Prüfen des Downloads:

    66b66f71e85cd500e82c711add3f0ccf6f28bf5a7ddf84d009a0c1cabf6a50f2  reFunkZero-0.0.6.apk

Signiert mit dem Schlüssel `CN=bagueDev`, Zertifikat-SHA-256:

    58fb5ab8a5c01a80d910dab49fa69d6e7ec823ee75c913f2902989251f36217e

Installation:

1. APK aufs Handy laden und antippen.
2. Android fragt nach „Installation aus unbekannten Quellen“: für den Browser oder
   Dateimanager erlauben (je nach Android-Version in den Einstellungen unter
   Sicherheit oder Apps).
3. Installieren, öffnen, Berechtigungen (Standort, Kamera, Mikrofon, Speicher)
   erlauben. Mehr dazu im [Handbuch](HANDBUCH.md).

Per Kabel geht es auch: `adb install -r reFunkZero-0.0.6.apk`.

Die App ist nicht im Play Store. Sie schickt keine Daten an Dritte, keine Werbung,
kein Tracking. Netzwerkverkehr gibt es nur, wenn du ihn einschaltest: die
Web-Ansicht antwortet im eigenen WLAN auf Anfragen, und der DNS-Log leitet
Namensanfragen unverändert an den normalen DNS-Server weiter.

## Selbst bauen

Voraussetzungen: JDK 21, Android SDK (API 34), `adb`.

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Reine Android-Plattform-APIs, keine Fremdbibliotheken. Kotlin 1.9.24,
AGP 8.5.2, Gradle 8.7, minSdk 23, targetSdk 34. Quellcode:
`app/src/main/java/app/funkscan/`.

## Stand

Version 0.0.6 ist ein Demo-Stand. Auf dem Note 4 funktionieren laut Entwickler die
Fernbedienung (IR-Codes am Fernseher), der GPS-Fix und die IR-Kamera. Auch das Stimmgerät wurde an einer Gitarre gegengeprüft, und das NFC-Schreiben
auf einen echten Tag funktioniert. Die Visitenkarte ließ sich
auf einem iPhone als Kontakt speichern. Die Ultraschall-Erkennung ist
**experimentell** und noch nicht mit einer echten Quelle geprüft.

Nur zum Lernen und für eigene Geräte und Netze.

## Lizenz

MIT-Lizenz, siehe [LICENSE](LICENSE). Nutzen, ändern und weitergeben ist ausdrücklich erlaubt.

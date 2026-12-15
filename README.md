# reFunkZero

Altes Handy, neues Leben: Funk-Werkzeug für ausgediente Smartphones.
Entwickelt von bagueDev für ein Samsung Galaxy Note 4 (Android 6.0.1, API 23).

Tabs: WLAN, GPS, NFC, BLE, Mobil, Netz (inkl. DNS-Log per lokalem VPN), IR, Sensor
(Magnetfeld, Höhe, IR-Kamera, Schall), CSV/KML-Export und eine Web-Ansicht im Heimnetz.

Nur zum Lernen und für eigene Geräte. Keine Angriffs-, Stör- oder Abhörfunktionen.

## Bauen

    ./gradlew testDebugUnitTest assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Version: 0.0.1

# PalPanel für Android

Kotlin, Jetpack Compose und Material 3 (dynamische Farben ab Android 12).
Die App bedient die PalPanel-API.

## Funktionen

- **Übersicht:** Status, Start/Stopp/Neustart, Welt speichern, Kennzahlen, Nachricht an alle, Server-Update.
- **Spieler:** Level, Ping, Ort, Kicken/Bannen.
- **Konsole:** RCON-Befehle und das Server-Protokoll.
- **Sicherungen:** erstellen, wiederherstellen, löschen.
- **Einstellungen:** Automatik (Neustart bei Absturz, Sicherungsintervall), Verbindungstest, Panel-Passwort.

Die Anmeldung läuft entweder mit dem Panel-Passwort (Sitzungs-Cookie, 7 Tage, verlängert sich bei Nutzung) oder mit einem API-Token.
Die App fragt nur im Vordergrund ab (Standard alle 5 s).

## Bauen

```bash
echo "sdk.dir=/pfad/zum/android-sdk" > local.properties
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # braucht keystore.properties (storeFile, storePassword, keyAlias, keyPassword)
./gradlew testReleaseUnitTest  # prüft das Einlesen echter API-Antworten
```

## Netz

Standardadresse ist `https://palpanel.kruemmelmz.de`.
Unverschlüsseltes HTTP ist nur für `192.168.8.152` erlaubt (Heimnetz, siehe `res/xml/network_security_config.xml`).

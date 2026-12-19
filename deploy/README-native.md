# PalPanel nativ betreiben (empfohlen)

Im Docker-Container kann PalPanel den systemd-Dienst `palworld.service` des Hosts nicht steuern.
Deshalb läuft es nativ als Dienst `palpanel.service` unter dem Benutzer `steam`.

## Bauen

```bash
cd src/PalPanel.Client && npm ci && npx vite build
cd ../PalPanel.Server && dotnet publish -c Release -r linux-x64 --self-contained true -o /tmp/palpanel-pub
rm -rf /tmp/palpanel-pub/wwwroot && cp -r ../PalPanel.Client/dist /tmp/palpanel-pub/wwwroot
```

## Installieren (als root auf dem Server)

```bash
bash deploy/install-native.sh /tmp/palpanel-pub
palpanel-passwort                 # Panel-Passwort setzen (min. 10 Zeichen)
systemctl enable --now palpanel   # Web: http://<server>:5000
```

## Rechte für den Benutzer steam

Damit das Panel den Server starten/stoppen und das Protokoll lesen kann:

```bash
cat > /etc/sudoers.d/palpanel <<'EOF'
steam ALL=(root) NOPASSWD: /usr/bin/systemctl start palworld.service, /usr/bin/systemctl stop palworld.service, /usr/bin/systemctl restart palworld.service
EOF
chmod 440 /etc/sudoers.d/palpanel && visudo -cf /etc/sudoers.d/palpanel
usermod -aG systemd-journal steam && systemctl restart palpanel
```

## Daten

`/var/lib/palpanel` (nur steam):

- `settings.json`: Einstellungen aus der Oberfläche
- `auth.json`: Hash des Panel-Passworts
- `api_token.sha256`: Hash des API-Tokens
- `keys/`: Cookie-Schlüssel
- `backups/`: Welt-Sicherungen (automatisch alle 6 h, 28 werden behalten)

## API-Token (z. B. Stream Deck)

```bash
runuser -u steam -- env PALPANEL_DATA=/var/lib/palpanel /opt/palpanel/PalPanel.Server --create-api-token
```

Das Token wird einmal ausgegeben. Ein neues Token macht das alte ungültig.
Aufruf: `Authorization: Bearer <token>`, z. B. `GET /api/server/status`.

## Passwörter für RCON und REST-API

Lässt man die Felder in den Einstellungen leer, verwendet das Panel automatisch `AdminPassword`
aus `Pal/Saved/Config/LinuxServer/PalWorldSettings.ini`.

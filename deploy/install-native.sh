#!/bin/bash
# PalPanel nativ installieren (ohne Docker), Aufruf als root: bash install-native.sh <publish-ordner>
set -euo pipefail
SRC="${1:-/tmp/palpanel-pub}"

# Programm
install -d -o root -g root -m 755 /opt/palpanel
rsync -a --delete "$SRC/" /opt/palpanel/
chown -R root:root /opt/palpanel

# Daten (Einstellungen, Passwort-Hash, Cookie-Schlüssel, Sicherungen)
install -d -o steam -g steam -m 700 /var/lib/palpanel /var/lib/palpanel/backups

# alte Sicherungen aus dem früheren Quellordner übernehmen
for f in /opt/PalPanel/src/PalPanel.Server/backups/palworld_backup_*.zip; do
  [ -e "$f" ] && install -o steam -g steam -m 600 "$f" /var/lib/palpanel/backups/
done

# Dienst
cat > /etc/systemd/system/palpanel.service <<'S'
[Unit]
Description=PalPanel - Palworld Server Panel
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=steam
Group=steam
WorkingDirectory=/opt/palpanel
ExecStart=/opt/palpanel/PalPanel.Server
Environment=ASPNETCORE_ENVIRONMENT=Production
Environment=ASPNETCORE_URLS=http://0.0.0.0:5000
Environment=PALPANEL_DATA=/var/lib/palpanel
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
S

# Helfer zum Setzen des Panel-Passworts (liest von stdin oder fragt nach)
cat > /usr/local/sbin/palpanel-passwort <<'S'
#!/bin/bash
set -e
if [ -t 0 ]; then read -rsp "Neues PalPanel-Passwort: " pw; echo; else read -r pw; fi
printf '%s\n' "$pw" | runuser -u steam -- env PALPANEL_DATA=/var/lib/palpanel /opt/palpanel/PalPanel.Server --set-password
S
chmod 750 /usr/local/sbin/palpanel-passwort

systemctl daemon-reload
echo "Installiert. Rechte für den steam-Benutzer (palworld.service steuern, Journal lesen) siehe deploy/README-native.md"

#!/usr/bin/env bash
set -euo pipefail

DOMAIN="${1:-}"
if [ -z "$DOMAIN" ]; then
  echo "Usage: sudo bash setup.sh api.prosperitymusic.site"
  exit 1
fi

apt-get update -y
apt-get install -y python3 caddy ufw

mkdir -p /opt/soundtrack
cp "$(dirname "$0")/server.py" /opt/soundtrack/server.py
chmod +x /opt/soundtrack/server.py

if [ ! -f /opt/soundtrack/.env ]; then
  cat > /opt/soundtrack/.env <<'EOF'
TMDB_API_KEY=PASTE_YOUR_TMDB_API_KEY_HERE
PORT=8080
EOF
  chmod 600 /opt/soundtrack/.env
fi

cat > /etc/systemd/system/soundtrack-api.service <<'EOF'
[Unit]
Description=Localised Soundtrack Oracle API
After=network.target

[Service]
Type=simple
WorkingDirectory=/opt/soundtrack
ExecStart=/usr/bin/python3 /opt/soundtrack/server.py
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF

cat > /etc/caddy/Caddyfile <<EOF
$DOMAIN {
    reverse_proxy 127.0.0.1:8080
}
EOF

# Open Ubuntu firewall, firewalld & iptables for HTTP/HTTPS
iptables -I INPUT -p tcp --dport 80 -j ACCEPT || true
iptables -I INPUT -p tcp --dport 443 -j ACCEPT || true
ufw allow 80/tcp || true
ufw allow 443/tcp || true
if command -v firewall-cmd >/dev/null 2>&1; then
  firewall-cmd --permanent --add-service=http --add-service=https || true
  firewall-cmd --reload || true
fi

systemctl daemon-reload
systemctl enable --now soundtrack-api
systemctl reload caddy || systemctl restart caddy

echo "Done! Next:"
echo "1. Edit /opt/soundtrack/.env and paste your TMDB_API_KEY"
echo "2. Run: sudo systemctl restart soundtrack-api"
echo "3. Test: https://$DOMAIN/health"

#!/usr/bin/env bash
# READ-ONLY. Lists what the server exposes, so the firewall rules can be reviewed before ufw is switched on.
# The server is shared with other projects: blocking a port they use would take them offline.
# Run on the server:  sudo bash firewall-check.sh
set -euo pipefail
echo "== SSH port(s): must stay allowed, or you lock yourself out"
sshd -T 2>/dev/null | awk '$1=="port"{print $2}'
echo; echo "== Reachable from outside (every port here needs a decision)"
ss -H -tulpn | awk '{print $1, $5, $7}' | grep -vE ' (127\.|\[::1\])' | sort -u || true
echo; echo "== Docker published ports (these bypass ufw!)"
if command -v docker >/dev/null; then docker ps --format '{{.Names}}: {{.Ports}}'; else echo "no docker"; fi
echo; echo "== Current ufw state"
ufw status verbose || true
cat <<'T'

Next, once every other project's ports are known (nothing below is run for you):
  ufw default deny incoming; ufw default allow outgoing
  ufw allow <ssh port>/tcp; ufw allow 80/tcp; ufw allow 443/tcp
  ufw allow <each port another project needs>
  ufw enable        # keep a second SSH session open while testing
MySQL (3306), Redis (6379) and the app services (8081-8090) should never be on the allowed list.
T

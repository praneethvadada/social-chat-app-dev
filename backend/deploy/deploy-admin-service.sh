#!/usr/bin/env bash
# Run ON the server after copying the new jar to /opt/admin-service/admin-service.jar.new
# Keeps the previous jar as admin-service.jar.prev so a bad release is one command to undo.
set -euo pipefail
DIR=/opt/admin-service
cd "$DIR"
[ -f admin-service.jar.new ] || { echo "no admin-service.jar.new"; exit 1; }
[ -f env.txt ] || { echo "missing env.txt"; exit 1; }
for v in ADMIN_JWT_SECRET ADMIN_MFA_KEY INTERNAL_SERVICE_SECRET ADMIN_DB_URL; do
  grep -q "^$v=." env.txt || { echo "env.txt is missing $v"; exit 1; }
done
[ -f admin-service.jar ] && cp admin-service.jar admin-service.jar.prev
mv admin-service.jar.new admin-service.jar
sudo systemctl restart admin-service
for i in $(seq 1 30); do
  if curl -fs http://localhost:8084/api/admin/actuator/health | grep -q UP; then echo "healthy"; exit 0; fi
  sleep 2
done
echo "NOT healthy after 60s, rolling back"
if [ -f admin-service.jar.prev ]; then cp admin-service.jar.prev admin-service.jar; sudo systemctl restart admin-service; fi
exit 1

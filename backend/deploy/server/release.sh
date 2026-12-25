#!/usr/bin/env bash
# Runs ON the server, started by push-release.sh. Backs up, updates the databases, builds, restarts one service
# at a time, then publishes the public pages. If a service is not healthy, every service goes back to its old image.
set -Eeuo pipefail
umask 022
REL=${1:?usage: release.sh <release name>}
DIR=/opt/rchat-build/$REL; CTX=/opt/rchat-build/ctx; WEB=/var/www/rchat-web; NG=/etc/nginx/sites-available/rchat-web
[ -e /etc/nginx/sites-enabled/rchat-web ] && NG=$(readlink -f /etc/nginx/sites-enabled/rchat-web)
SERVICES="auth-service:auth social-service:social social-chats-service:chats admin-service:admin"
swapped=""
exec 9>/opt/rchat-build/release.lock; flock -n 9 || { echo "another release is running"; exit 1; }

tag_of() { if [ "$1" = admin-service ]; then grep '^ADMIN_TAG=' /opt/rchat/.env; else grep '^TAG=' /opt/rchat/.env; fi | cut -d= -f2 | tr -d '\r"'; }
healthy() { for _ in $(seq 1 60); do [ "$(docker inspect -f '{{.State.Health.Status}}' "rchat-$1")" = healthy ] && return 0; sleep 5; done; return 1; }
failed() {
  trap - ERR; set +e
  echo "FAILED at line $1"
  cd /opt/rchat
  for s in $swapped; do docker tag "rchat/${s%%:*}:pre-$REL" "rchat/${s%%:*}:$(tag_of "${s%%:*}")"; docker compose up -d --no-deps "${s##*:}"; done
  echo "RELEASE_FAILED (previous services restored; database additions are harmless to them)"; exit 1
}
trap 'failed $LINENO' ERR

echo "== 1/6 checks"
[ "$(df --output=avail -m /var/lib/docker | tail -1)" -gt 4000 ] || { echo "less than 4 GB free disk"; false; }
for s in $SERVICES; do t=$(tag_of "${s%%:*}"); [ -n "$t" ]; docker image inspect "rchat/${s%%:*}:$t" >/dev/null; done
[ -f "$NG" ]; [ -f "$CTX/Dockerfile" ]

echo "== 2/6 database backup"
B=/var/backups/rchat/before-$REL.sql.gz
( umask 077; mysqldump --single-transaction --routines --triggers --databases auth_db social_posts_db social_chats_db admin_db | gzip > "$B" )
gzip -t "$B"; ls -lh "$B"

echo "== 3/6 database changes"
[ "$(mysql -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='auth_db' AND table_name='users' AND column_name='terms_version'")" = 1 ] || mysql < "$DIR/migrations/s2_signup_consent.sql"
mysql < "$DIR/migrations/s3_child_safety_reports.sql"

echo "== 4/6 build (the live services keep running)"
for s in $SERVICES; do n=${s%%:*}; rm -rf "${CTX:?}/$n/src"; cp -r "$DIR/$n/src" "$CTX/$n/src"; done
cd "$CTX"
for s in $SERVICES; do
  n=${s%%:*}; echo "building $n"
  DOCKER_BUILDKIT=1 docker build -q --build-arg SERVICE="$n" -t "rchat/$n:$REL" .
done

echo "== 5/6 restart one at a time"
cd /opt/rchat
for s in $SERVICES; do
  n=${s%%:*}; c=${s##*:}; t=$(tag_of "$n")
  docker tag "rchat/$n:$t" "rchat/$n:pre-$REL"
  swapped="$swapped $s"
  docker tag "rchat/$n:$REL" "rchat/$n:$t"
  docker compose up -d --no-deps "$c"
  healthy "$c"; echo "$c healthy"
done

echo "== 6/6 public pages"
mkdir -p "$DIR/old-pages"; cp -p "$WEB"/privacy.html* "$DIR/old-pages/"
for p in privacy terms child-safety; do
  install -o www-data -g www-data -m 644 "$DIR/public-pages/$p.html" "$WEB/$p.html"
  gzip -k -9 -f "$WEB/$p.html"   # nginx serves the .gz copy, so it must match
  chown www-data:www-data "$WEB/$p.html.gz"
done
if ! grep -q 'location = /terms ' "$NG"; then
  cp -p "$NG" "$DIR/nginx-rchat-web.bak"
  sed -i 's#^\( *\)location = /privacy {.*#&\n\1location = /terms { try_files /terms.html =404; }\n\1location = /child-safety { try_files /child-safety.html =404; }#' "$NG"
  if ! { grep -q 'location = /terms ' "$NG" && nginx -t; }; then cp -p "$DIR/nginx-rchat-web.bak" "$NG"; false; fi
  systemctl reload nginx
fi
echo "RELEASE_OK"

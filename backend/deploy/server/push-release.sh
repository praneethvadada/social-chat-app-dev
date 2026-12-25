#!/usr/bin/env bash
# Runs ON YOUR MAC. Packs the backend code and public pages, uploads them and starts release.sh on the server.
# The release keeps going on the server even if the connection drops.
set -euo pipefail
cd "$(dirname "$0")/../../.."
HOST=${HOST:-root@200.141.2.165}; KEY=${KEY:-$HOME/.ssh/trivon_vps}
REL=r$(date +%Y%m%d-%H%M%S)
O=(-i "$KEY" -o ConnectTimeout=20 -o ServerAliveInterval=10)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
COPYFILE_DISABLE=1 tar czf "$T/$REL.tgz" public-pages -C backend \
  auth-service/src social-service/src social-chats-service/src admin-service/src \
  migrations/s2_signup_consent.sql migrations/s3_child_safety_reports.sql deploy/server/release.sh
retry() { for _ in 1 2 3 4 5; do "$@" && return 0; echo "connection problem, trying again..."; sleep 5; done; return 1; }
retry scp "${O[@]}" "$T/$REL.tgz" "$HOST:/opt/rchat-build/"
retry ssh "${O[@]}" "$HOST" "set -e; cd /opt/rchat-build; mkdir -p $REL; tar xzf $REL.tgz -C $REL; [ -e $REL/started ] || { touch $REL/started; nohup bash $REL/deploy/server/release.sh $REL > release.log 2>&1 < /dev/null & }"
echo "Started $REL"

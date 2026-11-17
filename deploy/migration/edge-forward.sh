#!/usr/bin/env bash
# 넘기는 날 옛 nginx에서 돈다. **옛 IP로 오는 요청을 TCP 그대로 새 nginx로 넘긴다.** 절차는 deploy/MIGRATION.md.
#
#   sudo bash edge-forward.sh on <새 nginx 공개 IP>   평소 nginx를 내리고 넘김을 띄운다
#   sudo bash edge-forward.sh off                     넘김을 내리고 평소 nginx를 다시 띄운다(되돌리기)
#   sudo bash edge-forward.sh status
#
# **왜 필요한가.** DNS를 바꿔도 몇 분~하루는 일부 기기가 옛 IP로 온다. 그 사이 옛 쪽이 요청을 받아 버리면
# (옛 앱이 살아 있으면) 승격된 새 DB에 없는 쓰기가 생기고, 옛 앱을 내렸으면 502가 난다. 넘기면 어느 IP로
# 와도 새 쪽 한 곳에 쓰인다.
#
# **TLS를 풀지 않고 TCP째 넘긴다.** 인증서는 새 nginx에도 같은 것이 있으니 기기는 차이를 모른다. 대신 새 nginx가
# 보는 출발지가 이 기계 주소 하나가 된다 — 넘김을 타는 동안만이고, 지금 nginx는 주소로 막는 것이 /admin(운영자
# 터널 대역)뿐이라 일반 요청에는 영향이 없다. /admin은 새 nginx의 운영자 터널로 붙는다(MIGRATION.md 운영자 기기).
set -euo pipefail

readonly NGINX_DIR=/srv/deploy/nginx
readonly STATE=/srv/migration-edge
readonly NAME=omnime-edge-forward
# 평소 nginx와 같은 판. 따로 받아 둘 것이 없게.
readonly IMAGE=nginx:1.27-alpine

log() { echo "[edge-forward] $*"; }

on() {
  local target="${1:?usage: edge-forward.sh on <새 nginx 공개 IP>}"
  [[ "$target" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || {
    echo "expected an IPv4 address: $target" >&2
    exit 1
  }
  install -d -m 755 "$STATE"
  cat >"$STATE/nginx.conf" <<EOF
worker_processes 1;
events { worker_connections 1024; }
stream {
  # 새 nginx가 앞에서 끊긴 연결을 오래 붙들지 않게. 앱 쪽 긴 요청(사진 해석)은 새 nginx가 따로 기다린다.
  proxy_connect_timeout 5s;
  server { listen 80;  proxy_pass $target:80; }
  server { listen 443; proxy_pass $target:443; }
}
EOF
  # 먼저 평소 nginx를 내려야 80·443이 빈다. 내린 순간부터 넘김이 뜰 때까지 몇 초 끊긴다.
  (cd "$NGINX_DIR" && docker compose down)
  docker rm -f "$NAME" >/dev/null 2>&1 || true
  docker run -d --name "$NAME" --restart unless-stopped -p 80:80 -p 443:443 \
    -v "$STATE/nginx.conf:/etc/nginx/nginx.conf:ro" "$IMAGE" >/dev/null
  log "forwarding 80/443 to $target"
}

off() {
  docker rm -f "$NAME" >/dev/null 2>&1 || true
  (cd "$NGINX_DIR" && docker compose up -d --wait)
  log "forwarding stopped, regular nginx is back"
}

status() {
  if docker ps --format '{{.Names}}' | grep -qx "$NAME"; then
    log "forwarding to $(sed -n 's/.*proxy_pass \([0-9.]*\):443;.*/\1/p' "$STATE/nginx.conf")"
  else
    log "not forwarding"
  fi
}

[ "$(id -u)" -eq 0 ] || {
  echo "run with sudo" >&2
  exit 1
}

cmd="${1:-}"
shift || true
case "$cmd" in
on) on "$@" ;;
off) off ;;
status) status ;;
*)
  echo "usage: edge-forward.sh on <새 nginx 공개 IP>|off|status" >&2
  exit 1
  ;;
esac

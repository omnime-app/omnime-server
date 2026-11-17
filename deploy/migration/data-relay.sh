#!/usr/bin/env bash
# 옛 nginx에서 돈다. **터널(wg1)로 들어온 db·redis 연결을 옛 db·redis로 넘긴다.** 절차는 deploy/MIGRATION.md 3절.
#
#   sudo bash data-relay.sh on <옛 db 내부 IP> <옛 redis 내부 IP>
#   sudo bash data-relay.sh off
#   sudo bash data-relay.sh status
#
# **왜 db·redis 기계가 아니라 여기인가.** 옛 쪽 중 바깥 주소와 WireGuard가 이미 있는 기계는 nginx 하나다. 여기서
# 넘기면 데이터를 든 db·redis 기계에는 아무것도 깔지 않는다 — 바뀌는 것은 db의 복제 허용 한 줄뿐이다.
# 대가로 이관 기간에는 공개 기계에서 db·redis로 가는 길(방화벽 두 줄)이 열린다. 끝나면 off와 함께 닫는다.
#
# **터널 주소에만 묶는다.** 넘김은 이 기계의 wg1 주소(10.9.0.x)에서만 듣는다 — 인터넷 쪽 주소로는 열리지 않는다.
# 그래서 wg1이 먼저 떠 있어야 한다(tunnel.sh guest up).
set -euo pipefail

readonly NAME=omnime-data-relay
readonly STATE=/srv/migration-relay
# 평소 nginx와 같은 판(stream 모듈이 들어 있다). 따로 받을 것이 없게.
readonly IMAGE=nginx:1.27-alpine

log() { echo "[data-relay] $*"; }

tunnel_ip() {
  ip -4 -o addr show dev wg1 2>/dev/null | awk '{print $4}' | cut -d/ -f1
}

on() {
  local db="${1:?usage: data-relay.sh on <옛 db 내부 IP> <옛 redis 내부 IP>}"
  local redis="${2:?usage: data-relay.sh on <옛 db 내부 IP> <옛 redis 내부 IP>}"
  local listen
  listen="$(tunnel_ip)"
  [ -n "$listen" ] || {
    echo "wg1 is not up — run tunnel.sh guest up first" >&2
    exit 1
  }
  install -d -m 755 "$STATE"
  cat >"$STATE/nginx.conf" <<EOF
worker_processes 1;
events { worker_connections 256; }
stream {
  # 복제 연결은 오래 붙어 있다. 조용한 동안 끊지 않게 길게 둔다(양쪽이 keepalive를 보낸다).
  proxy_timeout 1h;
  server { listen $listen:5432; proxy_pass $db:5432; }
  server { listen $listen:6379; proxy_pass $redis:6379; }
}
EOF
  docker rm -f "$NAME" >/dev/null 2>&1 || true
  # host 네트워크라야 wg1 주소에 묶을 수 있다. 80·443을 쓰는 평소 nginx와 포트가 겹치지 않는다.
  docker run -d --name "$NAME" --restart unless-stopped --network host \
    -v "$STATE/nginx.conf:/etc/nginx/nginx.conf:ro" "$IMAGE" >/dev/null
  log "relaying $listen:5432 → $db:5432 and $listen:6379 → $redis:6379"
}

off() {
  docker rm -f "$NAME" >/dev/null 2>&1 || true
  rm -rf "$STATE"
  log "relay removed"
}

status() {
  if docker ps --format '{{.Names}}' | grep -qx "$NAME"; then
    grep -E 'listen|proxy_pass' "$STATE/nginx.conf" | sed 's/^ *//'
  else
    log "not relaying"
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
  echo "usage: data-relay.sh on <옛 db 내부 IP> <옛 redis 내부 IP>|off|status" >&2
  exit 1
  ;;
esac

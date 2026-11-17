#!/usr/bin/env bash
# 서버를 옮기는 동안 새 Redis가 옛 Redis를 따라가게 한다. 절차 전체는 deploy/MIGRATION.md.
#
#   새 redis:  sudo bash redis.sh follow <옛 nginx 터널 주소>   레플리카가 된다(옛 nginx의 data-relay를 거쳐 옛 redis로)
#              sudo bash redis.sh status                       역할·연결·지연
#              sudo bash redis.sh promote                      넘기는 날. 혼자 서는 주 서버가 된다
#   옛 redis:  sudo bash redis.sh status                       따라오는 쪽이 붙었는지
#
# **이 Redis가 옮길 가치가 있는 이유**: 리프레시 토큰과 해석 잡 큐를 든다. 옮기지 않으면 넘긴 뒤 모두 다시
# 로그인해야 한다.
#
# **follow는 재시작을 넘지 않는다.** REPLICAOF를 실행 중에만 걸고 compose 명령에는 넣지 않는다 — 넣어 두면
# 넘긴 뒤 compose를 다시 띄울 때 사라진 옛 서버를 따라가려 든다. 그 대가로 이관 도중 새 redis 컨테이너가
# 다시 뜨면 혼자 선 빈 주 서버가 되므로, status로 role이 slave인지 보고 아니면 follow를 다시 한다.
set -euo pipefail

readonly COMPOSE_DIR=/srv/deploy/redis

log() { echo "[redis] $*"; }

cli() {
  docker compose -f "$COMPOSE_DIR/docker-compose.yml" exec -T redis redis-cli "$@"
}

follow() {
  local primary="${1:?usage: redis.sh follow <옛 nginx 터널 주소>}"
  [[ "$primary" =~ ^10\.9\.0\.[0-9]{1,3}$ ]] || {
    echo "expected a tunnel address (10.9.0.x): $primary" >&2
    exit 1
  }
  cli REPLICAOF "$primary" 6379 >/dev/null
  log "following $primary — the first sync copies everything; watch: sudo bash redis.sh status"
}

status() {
  # 새 쪽: role:slave, master_link_status:up 이면 따라오고 있다. 옛 쪽: connected_slaves:1.
  # 두 쪽의 master_repl_offset이 같으면 지연 0이다.
  cli INFO replication | grep -E '^(role|master_host|master_link_status|master_sync_in_progress|connected_slaves|slave[0-9]+|master_repl_offset|slave_repl_offset):' || true
}

promote() {
  cli REPLICAOF NO ONE >/dev/null
  # 레플리카로 받는 동안 AOF는 받은 그대로 쌓였다. 주 서버로 서는 시점에 한 번 다시 써서 다음 재시작을 가볍게 한다.
  cli BGREWRITEAOF >/dev/null
  log "promoted — $(cli INFO replication | grep '^role:' | tr -d '\r')"
}

[ "$(id -u)" -eq 0 ] || {
  echo "run with sudo" >&2
  exit 1
}

cmd="${1:-}"
shift || true
case "$cmd" in
follow) follow "$@" ;;
status) status ;;
promote) promote ;;
*)
  echo "usage: redis.sh follow <옛 nginx 터널 주소>|status|promote" >&2
  exit 1
  ;;
esac

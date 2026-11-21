#!/usr/bin/env bash
# 서버를 옮기는 동안 Postgres를 물리 복제(스트리밍)로 따라가게 한다. 절차 전체는 deploy/MIGRATION.md.
#
#   옛 db (주):     sudo bash postgres.sh primary-allow <옛 nginx 내부 IP>  복제 계정·접속 허용·슬롯(연결은 옛 nginx의 data-relay를 거쳐 온다)
#                   sudo bash postgres.sh primary-status                    따라오는 쪽과 지연
#                   sudo bash postgres.sh primary-cleanup <옛 nginx 내부 IP> 넘긴 뒤 슬롯·계정·허용 줄 지움
#   새 db (레플리카): sudo bash postgres.sh standby-init <옛 nginx 터널 주소>  빈 디스크에 통째 복사 → 레플리카로 기동
#                   (그 전에 옛 db의 $PASS_FILE을 새 db 같은 자리로 옮긴다 — MIGRATION.md 3-2)
#                   sudo bash postgres.sh standby-status
#                   sudo bash postgres.sh promote                           넘기는 날. 읽기·쓰기 주 서버가 된다
#
# **논리 복제가 아니라 물리 복제인 이유.** 논리 복제는 시퀀스·스키마 변경을 옮기지 않아 넘기는 날 손으로 맞춰야
# 한다. 물리 복제는 디스크를 바이트 그대로 따라가므로 확장(pgvector)·인덱스·시퀀스까지 같다. 대신 **양쪽의
# Postgres 메이저 판이 같아야 한다** — 새 쪽도 같은 compose 파일(같은 이미지 태그)로 띄운다.
set -euo pipefail

readonly COMPOSE_DIR=/srv/deploy/db
readonly DATA=/srv/postgres
readonly ROLE_NAME=migration_replicator
readonly SLOT=migration_standby
# 복제 계정 비밀번호. **사람이 치지도 보지도 않는다** — 옛 db에서 만들어 이 파일에 두고, 새 db로는 ssh 두 개를
# 잇는 파이프로만 옮긴다(화면·대화·명령 기록에 남지 않게). 데이터 디스크라 VM을 다시 띄워도 남고, cleanup이 지운다.
readonly PASS_FILE=/srv/migration-pg/replication.pass
# 레플리카가 오래 멈춰도 옛 디스크(30GB)가 WAL로 차서 운영이 서지 않게 하는 상한. 넘으면 슬롯이 버려지고
# 레플리카는 standby-init부터 다시 한다 — 운영을 지키는 쪽을 고른다.
readonly SLOT_WAL_CAP=4GB

log() { echo "[postgres] $*"; }

psql_root() {
  docker compose -f "$COMPOSE_DIR/docker-compose.yml" exec -T postgres psql -v ON_ERROR_STOP=1 -U omnime -d omnime "$@"
}

image() {
  docker compose -f "$COMPOSE_DIR/docker-compose.yml" config --images | head -1
}

check_ipv4() {
  [[ "$1" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || {
    echo "expected an IPv4 address: $1" >&2
    exit 1
  }
}

check_tunnel_ip() {
  [[ "$1" =~ ^10\.9\.0\.[0-9]{1,3}$ ]] || {
    echo "expected a tunnel address (10.9.0.x): $1" >&2
    exit 1
  }
}

# ---------------------------------------------------------------------------
# 옛 db
# ---------------------------------------------------------------------------
primary_allow() {
  # 복제 연결은 옛 nginx의 data-relay가 넘겨 주므로 db가 보는 출발지는 옛 nginx의 내부 IP다.
  local standby="${1:?usage: postgres.sh primary-allow <옛 nginx 내부 IP>}"
  check_ipv4 "$standby"

  local level
  level="$(psql_root -tAc 'SHOW wal_level')"
  [ "$level" = replica ] || [ "$level" = logical ] || {
    echo "wal_level is $level — needs replica (restart required)" >&2
    exit 1
  }

  # 비밀번호는 처음 한 번 만들고 파일로만 다룬다. psql에는 명령 줄이 아니라 표준 입력으로 넘긴다(프로세스 목록에 안 보이게).
  install -d -m 700 "$(dirname "$PASS_FILE")"
  if [ ! -s "$PASS_FILE" ]; then
    # 무한 입력을 tr에 물리면 head가 끊을 때 SIGPIPE로 pipefail에 걸린다. 유한한 양을 거른 뒤 자른다.
    local raw
    raw="$(head -c 1024 /dev/urandom | LC_ALL=C tr -dc 'A-Za-z0-9')"
    (umask 077 && printf '%s' "${raw:0:40}" >"$PASS_FILE")
    unset raw
  fi
  {
    cat <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '$ROLE_NAME') THEN
    CREATE ROLE $ROLE_NAME WITH REPLICATION LOGIN;
  END IF;
END \$\$;
SQL
    printf "\\\\set pw '%s'\n" "$(cat "$PASS_FILE")"
    cat <<SQL
ALTER ROLE $ROLE_NAME WITH PASSWORD :'pw';
SELECT pg_create_physical_replication_slot('$SLOT') WHERE NOT EXISTS (SELECT 1 FROM pg_replication_slots WHERE slot_name = '$SLOT');
ALTER SYSTEM SET max_slot_wal_keep_size = '$SLOT_WAL_CAP';
SQL
  } | psql_root -q >/dev/null

  # 이 주소(옛 nginx)에서 오는 복제 계정만 허락한다. 줄을 이미 넣었으면 다시 넣지 않는다.
  local line="host replication $ROLE_NAME $standby/32 scram-sha-256"
  if ! grep -qxF "$line" "$DATA/pg_hba.conf"; then
    printf '%s\n' "$line" >>"$DATA/pg_hba.conf"
  fi
  psql_root -tAc 'SELECT pg_reload_conf()' >/dev/null
  log "replication allowed from $standby (slot $SLOT, WAL cap $SLOT_WAL_CAP)"
}

primary_status() {
  # 지연 바이트가 0에 가까우면 따라오고 있다. 줄이 없으면 레플리카가 붙지 않았다.
  psql_root -c "SELECT client_addr, state, pg_wal_lsn_diff(pg_current_wal_lsn(), replay_lsn) AS lag_bytes, reply_time FROM pg_stat_replication"
  psql_root -c "SELECT slot_name, active, wal_status, pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), restart_lsn)) AS retained FROM pg_replication_slots"
}

primary_cleanup() {
  local standby="${1:?usage: postgres.sh primary-cleanup <옛 nginx 내부 IP>}"
  check_ipv4 "$standby"
  psql_root -q <<SQL >/dev/null
SELECT pg_drop_replication_slot('$SLOT') WHERE EXISTS (SELECT 1 FROM pg_replication_slots WHERE slot_name = '$SLOT' AND NOT active);
DROP ROLE IF EXISTS $ROLE_NAME;
ALTER SYSTEM RESET max_slot_wal_keep_size;
SQL
  local line="host replication $ROLE_NAME $standby/32 scram-sha-256"
  grep -vxF "$line" "$DATA/pg_hba.conf" >"$DATA/pg_hba.conf.tmp" || true
  cat "$DATA/pg_hba.conf.tmp" >"$DATA/pg_hba.conf"
  rm -f "$DATA/pg_hba.conf.tmp"
  psql_root -tAc 'SELECT pg_reload_conf()' >/dev/null
  rm -f "$PASS_FILE"
  log "replication slot, role, hba line and password file removed"
}

# ---------------------------------------------------------------------------
# 새 db
# ---------------------------------------------------------------------------
standby_init() {
  local primary="${1:?usage: postgres.sh standby-init <옛 nginx 터널 주소>}"
  check_tunnel_ip "$primary"

  # **빈 디스크에서만 한다.** 이미 데이터가 있으면(새 쪽에서 실수로 initdb가 돌았거나 앞서 받다 멈췄으면)
  # 사람이 보고 지운다 — 이 스크립트가 지우면 잘못 고른 기계의 DB를 지울 수 있다.
  docker compose -f "$COMPOSE_DIR/docker-compose.yml" down
  if [ -n "$(ls -A "$DATA" 2>/dev/null)" ]; then
    echo "$DATA is not empty. Check this is the NEW db VM, then: sudo rm -rf $DATA/* and retry" >&2
    exit 1
  fi
  install -d -o 999 -g 999 -m 700 "$DATA"

  [ -s "$PASS_FILE" ] || {
    echo "$PASS_FILE is missing — copy it from the old db first (MIGRATION.md 3-2)" >&2
    exit 1
  }
  log "copying from $primary — progress below"
  # 터널 주소로 부르므로 host 네트워크. 비밀번호는 환경 변수로만 넘긴다(명령 줄·화면에 없음).
  docker run --rm --network host --user 999:999 -e PGPASSWORD="$(cat "$PASS_FILE")" \
    -v "$DATA:/var/lib/postgresql/data" "$(image)" \
    pg_basebackup -h "$primary" -U "$ROLE_NAME" -D /var/lib/postgresql/data -X stream -S "$SLOT" -P

  # 레플리카로 뜨게 하는 두 가지를 직접 쓴다. -R에 맡기지 않는 이유: 비밀번호를 어디서 받았느냐에 따라 연결 문자열에
  # 담기는 것이 달라, 기동 뒤 인증이 실패하는 경우를 미리 없앤다. 이 파일은 컨테이너 사용자만 읽는다.
  {
    printf "primary_conninfo = 'host=%s port=5432 user=%s password=%s application_name=migration_standby'\n" \
      "$primary" "$ROLE_NAME" "$(cat "$PASS_FILE")"
    printf "primary_slot_name = '%s'\n" "$SLOT"
  } >>"$DATA/postgresql.auto.conf"
  touch "$DATA/standby.signal"
  chown 999:999 "$DATA/postgresql.auto.conf" "$DATA/standby.signal"
  chmod 600 "$DATA/postgresql.auto.conf"

  docker compose -f "$COMPOSE_DIR/docker-compose.yml" up -d --wait
  log "standby is up — check with: sudo bash postgres.sh standby-status"
}

standby_status() {
  # in_recovery가 t면 레플리카다. replay_delay는 마지막으로 반영한 거래의 나이 — 옛 쪽이 한가하면 커져도 정상이다.
  psql_root -c "SELECT pg_is_in_recovery() AS in_recovery, pg_last_wal_receive_lsn() AS received, pg_last_wal_replay_lsn() AS replayed, now() - pg_last_xact_replay_timestamp() AS replay_delay"
  psql_root -c "SELECT status, sender_host, last_msg_receipt_time FROM pg_stat_wal_receiver"
}

promote() {
  [ "$(psql_root -tAc 'SELECT pg_is_in_recovery()')" = t ] || {
    log "already a primary"
    return 0
  }
  psql_root -tAc 'SELECT pg_promote(wait => true)' >/dev/null
  # 승격 뒤에도 옛 주 서버를 가리키는 설정이 postgresql.auto.conf에 남는다. 다음 재시작에 헷갈리지 않게 지운다.
  psql_root -q <<'SQL' >/dev/null
ALTER SYSTEM RESET primary_conninfo;
ALTER SYSTEM RESET primary_slot_name;
SELECT pg_reload_conf();
SQL
  log "promoted — in_recovery=$(psql_root -tAc 'SELECT pg_is_in_recovery()')"
}

[ "$(id -u)" -eq 0 ] || {
  echo "run with sudo" >&2
  exit 1
}

cmd="${1:-}"
shift || true
case "$cmd" in
primary-allow) primary_allow "$@" ;;
primary-status) primary_status ;;
primary-cleanup) primary_cleanup "$@" ;;
standby-init) standby_init "$@" ;;
standby-status) standby_status ;;
promote) promote ;;
*)
  echo "usage: postgres.sh primary-allow|primary-status|primary-cleanup|standby-init|standby-status|promote" >&2
  exit 1
  ;;
esac

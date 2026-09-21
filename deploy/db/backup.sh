#!/usr/bin/env bash
# Postgres를 떠서 R2에 올린다. db VM의 systemd 타이머가 하루 한 번 부른다.
#
# **R2인 이유는 공짜이기 때문이다.** GCS의 무료 5GB는 미국 리전에만 붙어서 서울 버킷은 첫 바이트부터
# 과금이고, 미국에 두면 리전 간 트래픽이 붙는다. R2는 저장 10GB/월이 무료이고 **이그레스가 0이라
# 되돌리는 날에도 돈이 들지 않는다.** 디스크 스냅샷은 무료 구간 자체가 없어 쓰지 않는다.
#
# **논리 백업이다.** 잘못된 마이그레이션이나 지워 버린 행처럼 데이터가 멀쩡히 살아 있는 채로 틀린
# 경우에 강하고, 버전을 건너 복원할 수 있는 것도 이쪽뿐이다.
set -euo pipefail

readonly COMPOSE_DIR=/srv/deploy/db
readonly BUCKET="${BACKUP_BUCKET:?set BACKUP_BUCKET}"
# **파일 수의 상한.** 주차를 이 개수로 나눈 나머지가 슬롯이 되어, 그만큼만 돌려 쓴다.
readonly SLOTS="${BACKUP_SLOTS:-12}"
# rclone은 설정 파일 없이 환경변수만으로 돈다. 자격은 systemd EnvironmentFile로 들어온다.
readonly RCLONE_IMAGE=rclone/rclone:1

log() { echo "[backup] $*"; }

# **custom 포맷(-Fc)으로 뜬다.** 평문 SQL보다 작고, pg_restore가 테이블 하나만 골라 되돌릴 수 있다 —
# 사고는 대개 스키마 전체가 아니라 한 곳에서 난다.
dump() {
  docker compose --project-directory "$COMPOSE_DIR" exec -T postgres \
    pg_dump --username omnime --dbname omnime --format=custom --compress=9
}

# **지우지 않고 덮어쓴다.**
#
# 이 기계의 토큰은 쓰기 전용이라 옛 파일을 지울 수 없다. 지울 수 있는 토큰을 주면 그 기계가 뚫렸을
# 때 과거의 백업까지 함께 잃으므로, 좁힌 쪽을 유지하고 이름을 돌려 쓴다. 슬롯이 12개면 파일은
# 영원히 12개이고 가장 오래된 것이 12주 전이다.
#
# 이름에 날짜가 없는 대신 R2가 보여 주는 수정 시각으로 가린다 — 되돌릴 때 고르는 기준은 어차피
# "사고 전 것"이고, 그건 시각으로 판단한다.
slot_name() {
  local week slot
  # ISO 주차. 10#은 08·09를 8진수로 읽지 않게 한다.
  week="$(date -u +%V)"
  slot=$((10#$week % SLOTS))
  printf 'omnime-w%02d.dump' "$slot"
}

# **치우는 자리는 전역이어야 한다.** EXIT trap은 함수가 끝난 뒤에 도는데, `local tmp`는 그때 이미
# 사라져 있다 — `set -u`가 거기서 `unbound variable`로 죽는다. 올리기는 이미 끝난 뒤라 백업은
# 멀쩡한데 **서비스는 늘 실패로 기록되고 임시 파일도 안 지워졌다**(2026-09-22에 확인했다).
tmp=""
# `[ -n "" ]`가 거짓을 돌려주면 그것이 trap의 마지막 명령이 되어 **스크립트 종료 코드가 1이 된다.**
# 치우다가 실패를 지어내지 않도록 성공으로 닫는다.
cleanup() {
  [ -n "${tmp}" ] && rm -f "${tmp}"
  return 0
}
trap cleanup EXIT

main() {
  local stamp
  stamp="$(slot_name)"

  # 파일로 떨어뜨렸다가 올린다. 스트림으로 바로 넘기면 pg_dump가 중간에 실패해도 잘린 파일이 성공한
  # 것처럼 올라간다 — **백업에서 가장 나쁜 실패는 조용히 망가진 백업이다.**
  # 앞선 실패가 남긴 것이 있으면 함께 치운다 — 이 버그가 도는 동안 매주 하나씩 쌓였다.
  find /srv -maxdepth 1 -name 'tmp.*' -type f -mmin +60 -delete 2>/dev/null || true
  tmp="$(mktemp -p /srv)"

  dump >"$tmp"
  [ -s "$tmp" ] || {
    log "dump is empty, refusing to upload"
    exit 1
  }

  docker run --rm \
    -e RCLONE_CONFIG_R2_TYPE=s3 \
    -e RCLONE_CONFIG_R2_PROVIDER=Cloudflare \
    -e RCLONE_CONFIG_R2_ENDPOINT="${BACKUP_ENDPOINT:?set BACKUP_ENDPOINT}" \
    -e RCLONE_CONFIG_R2_ACCESS_KEY_ID="${BACKUP_ACCESS_KEY:?set BACKUP_ACCESS_KEY}" \
    -e RCLONE_CONFIG_R2_SECRET_ACCESS_KEY="${BACKUP_SECRET_KEY:?set BACKUP_SECRET_KEY}" \
    -v "$tmp:/dump:ro" \
    "$RCLONE_IMAGE" copyto /dump "r2:${BUCKET}/${stamp}"

  log "uploaded ${BUCKET}/${stamp} ($(du -h "$tmp" | cut -f1), slot $((10#$(date -u +%V) % SLOTS)) of ${SLOTS})"
}

main "$@"

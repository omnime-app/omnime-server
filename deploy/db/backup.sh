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
# rclone은 설정 파일 없이 환경변수만으로 돈다. 자격은 systemd EnvironmentFile로 들어온다.
readonly RCLONE_IMAGE=rclone/rclone:1

log() { echo "[backup] $*"; }

# **custom 포맷(-Fc)으로 뜬다.** 평문 SQL보다 작고, pg_restore가 테이블 하나만 골라 되돌릴 수 있다 —
# 사고는 대개 스키마 전체가 아니라 한 곳에서 난다.
dump() {
  docker compose --project-directory "$COMPOSE_DIR" exec -T postgres \
    pg_dump --username omnime --dbname omnime --format=custom --compress=9
}

main() {
  local stamp tmp
  stamp="$(date -u +%Y/%m/%d/omnime-%Y%m%dT%H%M%SZ.dump)"

  # 파일로 떨어뜨렸다가 올린다. 스트림으로 바로 넘기면 pg_dump가 중간에 실패해도 잘린 파일이 성공한
  # 것처럼 올라간다 — **백업에서 가장 나쁜 실패는 조용히 망가진 백업이다.**
  tmp="$(mktemp -p /srv)"
  trap 'rm -f "$tmp"' EXIT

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

  log "uploaded ${BUCKET}/${stamp} ($(du -h "$tmp" | cut -f1))"
}

main "$@"

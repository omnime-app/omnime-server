#!/bin/sh
# 운영 사본 연습 ① — 사용자가 자기 터미널에서 운영 DB 덤프를 받는다(설계 14절 L6). 에이전트가 돌리지 않는다.
#
# 사용법(운영에 붙는 터널·프록시는 평소 쓰던 대로 먼저 연다):
#   export PGSERVICE=<~/.pg_service.conf의 이름>        # 또는 PGHOST·PGPORT·PGDATABASE·PGUSER를 이 셸에서만
#   export PGPASSFILE=~/.pgpass                          # 선택. 없으면 pg_dump가 비밀번호를 묻는다
#   scripts/prod-rehearsal/01-dump.sh                    # → $REHEARSAL_DIR/prod-<시각>.dump
#
# 비밀번호를 명령줄·환경변수(PGPASSWORD)·이 저장소의 파일에 넣지 않는다 — 셸 기록·대화·커밋에 남는다. PGPASSWORD가 있으면 멈춘다.
# 운영 주소도 출력하지 않는다. 덤프는 실제 회원 데이터라 저장소 밖(기본 ~/omnime-rehearsal, 권한 700)에만 두고 연습이 끝나면 지운다.

set -eu
. "$(dirname -- "$0")/env.sh"

if [ -n "${PGPASSWORD:-}" ]; then
    echo "PGPASSWORD가 설정돼 있다 — 비밀번호는 PGPASSFILE이나 프롬프트로만 준다. unset PGPASSWORD 후 다시." >&2
    exit 1
fi
if [ -z "${PGSERVICE:-}" ] && [ -z "${PGHOST:-}" ]; then
    echo "PGSERVICE 또는 PGHOST·PGDATABASE·PGUSER를 이 셸에 먼저 정한다(파일에 적지 않는다)." >&2
    exit 1
fi
# pg_dump는 이 기계의 것(17 이상)을 쓰고, 없으면 운영과 같은 이미지 안의 pg_dump를 쓴다. 접속 값은 -e 이름만 넘긴다(값은 이 셸에서
# 컨테이너로 바로 가고 명령줄·파일에 적히지 않는다). 컨테이너 안에서 localhost는 이 기계가 아니라서 host.docker.internal로 바꾼다.
use_docker=0
if command -v pg_dump >/dev/null 2>&1; then
    major=$(pg_dump --version | sed -E 's/[^0-9]*([0-9]+).*/\1/')
    [ "$major" -ge 17 ] || use_docker=1
else
    use_docker=1
fi

case "$REHEARSAL_DIR" in
    "$rehearsal_root"|"$rehearsal_root"/*) echo "덤프 자리($REHEARSAL_DIR)가 저장소 안이다 — 밖으로." >&2; exit 1 ;;
esac
mkdir -p "$REHEARSAL_DIR"
chmod 700 "$REHEARSAL_DIR"
out="$REHEARSAL_DIR/prod-$(date +%Y%m%d-%H%M%S).dump"

echo "덤프를 받는다(접속 정보는 이 셸의 libpq 환경에서) → $out"
# 사용자 정의 형식(-Fc): 02-restore.sh가 pg_restore로 넣는다. 소유자·권한은 빼고(로컬에 그 역할이 없다).
if [ "$use_docker" -eq 0 ]; then
    pg_dump --format=custom --no-owner --no-privileges --file="$out"
else
    echo "(이 기계에 pg_dump 17+가 없어 $REHEARSAL_IMAGE 안의 pg_dump를 쓴다)"
    case "${PGHOST:-}" in localhost|127.0.0.1|::1) PGHOST=host.docker.internal; export PGHOST ;; esac
    tty_flag=""
    [ -t 0 ] && tty_flag="-it"
    mounts=""
    if [ -n "${PGPASSFILE:-}" ]; then
        mounts="$mounts -v $PGPASSFILE:/run/pgpass:ro"
    fi
    service_file=${PGSERVICEFILE:-$HOME/.pg_service.conf}
    if [ -n "${PGSERVICE:-}" ] && [ -f "$service_file" ]; then
        mounts="$mounts -v $service_file:/run/pg_service.conf:ro"
    fi
    # shellcheck disable=SC2086
    docker run --rm $tty_flag --add-host=host.docker.internal:host-gateway \
        -e PGHOST -e PGPORT -e PGDATABASE -e PGUSER -e PGSERVICE -e PGSSLMODE \
        ${PGPASSFILE:+-e PGPASSFILE=/run/pgpass} ${PGSERVICE:+-e PGSERVICEFILE=/run/pg_service.conf} $mounts \
        -v "$REHEARSAL_DIR:/out" "$REHEARSAL_IMAGE" \
        pg_dump --format=custom --no-owner --no-privileges --file="/out/$(basename "$out")"
fi
chmod 600 "$out"
echo "끝: $(du -h "$out" | cut -f1). 다음: scripts/prod-rehearsal/02-restore.sh $out"

#!/bin/sh
# 운영 사본 연습 ② — 덤프를 로컬 Docker Postgres(일회용, 127.0.0.1에만)에 복원한다.
#
# 사용법: scripts/prod-rehearsal/02-restore.sh <덤프 파일>
# 이미 같은 이름의 컨테이너가 있으면 멈춘다 — 앞 연습을 05-teardown.sh로 치운 뒤 다시. 다른 컨테이너·Docker Desktop은 건드리지 않는다.

set -eu
. "$(dirname -- "$0")/env.sh"

dump=${1:?usage: 02-restore.sh <dump-file>}
[ -f "$dump" ] || { echo "덤프가 없다: $dump" >&2; exit 1; }
if docker ps -a --format '{{.Names}}' | grep -qx "$REHEARSAL_CONTAINER"; then
    echo "컨테이너 $REHEARSAL_CONTAINER 가 이미 있다 — 05-teardown.sh 먼저." >&2
    exit 1
fi

docker run -d --name "$REHEARSAL_CONTAINER" \
    -e POSTGRES_HOST_AUTH_METHOD=trust -e POSTGRES_DB="$REHEARSAL_DB" \
    -p "127.0.0.1:$REHEARSAL_PORT:5432" "$REHEARSAL_IMAGE" >/dev/null
printf '기동을 기다린다'
i=0
until docker exec "$REHEARSAL_CONTAINER" pg_isready -U postgres -d "$REHEARSAL_DB" >/dev/null 2>&1; do
    i=$((i + 1))
    [ "$i" -lt 60 ] || { echo " 실패"; exit 1; }
    printf '.'
    sleep 1
done
echo

docker cp "$dump" "$REHEARSAL_CONTAINER:/tmp/prod.dump"
# 복원 중 오류(확장·역할)가 하나라도 있으면 멈춘다 — 반쯤 들어간 사본으로 수를 세면 틀린 결론이 난다.
docker exec "$REHEARSAL_CONTAINER" pg_restore -U postgres -d "$REHEARSAL_DB" --no-owner --no-privileges --exit-on-error /tmp/prod.dump
docker exec "$REHEARSAL_CONTAINER" rm -f /tmp/prod.dump
docker exec "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -Atc \
    "SELECT 'flyway 마지막 버전: ' || version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1"
# 운영 사본 표식 — ③(EncryptedColumnScrubber)은 이 주석이 있는 DB에만 쓴다. 같은 포트로 운영에 가는 터널이 열려 있어도 그쪽에는 표식이 없다.
docker exec "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -v ON_ERROR_STOP=1 -qc \
    "COMMENT ON DATABASE \"$REHEARSAL_DB\" IS '$REHEARSAL_MARKER'"
echo "복원 끝(127.0.0.1:$REHEARSAL_PORT/$REHEARSAL_DB). 다음: scripts/prod-rehearsal/03-scrub.sh"

#!/bin/sh
# 운영 사본 연습 ⑤ — 이 연습이 만든 컨테이너만 지운다(Docker Desktop·다른 컨테이너는 그대로). 덤프·결과 파일은 지우지 않으니
# 확인이 끝나면 $REHEARSAL_DIR를 직접 지운다(실제 회원 데이터).
#
# 사용법: scripts/prod-rehearsal/05-teardown.sh

set -eu
. "$(dirname -- "$0")/env.sh"

if docker ps -a --format '{{.Names}}' | grep -qx "$REHEARSAL_CONTAINER"; then
    docker rm -f "$REHEARSAL_CONTAINER" >/dev/null
    echo "지움: $REHEARSAL_CONTAINER"
else
    echo "없음: $REHEARSAL_CONTAINER"
fi
echo "남은 덤프·결과: $REHEARSAL_DIR (끝나면 rm -rf로 지운다)"

#!/bin/sh
# 운영 사본 연습 ③ — 잠근 칸(_enc)을 시험 열쇠로 잠근 가짜 값으로 바꾼다(EncryptedColumnScrubber). 운영 열쇠는 쓰지 않는다.
# 대화 기록·받은 메시지 표는 줄째 지운다(재설계 밖). 모르는 _enc 칸이 있으면 아무것도 바꾸지 않고 멈춘다.
# 그 뒤로 이 사본은 시험 열쇠(application-test.yml)로 뜬 서버가 읽는다.
#
# 사용법: scripts/prod-rehearsal/03-scrub.sh

set -eu
. "$(dirname -- "$0")/env.sh"

cd "$rehearsal_root"
./gradlew -q :infrastructure:persistence:scrubEncryptedColumns \
    -Pscrub.url="jdbc:postgresql://127.0.0.1:$REHEARSAL_PORT/$REHEARSAL_DB" -Pscrub.user=postgres
echo "다음: scripts/prod-rehearsal/04-check.sh (옮기기 전 수) → 마이그레이션 → 04-check.sh (옮긴 뒤 수)"

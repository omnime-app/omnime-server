#!/bin/sh
# 운영 사본 연습 ③ — 사본의 사람에 대한 값을 가짜로 바꾼다(EncryptedColumnScrubber). 잠근 칸(_enc)은 시험 열쇠로 잠근 가짜 값, 평문 개인정보
# (닉네임·연동 계정·방 이름·방 id 등)는 뜻이 남는 가짜 값(같은 원래 값 → 같은 가짜 값), 대화 기록·받은 메시지·문의·운영 기록·로그인 계정·푸시 토큰
# 표는 줄째 지운다. 분류 안 된 글 칸이 하나라도 있으면 아무것도 바꾸지 않고 멈춘다. 운영 열쇠는 쓰지 않는다.
# 그 뒤로 이 사본은 시험 열쇠(application-test.yml)로 뜬 서버가 읽는다.
#
# 운영과 섞이지 않게 두 겹으로 확인한다: (1) 이 포트가 ②가 띄운 컨테이너의 127.0.0.1 포트이고 그 DB에 표식이 있는지 docker로 먼저 보고,
# (2) 스크러버가 쓰기 전에 붙은 DB의 표식(COMMENT ON DATABASE)을 다시 본다 — 같은 포트에 운영 터널이 열려 있으면 (2)에서 멈춘다.
#
# 사용법: scripts/prod-rehearsal/03-scrub.sh

set -eu
. "$(dirname -- "$0")/env.sh"

if [ "$(docker inspect -f '{{.State.Running}}' "$REHEARSAL_CONTAINER" 2>/dev/null)" != "true" ]; then
    echo "컨테이너 $REHEARSAL_CONTAINER 가 떠 있지 않다 — 02-restore.sh 먼저." >&2
    exit 1
fi
bound=$(docker port "$REHEARSAL_CONTAINER" 5432/tcp | head -n 1)
if [ "$bound" != "127.0.0.1:$REHEARSAL_PORT" ]; then
    echo "컨테이너의 포트가 127.0.0.1:$REHEARSAL_PORT 가 아니다($bound) — 멈춘다." >&2
    exit 1
fi
marker=$(docker exec "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -Atc \
    "SELECT shobj_description(oid, 'pg_database') FROM pg_database WHERE datname = current_database()")
if [ "$marker" != "$REHEARSAL_MARKER" ]; then
    echo "사본 표식이 없다 — 02-restore.sh가 만든 사본이 아니다. 멈춘다." >&2
    exit 1
fi

cd "$rehearsal_root"
./gradlew -q :infrastructure:persistence:scrubEncryptedColumns \
    -Pscrub.url="jdbc:postgresql://127.0.0.1:$REHEARSAL_PORT/$REHEARSAL_DB" -Pscrub.user=postgres
echo "다음: scripts/prod-rehearsal/04-check.sh (옮기기 전 수) → 마이그레이션 → 04-check.sh (옮긴 뒤 수)"

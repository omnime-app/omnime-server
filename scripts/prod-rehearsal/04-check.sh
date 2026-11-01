#!/bin/sh
# 운영 사본 연습 ④ — 점검 조회문(0줄이어야 함)과 갈래별 수 세기를 사본에 돌린다. 옮기기 전과 후에 한 번씩 돌려 결과 파일을 견준다.
#
# 사용법: scripts/prod-rehearsal/04-check.sh <이름표>     # 예: before, after → $REHEARSAL_DIR/check-<이름표>-<시각>.txt
#
# 점검: infrastructure/persistence/src/testFixtures/resources/prod-shape/invariants.sql(시험 ProdShapeWorldTest와 같은 파일)
# 수 세기: scripts/prod-rehearsal/counts.sql(재설계 PR이 갈래마다 "옮긴 뒤" 조회문을 채운다)

set -eu
. "$(dirname -- "$0")/env.sh"

label=${1:?usage: 04-check.sh <label>}
checks="$rehearsal_root/infrastructure/persistence/src/testFixtures/resources/prod-shape/invariants.sql"
counts="$rehearsal_root/scripts/prod-rehearsal/counts.sql"
out="$REHEARSAL_DIR/check-$label-$(date +%Y%m%d-%H%M%S).txt"

# 점검 덩어리마다 "이름 · 어긴 줄 수" 한 줄로 바꾼다. 조회문은 파일 그대로 — 시험과 같은 문장을 돈다.
wrapped=$(awk '
    /^-- check:/ { if (name != "") emit(); name = $3; sql = ""; next }
    name == "" { next }
    /^--/ { next }
    { sql = sql "\n" $0 }
    END { if (name != "") emit() }
    function emit() { sub(/;[[:space:]]*$/, "", sql); printf "SELECT rpad(%c%s%c, 44) || COUNT(*) FROM (%s\n) broken;\n", 39, name, 39, sql }
' "$checks")

{
    echo "# 점검(0이어야 함) — $label"
    printf '%s\n' "$wrapped" | docker exec -i "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -At -v ON_ERROR_STOP=1
    echo
    echo "# 갈래별 수 — $label"
    docker exec -i "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -At -F ' | ' -v ON_ERROR_STOP=1 < "$counts"
} | tee "$out"
echo "저장: $out"

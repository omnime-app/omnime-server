#!/bin/sh
# 운영 사본 연습 ④ — 점검 조회문(0줄이어야 함)과 갈래별 수 세기를 사본에 돌린다. 옮기기 전과 후에 한 번씩 돌려 결과 파일을 견준다.
#
# 사용법: scripts/prod-rehearsal/04-check.sh <이름표>     # 예: before, after → $REHEARSAL_DIR/check-<이름표>-<시각>.txt
#
# 점검: 이름표가 before면 prod-shape/invariants-baseline.sql(옮기기 전 스키마판), 아니면 prod-shape/invariants.sql(옮긴 뒤 — 시험 ProdShapeWorldTest와 같은 파일)
# 수 세기: 이름표가 before면 scripts/prod-rehearsal/counts.sql(옮기기 전 표·칸으로), 아니면 counts-after.sql(옮긴 뒤 새 표로).
#         옛 칸은 옮긴 뒤 없고 새 표는 옮기기 전에 없어서 한 파일로 두 번 돌 수 없다 — 줄 이름이 같아 두 결과 파일을 줄끼리 견준다.

set -eu
. "$(dirname -- "$0")/env.sh"

label=${1:?usage: 04-check.sh <label>}
shapes="$rehearsal_root/infrastructure/persistence/src/testFixtures/resources/prod-shape"
if [ "$label" = before ]; then
    checks="$shapes/invariants-baseline.sql"
    counts="$rehearsal_root/scripts/prod-rehearsal/counts.sql"
else
    checks="$shapes/invariants.sql"
    counts="$rehearsal_root/scripts/prod-rehearsal/counts-after.sql"
fi
out="$REHEARSAL_DIR/check-$label-$(date +%Y%m%d-%H%M%S).txt"

# 점검 덩어리마다 "이름 · 어긴 줄 수" 한 줄로 바꾼다. 조회문은 파일 그대로 — 시험과 같은 문장을 돈다. 줄 전체 주석(앞에 빈칸이 있어도)은
# 덩어리 어디서든 버린다(ProdShapeChecks.parse와 같다). 닫는 괄호는 새 줄에 둔다 — 마지막 줄 끝 주석이 괄호를 먹지 않게.
wrapped=$(awk '
    /^-- check:/ { if (name != "") emit(); name = $3; sql = ""; next }
    name == "" { next }
    /^[[:space:]]*--/ { next }
    { sql = sql "\n" $0 }
    END { if (name != "") emit() }
    function emit() { sub(/;[[:space:]]*$/, "", sql); printf "SELECT rpad(%c%s%c, 44) || %c %c || COUNT(*) FROM (%s\n) broken;\n", 39, name, 39, 39, 39, sql }
' "$checks")

results=$(printf '%s\n' "$wrapped" | docker exec -i "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -At -v ON_ERROR_STOP=1)
{
    echo "# 점검(0이어야 함) — $label"
    printf '%s\n' "$results"
    echo
    echo "# 갈래별 수 — $label"
    docker exec -i "$REHEARSAL_CONTAINER" psql -U postgres -d "$REHEARSAL_DB" -At -F ' | ' -v ON_ERROR_STOP=1 < "$counts"
} | tee "$out"
echo "저장: $out"

# 점검이 하나라도 0이 아니면 실패로 끝난다 — 넘어가지 않게.
failing=$(printf '%s\n' "$results" | awk '$NF != "0"' )
if [ -n "$failing" ]; then
    echo "0이 아닌 점검:" >&2
    printf '%s\n' "$failing" >&2
    exit 1
fi

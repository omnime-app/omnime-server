#!/bin/sh
# 에이전트용 문서의 크기를 검사한다. 규칙은 AGENTS.md / .agent/harness.md에 있다.
#
# 사용법:
#   scripts/check-docs.sh              # 저장소 전체
#   scripts/check-docs.sh <file>...    # 지정한 파일만
#
# 통과하면 0, 위반이 있으면 1. CI·에디터·에이전트 훅이 같은 검사를 쓴다.
#
# 왜 100줄인가: 상시 로드되는 지침이 길어질수록 준수율이 떨어진다. 길어졌다는 것은
# 한 파일이 여러 관심사를 담고 있다는 신호이므로, 늘리지 말고 쪼갠다.

set -u

LIMIT=100
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
violations=0

# 에이전트가 읽는 문서만 대상. README.md 같은 사람용 문서는 제외한다.
is_agent_doc() {
    case "${1#"$root"/}" in
        AGENTS.md | .agent/*.md | .claude/rules/*.md | .claude/skills/*/SKILL.md) return 0 ;;
        *) return 1 ;;
    esac
}

check_file() {
    file=$1
    [ -f "$file" ] || return 0
    is_agent_doc "$file" || return 0

    lines=$(wc -l < "$file" | tr -d ' ')
    [ "$lines" -le "$LIMIT" ] && return 0

    violations=$((violations + 1))
    printf 'VIOLATION 문서가 %s줄로 %s줄 제한을 넘었다: %s\n' "$lines" "$LIMIT" "${file#"$root"/}"
    printf '  Fix: 관심사 하나를 아래 중 한 곳으로 옮기고 원본에는 한 줄 링크만 남긴다\n'
    printf '       - 편집 대상 경로에서만 필요한 규칙 -> .claude/rules/<주제>.md (paths: 스코프)\n'
    printf '       - 항상 필요한 배경/의도       -> .agent/<주제>.md\n'
    printf '       - 기계로 검사 가능한 규칙      -> scripts/ 아래 검사로 내린다\n'
}

if [ "$#" -gt 0 ]; then
    for f in "$@"; do check_file "$f"; done
else
    check_file "$root/AGENTS.md"
    for f in "$root"/.agent/*.md "$root"/.claude/rules/*.md "$root"/.claude/skills/*/SKILL.md; do
        check_file "$f"
    done
fi

if [ "$violations" -eq 0 ]; then
    echo "OK: 에이전트 문서가 모두 ${LIMIT}줄 이하다"
    exit 0
fi

echo ''
echo "${violations}개 위반. 근거는 .agent/harness.md '문서 크기'."
exit 1

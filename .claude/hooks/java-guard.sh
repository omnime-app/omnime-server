#!/bin/bash
# Omnime Server — PostToolUse(Write|Edit) 가드
#
# 목적: AGENTS.md의 컨벤션 중 기계로 검증 가능한 것을 산문이 아니라 결정적 피드백으로 강제한다.
#   1. 편집된 파일이 속한 Gradle 모듈에 spotlessApply를 자동 적용한다.
#   2. 아키텍처 규칙 위반이 남으면 JSON으로 차단 사유를 돌려주어 즉시 고치게 한다.
#   3. 에이전트 문서가 100줄을 넘으면 차단해서 쪼개게 한다.

set -uo pipefail

root="${CLAUDE_PROJECT_DIR:-$(cd "$(dirname "$0")/../.." && pwd)}"
cd "$root" || exit 0

payload=$(cat)
file=$(printf '%s' "$payload" | jq -r '.tool_response.filePath // .tool_input.file_path // empty')

[ -n "$file" ] || exit 0
case "$file" in
    *.java | */build.gradle | *.yml | *.sql | *.md) ;;
    *) exit 0 ;;
esac
[ -f "$file" ] || exit 0

rel="${file#"$root"/}"
notes=()

# 1. 편집된 파일이 속한 모듈만 포맷한다 (전체 빌드보다 빠르다)
if [ "${rel##*.}" = "java" ]; then
    module=$(printf '%s' "$rel" | awk -F/ '
        $1 == "app" || $1 == "domain" || $1 == "infrastructure" || $1 == "support" { print ":" $1 ":" $2 }')
    if [ -n "$module" ]; then
        ./gradlew "${module}:spotlessApply" -q >/dev/null 2>&1 \
            || notes+=("spotlessApply(${module})가 실패했다. ./gradlew ${module}:spotlessApply를 직접 확인할 것.")
    fi
fi

# 2. 아키텍처 위반은 되돌려준다
if ! violations=$(sh "$root/scripts/check-architecture.sh" "$file" 2>&1); then
    reason="아키텍처 규칙 위반이다. 규칙을 완화하지 말고 코드를 고칠 것. 근거는 AGENTS.md '모듈과 의존 규칙'.

$violations"
    jq -n --arg r "$reason" '{decision: "block", reason: $r}'
    exit 0
fi

# 3. 에이전트 문서가 길어지면 쪼개게 한다
if ! oversized=$(sh "$root/scripts/check-docs.sh" "$file" 2>&1); then
    reason="에이전트 문서가 길어졌다. 내용을 줄이지 말고 관심사 단위로 쪼갤 것. 근거는 .agent/harness.md '문서 크기'.

$oversized"
    jq -n --arg r "$reason" '{decision: "block", reason: $r}'
    exit 0
fi

if [ ${#notes[@]} -gt 0 ]; then
    jq -n --arg m "${notes[*]}" '{systemMessage: $m}'
fi

exit 0

#!/bin/bash
# Omnime Server — Stop 게이트
#
# 턴을 끝내기 전에 저장소가 깨끗한지 검사한다. 빠른 검사만 한다.
# 컴파일/테스트는 느리므로 여기 넣지 않고 /verify에 맡긴다.

set -uo pipefail

root="${CLAUDE_PROJECT_DIR:-$(cd "$(dirname "$0")/../.." && pwd)}"
cd "$root" || exit 0

problems=()

# 1. 아키텍처 규칙 (domain -> infrastructure, Spring 누수, application.yml 비대화)
if ! violations=$(sh "$root/scripts/check-architecture.sh" 2>&1); then
    problems+=("아키텍처 규칙 위반이 남아 있다. 규칙을 완화하지 말고 코드를 고칠 것.

$violations")
fi

# 2. 마이그레이션 위치·이름 (legacy/ 봉인, 2026/ 타임스탬프)
if ! badmigrations=$(sh "$root/scripts/check-migrations.sh" 2>&1); then
    problems+=("마이그레이션 규칙 위반이 남아 있다.

$badmigrations")
fi

# 3. 에이전트 문서 크기
if ! oversized=$(sh "$root/scripts/check-docs.sh" 2>&1); then
    problems+=("에이전트 문서가 100줄 제한을 넘었다. 관심사 단위로 쪼갤 것.

$oversized")
fi

# 4. secret/.env*의 실제 값이 저장소 파일에 들어갔는지 (출력에는 파일·키 이름만 나온다)
if ! leaked=$(sh "$root/scripts/check-secrets.sh" 2>&1); then
    problems+=("secret 값이 저장소 파일에 들어 있다. 값을 지우고 환경변수 참조로 바꿀 것. 값을 대화나 출력에 옮기지 않는다.

$leaked")
fi

# 5. 포맷 미적용
if [ -x ./gradlew ]; then
    if ! ./gradlew spotlessCheck -q >/dev/null 2>&1; then
        problems+=("Spotless 미적용 파일이 있다. \`./gradlew spotlessApply\`를 실행할 것. 손으로 고치지 않는다.")
    fi
fi

if [ ${#problems[@]} -gt 0 ]; then
    reason=$(printf '%s\n\n' "${problems[@]}")
    jq -n --arg r "$reason" '{decision: "block", reason: $r}'
fi

exit 0

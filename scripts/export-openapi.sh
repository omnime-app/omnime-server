#!/bin/sh
# OpenAPI 스펙을 파일로 내보낸다. 산출물 두 개:
#   api/openapi.json  — 전체 스펙. 코드 생성과 세부 확인용.
#   api/API.md        — 엔드포인트 요약. 에이전트가 "무슨 API가 있나"를 볼 때 읽는 파일.
#
# 요약본을 따로 두는 이유: 전체 스펙은 $ref 체인 때문에 수천 줄이라 매번 읽히기엔 비싸다.
# 요약을 먼저 읽고 필요한 엔드포인트만 스펙에서 확인하는 게 토큰이 훨씬 덜 든다.
#
# 사용법: docker compose up -d 후 scripts/export-openapi.sh

set -eu

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$root"

port=${PORT:-8080}
if curl -s -o /dev/null -m 2 "http://localhost:$port/actuator/health"; then
    echo "이미 떠 있는 서버에서 스펙을 가져온다 (port $port)"
    started=""
else
    echo "서버를 띄운다..."
    # 스펙만 뽑으려고 띄우는 서버라 비밀은 버릴 값으로 채운다. .env를 export하지 않은 셸에서도 떠야 한다 —
    # 기동에 필요한 값이 하나라도 비면 서버가 뜨지 않고, 그러면 사람이 API.md를 손으로 고치게 된다.
    # INTEGRATION_ENCRYPTION_KEY·OMNIME_DATA_KEY_V1은 32바이트를 Base64로 적은 것이어야 한다("omnime-openapi-export-key-32byte").
    # 데이터 키가 빠지면 DataCipher가 기동을 막는다(열 암호화 도입 뒤). 모임 초대 코드 열쇠도 비면 기동이 멈춘다.
    JWT_SECRET=${JWT_SECRET:-omnime-openapi-export-secret-32b} \
        INTEGRATION_ENCRYPTION_KEY=${INTEGRATION_ENCRYPTION_KEY:-b21uaW1lLW9wZW5hcGktZXhwb3J0LWtleS0zMmJ5dGU=} \
        OMNIME_DATA_KEY_V1=${OMNIME_DATA_KEY_V1:-b21uaW1lLW9wZW5hcGktZXhwb3J0LWtleS0zMmJ5dGU=} \
        OMNIME_TEAM_INVITE_CODE_SECRET=${OMNIME_TEAM_INVITE_CODE_SECRET:-b21uaW1lLW9wZW5hcGktdGVhbS1pbnZpdGUta2V5LTMy} \
        ./gradlew :app:api:bootRun > /tmp/omnime-openapi.log 2>&1 &
    started=$!
    for _ in $(seq 1 60); do
        curl -s -o /dev/null -m 2 "http://localhost:$port/actuator/health" && break
        sleep 1
    done
fi

if ! curl -sf "http://localhost:$port/v3/api-docs" -o api/openapi.json; then
    echo "스펙을 받지 못했다. 서버 기동 로그: /tmp/omnime-openapi.log" >&2
    [ -n "$started" ] && kill "$started" 2>/dev/null
    exit 1
fi
python3 scripts/openapi_digest.py api/openapi.json api/API.md

[ -n "$started" ] && kill "$started" 2>/dev/null || true

echo "api/openapi.json  $(wc -l < api/openapi.json | tr -d ' ') 줄"
echo "api/API.md        $(wc -l < api/API.md | tr -d ' ') 줄"

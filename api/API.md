# Omnime API — 엔드포인트 요약

OpenAPI 3.1.0 · 버전 v1

**이 파일은 `scripts/export-openapi.sh`가 생성한다. 직접 고치지 말 것.**
전체 스펙은 `api/openapi.json`에 있다. 여기서 엔드포인트를 찾고, 세부는 그쪽에서 본다.

인증이 필요한 엔드포인트는 `Authorization: Bearer <accessToken>` 를 요구한다.

## GET /admin/v1/admins
관리자 계정 목록
인증: 필요 (Bearer)

관리자 계정 전부(정지 포함, 이메일 차례). 비밀번호 해시는 싣지 않는다. lastSignedInAt은 한 번도 로그인하지 않았으면 null.
OWNER만.

응답 200 (조회 성공):
```json
[
  {
    "createdAt": "string(date-time)",
    "email": "string",
    "id": "string(uuid)",
    "lastSignedInAt": "string(date-time)",
    "role": "VIEWER | OPERATOR | OWNER",
    "status": "ACTIVE | SUSPENDED"
  }
]
```
응답 403 (OWNER가 아니다):
```json
[
  {
    "createdAt": "string(date-time)",
    "email": "string",
    "id": "string(uuid)",
    "lastSignedInAt": "string(date-time)",
    "role": "VIEWER | OPERATOR | OWNER",
    "status": "ACTIVE | SUSPENDED"
  }
]
```

## POST /admin/v1/admins
관리자 계정 만들기
인증: 필요 (Bearer)

이메일·초기 비밀번호·역할(VIEWER|OPERATOR|OWNER)로 계정을 만든다. 상태는 ACTIVE. 비밀번호는 12자 이상 72바이트 이하이고
bcrypt 해시로만 저장된다 — 응답·로그·감사 기록에 실리지 않으니 만든 사람이 따로 전한다. 이메일은 소문자로 접고, 대소문자만
다른 같은 이메일이 있으면 409 ADMIN_EMAIL_TAKEN. OWNER만, 감사 로그 MANAGE_ADMIN(detail: create role=…).

요청 본문:
```json
{
  "email": "string(email)",
  "password": "string",
  "role": "VIEWER | OPERATOR | OWNER"
}
```

응답 201 (만듦 — 그 계정의 줄):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 400 (본문 모양이 틀렸다, 비밀번호가 12자보다 짧거나 72바이트보다 길다(ADMIN_PASSWORD_INVALID)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 403 (OWNER가 아니다):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 409 (같은 이메일의 계정이 있다(ADMIN_EMAIL_TAKEN)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```

## PUT /admin/v1/admins/{adminId}/role
관리자 역할 바꾸기
인증: 필요 (Bearer)

다른 관리자의 역할을 바꾼다. 그 사람의 다음 요청부터 먹는다(이미 받은 세션 그대로). 같은 역할이면 아무것도 하지 않는다.
자기 자신은 바꿀 수 없다(400 ADMIN_SELF_CHANGE). 정지되지 않은 OWNER가 하나도 남지 않게 되면 409 ADMIN_LAST_OWNER.
두 OWNER가 동시에 서로를 강등하면 먼저 처리된 쪽만 되고 다른 쪽은 403이다(이미 OWNER가 아니므로). OWNER만, 감사 로그
MANAGE_ADMIN(detail: role=이전->이후).

파라미터:
- `adminId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "role": "VIEWER | OPERATOR | OWNER"
}
```

응답 200 (바꿈 — 그 계정의 줄):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 400 (자기 자신이다(ADMIN_SELF_CHANGE), 역할 값이 틀렸다):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 403 (OWNER가 아니다(처리 직전에 강등된 경우 포함)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 404 (그런 관리자가 없다(ADMIN_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 409 (마지막 활성 OWNER다(ADMIN_LAST_OWNER)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```

## PUT /admin/v1/admins/{adminId}/suspension
관리자 정지
인증: 필요 (Bearer)

다른 관리자를 정지한다. 그 사람이 이미 받은 세션도 다음 요청부터 모든 관리 API에서 403이고 로그인도 막힌다. 운영 채널 버튼도
먹지 않는다. 이미 정지돼 있으면 그대로. 자기 자신은 400 ADMIN_SELF_CHANGE, 마지막 활성 OWNER면 409 ADMIN_LAST_OWNER.
OWNER만, 감사 로그 MANAGE_ADMIN(detail: status=ACTIVE->SUSPENDED).

파라미터:
- `adminId` (path, 필수): string(uuid)

응답 200 (정지함 — 그 계정의 줄):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 400 (자기 자신이다(ADMIN_SELF_CHANGE)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 403 (OWNER가 아니다):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 404 (그런 관리자가 없다(ADMIN_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 409 (마지막 활성 OWNER다(ADMIN_LAST_OWNER)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```

## DELETE /admin/v1/admins/{adminId}/suspension
관리자 정지 풀기
인증: 필요 (Bearer)

정지를 푼다. 역할은 정지 전 그대로다. 이미 활성이면 그대로. OWNER만, 감사 로그 MANAGE_ADMIN(detail: status=SUSPENDED->ACTIVE).

파라미터:
- `adminId` (path, 필수): string(uuid)

응답 200 (풀었음 — 그 계정의 줄):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 400 (자기 자신이다(ADMIN_SELF_CHANGE)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 403 (OWNER가 아니다):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```
응답 404 (그런 관리자가 없다(ADMIN_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "email": "string",
  "id": "string(uuid)",
  "lastSignedInAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER",
  "status": "ACTIVE | SUSPENDED"
}
```

## GET /admin/v1/ai/cost
AI › 비용
인증: 필요 (Bearer)

원천은 사용량 장부(ai_usage_records). totalKrw·userInitiatedKrw(사람이 누른 요청)·automaticKrw(메신저 자동)는
원 정수, costPerRequestKrw(합계 ÷ 기간 안 해석 잡 수)·costPerActiveUserKrw(합계 ÷ 활성 사용자)는 소수 한 자리다.
usersOverBudget은 기간 안 비용이 제 요금제의 한 달 예산 이상인 사람(기간을 한 달로 줄 때 뜻이 맞는다).
assumedRevenueKrw는 Plus 가정 매출(설정 admin.metrics.assumed-monthly-revenue-krw), costLineKrw는 그
revenueShareLimit(13%) 선, revenueShare는 합계 ÷ 가정 매출(가정 매출이 0이면 비어 있다). daily는 UTC 날마다의
[date, costKrw, cumulativeKrw], byPromptModel은 지시문 판 × 모델별 [prompt, model, calls, costKrw]다.
unpricedCalls는 제공자가 비용을 알려 주지 않아 0으로 센 부름 수다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "activeUsers": "integer(int64)",
  "assumedRevenueKrw": "integer(int64)",
  "automaticKrw": "integer(int64)",
  "automaticShare": "number(double)",
  "byPromptModel": [
    {
      "calls": "...",
      "costKrw": "...",
      "model": "...",
      "prompt": "..."
    }
  ],
  "calls": "integer(int64)",
  "costLineKrw": "integer(int64)",
  "costPerActiveUserKrw": "number(double)",
  "costPerRequestKrw": "number(double)",
  "daily": [
    {
      "costKrw": "...",
      "cumulativeKrw": "...",
      "date": "..."
    }
  ],
  "excludeTestUsers": "boolean",
  "krwPerUsd": "number",
  "requests": "integer(int64)",
  "revenueShare": "number(double)",
  "revenueShareLimit": "number(double)",
  "totalKrw": "integer(int64)",
  "unpricedCalls": "integer(int64)",
  "userInitiatedKrw": "integer(int64)",
  "userInitiatedShare": "number(double)",
  "usersOverBudget": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "activeUsers": "integer(int64)",
  "assumedRevenueKrw": "integer(int64)",
  "automaticKrw": "integer(int64)",
  "automaticShare": "number(double)",
  "byPromptModel": [
    {
      "calls": "...",
      "costKrw": "...",
      "model": "...",
      "prompt": "..."
    }
  ],
  "calls": "integer(int64)",
  "costLineKrw": "integer(int64)",
  "costPerActiveUserKrw": "number(double)",
  "costPerRequestKrw": "number(double)",
  "daily": [
    {
      "costKrw": "...",
      "cumulativeKrw": "...",
      "date": "..."
    }
  ],
  "excludeTestUsers": "boolean",
  "krwPerUsd": "number",
  "requests": "integer(int64)",
  "revenueShare": "number(double)",
  "revenueShareLimit": "number(double)",
  "totalKrw": "integer(int64)",
  "unpricedCalls": "integer(int64)",
  "userInitiatedKrw": "integer(int64)",
  "userInitiatedShare": "number(double)",
  "usersOverBudget": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/ai/prompts
AI 지시문 목록
인증: 필요 (Bearer)

열쇠(router·room-router·room-create·room-modify·create·modify·view·analyze)마다 지금 켜진 판과 올린 판들.
판은 배포 때 서버가 올린다 — 새 판은 후보이고 켜기 전까지 쓰지 않는다. readable이 거짓인 판(이 서버가 답 모양을
읽지 못함)은 켤 수 없다 — 글이 이 서버가 채우지 않는 값을 바라는 판도 켜기에서 거절된다. activatedBy가 비어 있으면 서버가 스스로 켰다(처음 배포, 또는 켜진 판을 새 서버가 읽지 못할 때).
글은 싣지 않는다. VIEWER 이상.

응답 200 (조회 성공):
```json
[
  {
    "activatedAt": "string(date-time)",
    "activatedBy": "string(uuid)",
    "activeVersion": "string",
    "key": "string",
    "versions": [
      "..."
    ]
  }
]
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
[
  {
    "activatedAt": "string(date-time)",
    "activatedBy": "string(uuid)",
    "activeVersion": "string",
    "key": "string",
    "versions": [
      "..."
    ]
  }
]
```

## POST /admin/v1/ai/prompts/{key}/activations
AI 지시문 판 켜기
인증: 필요 (Bearer)

그 판을 켠다. 이 서버는 곧바로, 다른 서버는 1분 안에 새 판으로 지시문을 만든다 — 그 뒤 모든 사용자의 해석·분석이
새 판의 글로 모델에게 가고 새 판 이름으로 기록된다. 이미 켜진 판이면 아무것도 쓰지 않고 changed가 거짓이다.
OWNER만, 감사 로그(ACTIVATE_AI_PROMPT).

파라미터:
- `key` (path, 필수): string

요청 본문:
```json
{
  "version": "string"
}
```

응답 200 (켬(또는 이미 켜져 있음)):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 400 (version이 비었다):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 403 (정지된 계정이거나 OWNER가 아님):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 404 (그런 열쇠나 판이 없다):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 409 (이 서버가 쓸 수 없는 판이다 — 답 모양이 다르거나 채우지 않는 값을 바란다(PROMPT_VERSION_NOT_READABLE)):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```

## POST /admin/v1/ai/prompts/{key}/rollback
AI 지시문 되돌리기
인증: 필요 (Bearer)

지금 판 바로 앞에 켜져 있던 다른 판을 다시 켠다(켠 기록 한 줄이 더 쌓인다). 두 번 되돌리면 다시 돌아온다.
OWNER만, 감사 로그(ROLL_BACK_AI_PROMPT).

파라미터:
- `key` (path, 필수): string

응답 200 (되돌림):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 403 (정지된 계정이거나 OWNER가 아님):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 404 (켠 적이 없는 열쇠다):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```
응답 409 (되돌릴 앞 판이 없거나(PROMPT_NO_EARLIER_VERSION) 앞 판을 이 서버가 쓸 수 없다(PROMPT_VERSION_NOT_READABLE)):
```json
{
  "activatedAt": "string(date-time)",
  "changed": "boolean",
  "id": "string(uuid)",
  "key": "string",
  "version": "string"
}
```

## GET /admin/v1/ai/prompts/{key}/versions/{version}
AI 지시문 판의 글
인증: 필요 (Bearer)

조각을 푼 글. 끼우는 값은 {maxSteps}처럼 이름 그대로다(모델에게 갈 때 채운다). VIEWER 이상.

파라미터:
- `key` (path, 필수): string
- `version` (path, 필수): string

응답 200 (조회 성공):
```json
{
  "body": "string",
  "key": "string",
  "schema": "integer(int32)",
  "version": "string"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "body": "string",
  "key": "string",
  "schema": "integer(int32)",
  "version": "string"
}
```
응답 404 (그런 열쇠나 판이 없다):
```json
{
  "body": "string",
  "key": "string",
  "schema": "integer(int32)",
  "version": "string"
}
```

## GET /admin/v1/app-versions
버전 정책 전체
인증: 필요 (Bearer)

플랫폼마다 최소·최신 버전과 마지막으로 바꾼 때. VIEWER 이상.

응답 200 (조회 성공):
```json
[
  {
    "latestVersion": "string",
    "minimumVersion": "string",
    "platform": "string",
    "updatedAt": "string(date-time)"
  }
]
```
응답 403 (관리자 권한 없음):
```json
[
  {
    "latestVersion": "string",
    "minimumVersion": "string",
    "platform": "string",
    "updatedAt": "string(date-time)"
  }
]
```

## PUT /admin/v1/app-versions/{platform}
버전 정책 고치기
인증: 필요 (Bearer)

OPERATOR 이상. 곧바로 적용된다 — 앱은 켤 때와 앞으로 돌아올 때 묻는다. 최소를 올리면 그보다 낮은 앱이 업데이트하기 전까지 막히므로 새 버전이 스토어에 나간 뒤에 올린다. EDIT_APP_VERSION_POLICY가 감사 로그에 남는다.

파라미터:
- `platform` (path, 필수): string

요청 본문:
```json
{
  "latestVersion": "string",
  "minimumVersion": "string"
}
```

응답 200 (고침):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string",
  "platform": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (버전이 1.6.1 꼴이 아니거나 최소가 최신보다 높음(code INVALID_APP_VERSION_POLICY)):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string",
  "platform": "string",
  "updatedAt": "string(date-time)"
}
```
응답 403 (OPERATOR 미만):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string",
  "platform": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (정책이 없는 플랫폼):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string",
  "platform": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /admin/v1/audit-logs
운영 기록
인증: 필요 (Bearer)

최근 차례. 조건은 모두 선택 — adminId, action(AdminAuditAction 이름: VIEW_REPORT_ORIGINAL·RESOLVE_REPORT·HIDE_TEAM·
UNHIDE_TEAM·SUSPEND_USER·UNSUSPEND_USER·VIEW_TEAM_ORIGINAL·ADD_BANNED_WORDS·REMOVE_BANNED_WORD 등), targetType·targetId,
기간 from 이상 to 미만. page 0부터, size 기본 20·최대 50. OWNER만. 이 조회는 기록하지 않는다.

파라미터:
- `adminId` (query, 선택): string(uuid)
- `action` (query, 선택): string
- `targetType` (query, 선택): string
- `targetId` (query, 선택): string(uuid)
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "action": "...",
      "adminEmail": "...",
      "adminId": "...",
      "createdAt": "...",
      "detail": "...",
      "id": "...",
      "ip": "...",
      "targetId": "...",
      "targetType": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (모르는 action이거나 기간이 거꾸로):
```json
{
  "content": [
    {
      "action": "...",
      "adminEmail": "...",
      "adminId": "...",
      "createdAt": "...",
      "detail": "...",
      "id": "...",
      "ip": "...",
      "targetId": "...",
      "targetType": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 403 (OWNER가 아니다):
```json
{
  "content": [
    {
      "action": "...",
      "adminEmail": "...",
      "adminId": "...",
      "createdAt": "...",
      "detail": "...",
      "id": "...",
      "ip": "...",
      "targetId": "...",
      "targetType": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/auth/session
현재 세션
인증: 불필요 (공개)

지금 누구로 로그인해 있는지. 세션 쿠키가 httpOnly라 콘솔은 새로고침 뒤에 자기가 누구인지도,
어떤 등급인지도 알 방법이 없다 — 물어보는 것이 유일한 길이다.
등급은 토큰이 아니라 다시 읽은 계정에서 온다. 강등·정지가 즉시 반영된다.

응답 200 (조회 성공):
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 401 (세션 쿠키가 없거나 만료됨):
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 403 (정지된 계정):
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```

## POST /admin/v1/auth/sign-in
관리자 로그인
인증: 불필요 (공개)

성공하면 aud=admin 세션을 httpOnly 쿠키(omnime_admin_session)로 심는다.
토큰은 응답 본문에 실리지 않는다 — 콘솔 자바스크립트가 토큰을 들고 있지 않게 하려는 것이다.
리프레시 토큰은 없다. 만료되면 다시 로그인한다.

요청 본문:
```json
{
  "email": "string(email)",
  "password": "string"
}
```

응답 200 (로그인 성공. Set-Cookie로 세션이 심긴다):
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 401 (이메일·비밀번호가 맞지 않거나 정지된 계정 — 이유를 구분해 알리지 않는다):
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```

## POST /admin/v1/auth/sign-out
관리자 로그아웃
인증: 불필요 (공개)

세션 쿠키를 걷는다. 쿠키가 httpOnly라 콘솔이 스스로 지울 수 없다.

응답 204: 쿠키를 걷었다

## GET /admin/v1/banned-words
금칙어 목록
인증: 필요 (Bearer)

살아 있는(빼지 않은) 금칙어를 최근에 넣은 차례로. q는 낱말의 부분 일치(서버가 같은 정리를 거쳐 찾는다),
category는 PROFANITY·SEXUAL·HATE·SPAM·OTHER 중 하나. page는 0부터, size는 기본 20·최대 50.
word는 정리한 모양(글자·숫자만, 소문자)이다 — 모임 이름·설명, 닉네임, 모임 일정·일정 조율·공유 일정
제목을 같은 정리를 거쳐 부분 일치로 막는다. 기본 낱말(createdBy가 비어 있음)은 마이그레이션이 심었다.
VIEWER 이상.

파라미터:
- `q` (query, 선택): string
- `category` (query, 선택): string
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (모르는 category거나 page·size가 틀림):
```json
{
  "content": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## POST /admin/v1/banned-words
금칙어 넣기(하나 또는 여럿)
인증: 필요 (Bearer)

words 1~200개, 낱말은 50자까지. 서버가 정리한 모양으로 넣고, 이미 살아 있는 낱말(같은 요청 안의 중복
포함)은 그대로 두고 skipped에 싣는다. 뺐던 낱말은 같은 줄을 되살린다. 하나라도 틀리면 아무것도 넣지
않는다. 이 서버는 곧바로, 다른 서버는 5분 안에 새 낱말로 막는다. OPERATOR 이상, 감사 로그(ADD_BANNED_WORDS).

요청 본문:
```json
{
  "words": [
    {
      "category": "...",
      "word": "..."
    }
  ]
}
```

응답 201 (넣음 — added(넣거나 되살린 줄)와 skipped(그대로 둔 낱말)):
```json
{
  "added": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "skipped": [
    "string"
  ]
}
```
응답 400 (비었거나, 200개를 넘거나, 50자를 넘거나, 글자가 없거나, 모르는 category):
```json
{
  "added": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "skipped": [
    "string"
  ]
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 넣을 수 없다)):
```json
{
  "added": [
    {
      "category": "...",
      "createdAt": "...",
      "createdBy": "...",
      "id": "...",
      "word": "..."
    }
  ],
  "skipped": [
    "string"
  ]
}
```

## DELETE /admin/v1/banned-words/{id}
금칙어 빼기
인증: 필요 (Bearer)

줄은 남기고 뺀 때만 적는다 — 다시 넣으면 같은 줄이 살아난다. OPERATOR 이상, 감사 로그(REMOVE_BANNED_WORD).

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 뺌
응답 403: 정지된 계정이거나 등급이 모자람
응답 404: 그런 낱말이 없거나 이미 뺐다

## GET /admin/v1/behavior/features
사용 행동 › 기능 선택
인증: 필요 (Bearer)

기능 사용(/features)의 항목 전부와 AI 열기·요청 보내기·직접 등록·제안 받아들이기/거절·음성·일정 종류 만들기·설정 등을
한 줄로 늘어놓고 users가 많은 순으로 준다. key는 앱 이벤트 이름(source=event, count는 이벤트 수)이거나 서버 기록
항목(source=server)이다. userShare = users / activeUsers(앱 이벤트를 보낸 사람, 0명이면 0). 서버 기록 항목에는
앱 버전·기기가 걸리지 않는다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "activeUsers": "integer(int64)",
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "items": [
    {
      "count": "...",
      "group": "...",
      "key": "...",
      "source": "...",
      "userShare": "...",
      "users": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "activeUsers": "integer(int64)",
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "items": [
    {
      "count": "...",
      "group": "...",
      "key": "...",
      "source": "...",
      "userShare": "...",
      "users": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "activeUsers": "integer(int64)",
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "items": [
    {
      "count": "...",
      "group": "...",
      "key": "...",
      "source": "...",
      "userShare": "...",
      "users": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/behavior/features/{key}
사용 행동 › 기능 선택 › 항목 하나
인증: 필요 (Bearer)

합계(users·count), daily(기간의 모든 날, 빈 날은 0), breakdowns(서버가 정한 속성만, 예: conversation_opened.entry·
omni_message_sent.input·screen_viewed.screen). 서버 기록 항목은 breakdowns가 비어 있다.

파라미터:
- `key` (path, 필수): string
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "breakdowns": [
    {
      "prop": "...",
      "values": "..."
    }
  ],
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "key": "string",
  "users": "integer(int64)"
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "breakdowns": [
    {
      "prop": "...",
      "values": "..."
    }
  ],
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "key": "string",
  "users": "integer(int64)"
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "breakdowns": [
    {
      "prop": "...",
      "values": "..."
    }
  ],
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "key": "string",
  "users": "integer(int64)"
}
```
응답 404 (기능 선택 목록에 없는 key):
```json
{
  "breakdowns": [
    {
      "prop": "...",
      "values": "..."
    }
  ],
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "key": "string",
  "users": "integer(int64)"
}
```

## GET /admin/v1/behavior/funnels/ai-send
사용 행동 › 이탈 지점 › AI 열고 보내기
인증: 필요 (Bearer)

steps는 opened(conversation_opened) → sent(같은 세션에서 연 뒤의 omni_message_sent). abandonedEntries는 conversation_closed.sent=false를
들어온 곳(entry)별로 센 것이다(많은 순).

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "abandonedEntries": [
    {
      "count": "...",
      "entry": "...",
      "users": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "abandonedEntries": [
    {
      "count": "...",
      "entry": "...",
      "users": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "abandonedEntries": [
    {
      "count": "...",
      "entry": "...",
      "users": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/behavior/funnels/onboarding
사용 행동 › 이탈 지점 › 온보딩
인증: 필요 (Bearer)

steps는 started(onboarding_started) → calendar → assistant → types(onboarding_scene_viewed.scene) →
completed(onboarding_completed). 단계마다 앞 단계를 모두 거친 사람만 센다(순서는 묻지 않는다 — 시작과 첫 장면이
같은 순간에 실린다). FunnelStep은 기존 모양(name, users, events, parts, rate)이다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/behavior/funnels/team
분석 › 모임
인증: 필요 (Bearer)

모임 CTA(2026-10-08 기획 4·5절)의 네 질문. create: 함께 탭 열람 → team_create_started → team_created →
team_invite_shared(앞 단계를 모두 거친 사람만) → server_first_member_joined(서버 표: 기간 안에 만든 모임에 기간 안에 첫
멤버가 들어온 모임장 수). join: team_invite_resolved(result=ok) → team_join_tapped → team_joined 또는
team_join_requested → server_approved(서버 표: 기간 안에 가입 신청이 받아들여진 사람 수). inviteResults는 초대를 연
결과별, schedulesCreated·scheduleResponses(action별)는 모임 일정, timePolls(created → answered → decided, 단계마다
따로 셈)·timePollManaged(action별)는 일정 조율. rate는 앞 단계 사람 수에 대한 비율. 기간·필터는 다른 행동 화면과 같다.
VIEWER 이상.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "create": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "inviteResults": [
    {
      "events": "...",
      "users": "...",
      "value": "..."
    }
  ],
  "join": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "scheduleResponses": [
    {
      "events": "...",
      "users": "...",
      "value": "..."
    }
  ],
  "schedulesCreated": {
    "events": "integer(int64)",
    "name": "string",
    "parts": [
      "..."
    ],
    "rate": "number(double)",
    "users": "integer(int64)"
  },
  "timePollManaged": [
    {
      "events": "...",
      "users": "...",
      "value": "..."
    }
  ],
  "timePolls": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/behavior/screen-time
사용 행동 › 화면 머문 시간
인증: 필요 (Bearer)

한 번 사용은 app_backgrounded 하나(foreground_seconds). summary는 activeUsers(앱 이벤트를 보낸 사람)·
avgDailyForegroundSeconds(앞에 있던 초 합 ÷ 사람·하루)·medianSessionSeconds·avgSessionsPerUserDay·
avgTabMovesPerSession(app_start를 뺀 tab_viewed ÷ 한 번 사용)이다. tabs는 upcoming·calendar·settings·ai 순서로
늘 넷이다. 탭은 tab_viewed의 prev_tab·prev_seconds, ai는 같은 세션의 conversation_opened → 다음 conversation_closed(30분 넘으면
버림)로 잰다. share는 네 자리 totalSeconds 합에 대한 몫이고, AI 화면은 탭을 덮으므로 AI 시간이 아래 탭에도 들어
있다. sessionLengthHistogram은 0·10·30·60·180·300·600초 칸 전부, daily는 기간의 모든 날 × 네 자리,
transitions의 share는 from에서 나간 이동 가운데 몫이다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "daily": [
    {
      "day": "...",
      "seconds": "...",
      "tab": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "measuredSince": "string(date-time)",
  "sessionLengthHistogram": [
    {
      "lowerBoundSeconds": "...",
      "sessions": "..."
    }
  ],
  "summary": {
    "activeUsers": "integer(int64)",
    "avgDailyForegroundSeconds": "number(double)",
    "avgSessionsPerUserDay": "number(double)",
    "avgTabMovesPerSession": "number(double)",
    "medianSessionSeconds": "number(double)"
  },
  "tabs": [
    {
      "medianSeconds": "...",
      "share": "...",
      "tab": "...",
      "totalSeconds": "...",
      "users": "...",
      "visits": "..."
    }
  ],
  "transitions": [
    {
      "from": "...",
      "moves": "...",
      "share": "...",
      "to": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "daily": [
    {
      "day": "...",
      "seconds": "...",
      "tab": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "measuredSince": "string(date-time)",
  "sessionLengthHistogram": [
    {
      "lowerBoundSeconds": "...",
      "sessions": "..."
    }
  ],
  "summary": {
    "activeUsers": "integer(int64)",
    "avgDailyForegroundSeconds": "number(double)",
    "avgSessionsPerUserDay": "number(double)",
    "avgTabMovesPerSession": "number(double)",
    "medianSessionSeconds": "number(double)"
  },
  "tabs": [
    {
      "medianSeconds": "...",
      "share": "...",
      "tab": "...",
      "totalSeconds": "...",
      "users": "...",
      "visits": "..."
    }
  ],
  "transitions": [
    {
      "from": "...",
      "moves": "...",
      "share": "...",
      "to": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "daily": [
    {
      "day": "...",
      "seconds": "...",
      "tab": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "measuredSince": "string(date-time)",
  "sessionLengthHistogram": [
    {
      "lowerBoundSeconds": "...",
      "sessions": "..."
    }
  ],
  "summary": {
    "activeUsers": "integer(int64)",
    "avgDailyForegroundSeconds": "number(double)",
    "avgSessionsPerUserDay": "number(double)",
    "avgTabMovesPerSession": "number(double)",
    "medianSessionSeconds": "number(double)"
  },
  "tabs": [
    {
      "medianSeconds": "...",
      "share": "...",
      "tab": "...",
      "totalSeconds": "...",
      "users": "...",
      "visits": "..."
    }
  ],
  "transitions": [
    {
      "from": "...",
      "moves": "...",
      "share": "...",
      "to": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/behavior/settings
사용 행동 › 설정 선택
인증: 필요 (Bearer)

settingsVisitors는 설정 탭을 봤거나 설정 항목에 들어간 사람, changers는 changed에 든 사람이다. opened는
screen_viewed의 settings_ 화면별, changed는 appearance_changed.changed를 쉼표로 나눈 키와 timezone·calendar_sync(연결
성공·끊기)다. current.themes는 사람마다 기간 안 마지막 app_foregrounded.theme, automationModes와 notifications는
기간과 무관한 지금 값이다(자동화는 화면만 열어도 기본값이 저장된다). inquiries는 기간 안에 들어온 문의의 종류별 수다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "activeUsers": "integer(int64)",
  "changed": [
    {
      "count": "...",
      "key": "...",
      "users": "..."
    }
  ],
  "changers": "integer(int64)",
  "current": {
    "automationModes": [
      "..."
    ],
    "notifications": [
      "..."
    ],
    "themes": [
      "..."
    ]
  },
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "inquiries": [
    {
      "category": "...",
      "count": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "opened": [
    {
      "count": "...",
      "item": "...",
      "users": "..."
    }
  ],
  "settingsVisitors": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "activeUsers": "integer(int64)",
  "changed": [
    {
      "count": "...",
      "key": "...",
      "users": "..."
    }
  ],
  "changers": "integer(int64)",
  "current": {
    "automationModes": [
      "..."
    ],
    "notifications": [
      "..."
    ],
    "themes": [
      "..."
    ]
  },
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "inquiries": [
    {
      "category": "...",
      "count": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "opened": [
    {
      "count": "...",
      "item": "...",
      "users": "..."
    }
  ],
  "settingsVisitors": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "activeUsers": "integer(int64)",
  "changed": [
    {
      "count": "...",
      "key": "...",
      "users": "..."
    }
  ],
  "changers": "integer(int64)",
  "current": {
    "automationModes": [
      "..."
    ],
    "notifications": [
      "..."
    ],
    "themes": [
      "..."
    ]
  },
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "inquiries": [
    {
      "category": "...",
      "count": "..."
    }
  ],
  "measuredSince": "string(date-time)",
  "opened": [
    {
      "count": "...",
      "item": "...",
      "users": "..."
    }
  ],
  "settingsVisitors": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/events/catalog
이벤트 카탈로그
인증: 필요 (Bearer)

서버의 analytics/catalog.yml 그대로 — groups(key·name)와 events(name·koreanName·meaning·group·since·
properties[name·type·koreanName]), 카탈로그 차례로. 모르는 값은 빈 글이다(group이 비면 묶음 없음). type은
string·int·bool. 콘솔의 이벤트·속성 이름표가 여기서 온다.

응답 200 (조회 성공):
```json
{
  "events": [
    {
      "group": "...",
      "koreanName": "...",
      "meaning": "...",
      "name": "...",
      "properties": "...",
      "since": "..."
    }
  ],
  "groups": [
    {
      "key": "...",
      "name": "..."
    }
  ]
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "events": [
    {
      "group": "...",
      "koreanName": "...",
      "meaning": "...",
      "name": "...",
      "properties": "...",
      "since": "..."
    }
  ],
  "groups": [
    {
      "key": "...",
      "name": "..."
    }
  ]
}
```

## GET /admin/v1/events/explore
이벤트 탐색 › 이벤트 하나
인증: 필요 (Bearer)

카탈로그의 이벤트 name 하나의 users(보낸 사람)·count(건수)·daily(기간의 모든 날, 빈 날은 0). breakdown에
속성 이름을 주면 그 속성 값별 users·events(건수 많은 순, 그 속성이 없는 이벤트는 빠짐)를 함께 준다 — 카탈로그에
적힌 string·bool 속성만 된다. 주지 않으면 breakdown은 null이다.

파라미터:
- `name` (query, 필수): string
- `breakdown` (query, 선택): string
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "breakdown": {
    "prop": "string",
    "values": [
      "..."
    ]
  },
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "name": "string",
  "users": "integer(int64)"
}
```
응답 400 (기간·필터가 규칙을 벗어났거나 나눌 수 없는 속성(카탈로그에 없음·int)):
```json
{
  "breakdown": {
    "prop": "string",
    "values": [
      "..."
    ]
  },
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "name": "string",
  "users": "integer(int64)"
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "breakdown": {
    "prop": "string",
    "values": [
      "..."
    ]
  },
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "name": "string",
  "users": "integer(int64)"
}
```
응답 404 (카탈로그에 없는 이벤트):
```json
{
  "breakdown": {
    "prop": "string",
    "values": [
      "..."
    ]
  },
  "count": "integer(int64)",
  "daily": [
    {
      "count": "...",
      "day": "...",
      "users": "..."
    }
  ],
  "name": "string",
  "users": "integer(int64)"
}
```

## GET /admin/v1/events/unclassified
이벤트 탐색 › 분류 안 된 이벤트
인증: 필요 (Bearer)

기간 안에 들어왔지만 카탈로그에 없는 이벤트의 name·count, 건수 많은 순 최대 200개. 수집은 이것들도 받는다 —
카탈로그에 한 줄을 더하면 이벤트 탐색으로 옮겨 간다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "events": [
    {
      "count": "...",
      "name": "..."
    }
  ]
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "events": [
    {
      "count": "...",
      "name": "..."
    }
  ]
}
```
응답 403 (VIEWER 등급이 아니거나 정지된 계정):
```json
{
  "events": [
    {
      "count": "...",
      "name": "..."
    }
  ]
}
```

## GET /admin/v1/features
기능 › 기능 사용
인증: 필요 (Bearer)

묶음 memo·share·calendar_sync·course·challenge·recurring_drag·search·widget·tabs 순서로, 항목마다
[label, source, count, users]를 준다. course 묶음에는 앱 이벤트 course_stops_added·course_stop_edited·
course_stop_deleted·course_map_opened·course_view_changed가 함께 있다. source=event면 label이 앱 이벤트 이름이고 count는 이벤트 수, source=server면
서버 기록 항목(memo_requests·share_links_created·share_joins·calendar_accounts_connected·calendar_events_linked·
course_stops_saved·course_edits_registered·challenge_checks)이다. groups와 items의 순서가 화면 순서다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "groups": [
    {
      "group": "...",
      "items": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "groups": [
    {
      "group": "...",
      "items": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/growth/activation
성장 › 활성화
인증: 필요 (Bearer)

기간 안에 가입한 사람(signedUp)의 코호트. onboardingCompleted는 그중 onboarding_completed를 보낸 사람(시각
무관), firstRequest7d는 가입 뒤 7일 안에 사용자가 보낸 요청이 있는 사람, firstRegistration7d는 가입 뒤 7일 안에
일정을 캘린더에 등록한 사람(손으로 만든 일정 또는 캘린더에 들어간 AI 제안)이다. matured는 가입 뒤 7일이 이미
지난 사람이고 maturedFirstRequest7d·maturedFirstRegistration7d는 그중 첫 요청을 한 사람, 첫 요청과 첫 등록을 모두 한
사람이다. 비율(분모가 0이면 null): onboardingCompletedRate = onboardingCompleted / signedUp,
firstRequest7dRate = maturedFirstRequest7d / matured, firstRegistration7dRate = maturedFirstRegistration7d /
maturedFirstRequest7d. 7일 단계는 7일이 지난 사람만 분모로 삼는다 — 아직 기회가 남은 사람을 넣으면 최근 코호트가
늘 낮아 보인다. 앱 버전·기기 필터는 온보딩 이벤트에만 걸린다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "firstRegistration7d": "integer(int64)",
  "firstRegistration7dRate": "number(double)",
  "firstRequest7d": "integer(int64)",
  "firstRequest7dRate": "number(double)",
  "followUpDays": "integer(int64)",
  "matured": "integer(int64)",
  "maturedFirstRegistration7d": "integer(int64)",
  "maturedFirstRequest7d": "integer(int64)",
  "onboardingCompleted": "integer(int64)",
  "onboardingCompletedRate": "number(double)",
  "signedUp": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "firstRegistration7d": "integer(int64)",
  "firstRegistration7dRate": "number(double)",
  "firstRequest7d": "integer(int64)",
  "firstRequest7dRate": "number(double)",
  "followUpDays": "integer(int64)",
  "matured": "integer(int64)",
  "maturedFirstRegistration7d": "integer(int64)",
  "maturedFirstRequest7d": "integer(int64)",
  "onboardingCompleted": "integer(int64)",
  "onboardingCompletedRate": "number(double)",
  "signedUp": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/home
홈 › 한눈에
인증: 필요 (Bearer)

"오늘 괜찮은가"에 답하는 한 묶음. signups·activeUsers·requesters·requests·registrations는 직전 같은 길이
구간(previous)과 함께 준다. requesters/requests는 사용자가 보낸 요청(메신저 자동·다시 보내기 제외)의 사람 수와
요청 수, registrations는 기간 안에 만들어진 AI 제안 가운데 캘린더에 들어간 수(눌러서·자동·고쳐서, 메신저 자동
포함)이고 registrationRate는 그 비율이다. aiCost는 monthFrom(주지 않으면 to가 든 UTC 달의 1일)부터 to까지의 AI
비용과 Plus 가정 매출·13% 선·비율이다. stuckRunning(10분 넘게 끝나지 않은 잡)·overduePending(5분 넘게 시작하지
못한 잡)·openInquiries는 지금 값이다. byHour는 UTC 정시별 [요청, 캘린더 등록], aiFunnel은 AI로 등록의 앞 네
단계를 window=session으로 센 것이다. 단계마다 rate(앞 단계 사람 수 대비, 첫 단계·앞 단계 0명이면 null)가 붙는다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `monthFrom` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "activeUsers": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "aiCost": {
    "assumedRevenueKrw": "integer(int64)",
    "costKrw": "integer(int64)",
    "costLineKrw": "integer(int64)",
    "monthFrom": "string(date-time)",
    "revenueShare": "number(double)",
    "revenueShareLimit": "number(double)"
  },
  "aiFunnel": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "byHour": [
    {
      "hour": "...",
      "registrations": "...",
      "requests": "..."
    }
  ],
  "generatedAt": "string(date-time)",
  "openInquiries": "integer(int64)",
  "overduePending": "integer(int64)",
  "registrationRate": "number(double)",
  "registrations": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "requesters": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "requests": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "signups": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "stuckRunning": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "activeUsers": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "aiCost": {
    "assumedRevenueKrw": "integer(int64)",
    "costKrw": "integer(int64)",
    "costLineKrw": "integer(int64)",
    "monthFrom": "string(date-time)",
    "revenueShare": "number(double)",
    "revenueShareLimit": "number(double)"
  },
  "aiFunnel": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "byHour": [
    {
      "hour": "...",
      "registrations": "...",
      "requests": "..."
    }
  ],
  "generatedAt": "string(date-time)",
  "openInquiries": "integer(int64)",
  "overduePending": "integer(int64)",
  "registrationRate": "number(double)",
  "registrations": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "requesters": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "requests": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "signups": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "stuckRunning": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/inbox
처리함 목록
인증: 필요 (Bearer)

문의·신고의 운영 건(support_cases)을 한곳에. view=OPEN(기본 — TRIAGING·AWAITING·DECIDING·INVESTIGATING)은 오래 기다린
차례(createdAt 오름), view=CLOSED(AUTO_REPLIED·CONFIRMED·DISMISSED)는 최근 차례(createdAt 내림)다. state를 주면 그 상태만
보고 차례는 그 상태가 든 칸을 따른다(view는 무시). kind로 INQUIRY·REPORT 하나만. 커서로 넘긴다(nextCursor를 cursor로) —
한 장은 기본 30, 최대 50.
줄마다 caseId·kind·state·topic·ownerId, 문의면 inquiryId·inquiryCategory·answeredVia(답한 길 CONSOLE·OPS·AUTO, 답한
문의만), 신고면 targetType·targetId·pendingReports(그 대상의 처리 대기 신고 수), decision(누른 마무리 버튼), opsPost(운영
채널 게시 — NOT_ATTEMPTED·POSTING·POSTED·FAILED, FAILED는 올리려 했는데 메시지가 남지 않아 운영 채널에서 안 보이는 건),
autoReplyNeedsReview("자동 답 검토 필요" — 자동으로 답한 뒤 24시간 안에 같은 회원이 또 문의함. 문의는 답 한 번으로 닫혀
고쳐 보낼 길은 없고 표시만), createdAt·updatedAt·closedAt·waitedSeconds(열린 건은 지금까지, 닫힌 건은 닫힐 때까지).
신고의 답한 길은 저장하지 않아 answeredVia가 null이다. 글(문의 제목·본문·판단 까닭·초안)은 싣지 않는다 — 내용은 문의·신고
상세와 그 운영 건에서 본다. 이 조회는 감사 로그를 남기지 않는다. VIEWER 이상.

파라미터:
- `view` (query, 선택): OPEN | CLOSED
- `state` (query, 선택): TRIAGING | AUTO_REPLIED | AWAITING | DECIDING | INVESTIGATING | CONFIRMED | DISMISSED
- `kind` (query, 선택): INQUIRY | REPORT
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "answeredVia": "...",
      "autoReplyNeedsReview": "...",
      "caseId": "...",
      "closedAt": "...",
      "createdAt": "...",
      "decision": "...",
      "inquiryCategory": "...",
      "inquiryId": "...",
      "kind": "...",
      "opsPost": "...",
      "ownerId": "...",
      "pendingReports": "...",
      "reportId": "...",
      "state": "...",
      "targetId": "...",
      "targetType": "...",
      "topic": "...",
      "updatedAt": "...",
      "waitedSeconds": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (모르는 view·state·kind, 또는 size가 1보다 작음):
```json
{
  "content": [
    {
      "answeredVia": "...",
      "autoReplyNeedsReview": "...",
      "caseId": "...",
      "closedAt": "...",
      "createdAt": "...",
      "decision": "...",
      "inquiryCategory": "...",
      "inquiryId": "...",
      "kind": "...",
      "opsPost": "...",
      "ownerId": "...",
      "pendingReports": "...",
      "reportId": "...",
      "state": "...",
      "targetId": "...",
      "targetType": "...",
      "topic": "...",
      "updatedAt": "...",
      "waitedSeconds": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/inquiries
문의 목록
인증: 필요 (Bearer)

**본문이 실리지 않는다.** 목록은 "무엇이 밀려 있나"까지만 답한다 — 목록을 여는 것만으로
전 문의의 내용이 브라우저에 내려오면 열람 기록이 아무것도 증명하지 못한다.
연락처도 없다. 목록에서 답할 일이 없으므로 필요하지 않다.
status로 미답변(RECEIVED)만 좁혀 볼 수 있고, 값을 주지 않으면 전부다.
한 페이지는 최대 50건이며 그보다 큰 size는 잘린다. 기본은 30건이다.
이 조회는 감사 로그를 남기지 않는다 — 페이지를 넘길 때마다 쌓이면 열람 기록이 묻힌다.

파라미터:
- `status` (query, 선택): RECEIVED | ANSWERED
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "category": "...",
      "createdAt": "...",
      "id": "...",
      "status": "...",
      "title": "...",
      "userNickname": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "category": "...",
      "createdAt": "...",
      "id": "...",
      "status": "...",
      "title": "...",
      "userNickname": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/inquiries/{id}
문의 상세
인증: 필요 (Bearer)

**이 조회는 감사 로그(VIEW_INQUIRY)를 남긴다.** 사용자가 직접 쓴 글을 연 순간이기 때문이다.
contactEmail은 서버가 가려서 내려보낸다(ja****@gmail.com). 원문을 주는 경로는 없다.
answeredByEmail은 관리자 이메일이라 가리지 않는다 — 누가 답했는지를 답해야 한다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```
응답 404 (그런 문의가 없다):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```

## POST /admin/v1/inquiries/{id}/answer
문의 답변
인증: 필요 (Bearer)

**한 번만 답할 수 있다.** 이미 답한 문의는 409다 — 답변은 사용자에게 이미 나간 글이라,
고치면 사용자가 받은 것과 기록에 남은 것이 갈린다.
OPERATOR 이상만 답할 수 있다. 감사 로그(ANSWER_INQUIRY)를 남긴다.
응답은 답변까지 반영된 문의 상세다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "answer": "JOIN | DECLINE"
}
```

응답 200 (답변 완료):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 답할 수 없다)):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```
응답 404 (그런 문의가 없다):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```
응답 409 (이미 답한 문의):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredByEmail": "string",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED",
  "title": "string",
  "user": {
    "id": "string(uuid)",
    "nickname": "string"
  }
}
```

## GET /admin/v1/inquiries/{id}/support-case
문의의 운영 건
인증: 필요 (Bearer)

이 문의에 열린 문의·신고 운영 건(문의 하나에 건 하나). 건이 없으면(운영 스위치가 꺼졌던 때의 문의, 없는 문의) 404
SUPPORT_CASE_NOT_FOUND — 콘솔은 칸을 그리지 않는다. VIEWER 이상(문의 상세와 같다).
칸은 표에 있는 것뿐이다(분류의 확신도는 저장하지 않아 없다) — kind(INQUIRY·REPORT), state(TRIAGING·AUTO_REPLIED·
AWAITING·DECIDING·INVESTIGATING·CONFIRMED·DISMISSED), topic, opsReason(Omni의 판단 까닭), proposal(kind SEND_REPLY·RESOLVE,
action SUSPEND_USER·HIDE_TEAM·NONE, suspendDays), replyOnConfirm·replyOnDismiss(버튼마다 나갈 글), progressNotes(보낸
중간 안내와 보낸 관리자), decision(누른 버튼 CONFIRM·DISMISS·REPLY, 누른 관리자, 때 — 닫히지 않았거나 자동 답이면 null),
investigations(조사마다 outcome CONFIRMED·INCONCLUSIVE, guidance 코드, findings와 받치는 근거 번호, gaps, 서버가 번호를
매긴 evidence, 남긴 때). 운영 채널의 토큰·메시지 자리는 싣지 않는다. 감사 로그는 남기지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```
응답 403 (정지된 계정):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (운영 건이 없다(SUPPORT_CASE_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /admin/v1/interpretation/quality
해석 품질
인증: 필요 (Bearer)

입력 출처별 결과 분포, confidence 히스토그램(0.1 간격 열 칸), 검토 사유,
처리 시간 p50/p95, 재시도율, 잘림 비율, 모델·프롬프트 버전별 성적.
NO_SCHEDULE은 FAILED와 나눠 센다 — 잡담에 일정이 없는 것은 실패가 아니다.
byKind는 기간 안에 만들어진 제안의 조치(CREATE·UPDATE·CANCEL·ADD_STEPS·EDIT_STEPS·EDIT_COURSE)별
[total, registered, rejected, pending, registeredRate, rejectedRate]다 — 고쳐져 바뀐 제안과 다시 보내기가 거둔
제안은 뺀다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200 (조회 성공):
```json
{
  "byKind": [
    {
      "kind": "...",
      "pending": "...",
      "registered": "...",
      "registeredRate": "...",
      "rejected": "...",
      "rejectedRate": "...",
      "total": "..."
    }
  ],
  "byModel": [
    {
      "averageConfidence": "...",
      "model": "...",
      "promptVersion": "...",
      "total": "..."
    }
  ],
  "bySource": [
    {
      "done": "...",
      "failed": "...",
      "inputSource": "...",
      "noSchedule": "...",
      "running": "..."
    }
  ],
  "confidenceHistogram": [
    {
      "label": "...",
      "teams": "..."
    }
  ],
  "latency": {
    "p50Seconds": "number(double)",
    "p95Seconds": "number(double)"
  },
  "retryRate": "number(double)",
  "reviewReasons": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "truncatedRate": "number(double)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "byKind": [
    {
      "kind": "...",
      "pending": "...",
      "registered": "...",
      "registeredRate": "...",
      "rejected": "...",
      "rejectedRate": "...",
      "total": "..."
    }
  ],
  "byModel": [
    {
      "averageConfidence": "...",
      "model": "...",
      "promptVersion": "...",
      "total": "..."
    }
  ],
  "bySource": [
    {
      "done": "...",
      "failed": "...",
      "inputSource": "...",
      "noSchedule": "...",
      "running": "..."
    }
  ],
  "confidenceHistogram": [
    {
      "label": "...",
      "teams": "..."
    }
  ],
  "latency": {
    "p50Seconds": "number(double)",
    "p95Seconds": "number(double)"
  },
  "retryRate": "number(double)",
  "reviewReasons": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "truncatedRate": "number(double)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/marketing-pushes
광고성 푸시 보낸 기록
인증: 필요 (Bearer)

새것부터 커서로 넘긴다. 한 페이지 최대 50건, 기본 20건. totalElements를 늘 채운다.
title·body는 입력한 그대로, finalTitle·finalBody는 실제로 나간 문구다.
status는 SENDING(아직 보내는 중) · DONE · FAILED(모두 시도했는데 한 사람에게도 닿지 않음).
delivered는 APNs가 받은 사람 수(사용자가 봤는지는 아님), failed는 어느 기기도 받지 않은 사람,
skipped는 접수 뒤 동의를 끄거나 자기 시간대가 야간이 되어 보내지 않은 사람이다.
opened는 받은 사람이 푸시를 눌러 앱을 연 수다(한 사람 한 번, 앱이 POST /v1/marketing-pushes/{id}/opens로
알린 것 가운데 실제로 닿은 사람만). filter는 보낼 때 건 대상 좁히기 조건(좁히지 않았으면 네 칸 모두 null).
requestedByEmail은 가린 값이다. VIEWER 이상. 기록은 지우지 않는다.

파라미터:
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "body": "...",
      "createdAt": "...",
      "delivered": "...",
      "failed": "...",
      "filter": "...",
      "finalBody": "...",
      "finalTitle": "...",
      "id": "...",
      "opened": "...",
      "requestedByEmail": "...",
      "skipped": "...",
      "status": "...",
      "targeted": "...",
      "test": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (size가 1보다 작음):
```json
{
  "content": [
    {
      "body": "...",
      "createdAt": "...",
      "delivered": "...",
      "failed": "...",
      "filter": "...",
      "finalBody": "...",
      "finalTitle": "...",
      "id": "...",
      "opened": "...",
      "requestedByEmail": "...",
      "skipped": "...",
      "status": "...",
      "targeted": "...",
      "test": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "body": "...",
      "createdAt": "...",
      "delivered": "...",
      "failed": "...",
      "filter": "...",
      "finalBody": "...",
      "finalTitle": "...",
      "id": "...",
      "opened": "...",
      "requestedByEmail": "...",
      "skipped": "...",
      "status": "...",
      "targeted": "...",
      "test": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## POST /admin/v1/marketing-pushes
광고성 푸시 보내기
인증: 필요 (Bearer)

**접수만 하고 202로 돌아온다.** 실제 발송은 서버가 뒤에서 나눠 한다(보낸 기록의 status로 본다).
제목 앞에 "(광고) ", 본문 끝에 "\n수신거부: 설정 › 알림"을 서버가 붙인다 — 지울 수 없다.
test=true면 동의한 시험 계정에게만, false면 시험 계정을 뺀 동의한 사람에게 보낸다.
confirmCount는 운영자가 확인한 받는 사람 수로, 지금 센 수(시험이면 testRecipients)와 같아야 한다.
appVersionMin·appVersionMax·activeWithinDays·inactiveForDays는 받는 사람 수 조회와 같은 대상 좁히기이고
시험 발송에도 걸린다 — 수를 볼 때 건 조건을 그대로 보낸다.
**같은 idempotencyKey로 다시 보내면 처음 접수한 캠페인을 돌려주고 다시 보내지 않는다** — 그때는 야간·
수 확인을 다시 하지 않는다. 누르면 앱이 열리기만 한다(payload type=marketing, campaignId).
OPERATOR 이상. 감사 로그(SEND_MARKETING_PUSH, detail에 test·targeted와 건 조건)를 남긴다.
400 code: TITLE_BLANK · TITLE_TOO_LONG · BODY_BLANK · BODY_TOO_LONG · IDEMPOTENCY_KEY_BLANK ·
IDEMPOTENCY_KEY_TOO_LONG · APP_VERSION_INVALID · APP_VERSION_RANGE_EMPTY · ACTIVITY_DAYS_INVALID ·
ACTIVITY_RANGE_EMPTY. 409 code: QUIET_HOURS(Asia/Seoul 21:00~08:00) · NO_RECIPIENTS ·
AUDIENCE_CHANGED(details[0].recipients에 지금 수).

요청 본문:
```json
{
  "activeWithinDays": "integer(int32)",
  "appVersionMax": "string",
  "appVersionMin": "string",
  "body": "string",
  "confirmCount": "integer(int64)",
  "idempotencyKey": "string",
  "inactiveForDays": "integer(int32)",
  "test": "boolean",
  "title": "string"
}
```

응답 202 (접수됨. id와 status(SENDING)):
```json
{
  "id": "string(uuid)",
  "status": "SENDING | DONE | FAILED"
}
```
응답 400 (제목·본문·열쇠가 비었거나 김, 또는 대상 조건이 틀림. code로 가른다):
```json
{
  "id": "string(uuid)",
  "status": "SENDING | DONE | FAILED"
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 보낼 수 없다)):
```json
{
  "id": "string(uuid)",
  "status": "SENDING | DONE | FAILED"
}
```
응답 409 (야간이거나 받을 사람이 없거나 받는 사람 수가 바뀜. code로 가른다):
```json
{
  "id": "string(uuid)",
  "status": "SENDING | DONE | FAILED"
}
```

## GET /admin/v1/marketing-pushes/audience
광고성 푸시 받는 사람 수
인증: 필요 (Bearer)

지금 보내면 받을 사람 수와 시험 계정 수. **사람 목록은 주지 않는다** — 대상은 서버가 정한다.
recipients는 수신 동의 + 마케팅 푸시 켬 + APNs 기기 있음 + 시험 계정 아님 + 자기 시간대가 야간
(21:00~08:00) 아님. testRecipients는 같은 조건의 시험 계정(users.is_test)이다 — 동의하지 않은 시험
계정은 세지 않는다. sendableNow는 Asia/Seoul 기준 야간이면 false다. 입력 상한(제목 40자·본문 120자,
코드 포인트 기준)도 함께 준다. VIEWER 이상.
**대상 좁히기**(모두 고를 수 있음, 두 수 모두 같은 조건으로 센다): appVersionMin·appVersionMax는 앱 버전
범위(둘 다 포함, 1·1.12·1.12.0 꼴, 숫자로 비교). 사람의 앱 버전은 그 사람이 마지막으로 보낸 앱 이벤트의
버전이라, 이벤트가 없는 사람(1.10.0 전 빌드만 쓰는 사람 등)은 버전 조건이 있으면 빠진다.
activeWithinDays=N은 마지막 사용일(서버가 인증된 요청을 받은 마지막 UTC 날짜)이 오늘(UTC) 포함 N일 안인
사람, inactiveForDays=N은 마지막 사용일에서 오늘까지 N일 이상 지난 사람(기록 없는 사람 포함)이다. 둘을
함께 주면 그 사이다. 400 code: APP_VERSION_INVALID · APP_VERSION_RANGE_EMPTY(최소 > 최대) ·
ACTIVITY_DAYS_INVALID(1~3650 밖) · ACTIVITY_RANGE_EMPTY(inactiveForDays ≥ activeWithinDays).

파라미터:
- `appVersionMin` (query, 선택): string
- `appVersionMax` (query, 선택): string
- `activeWithinDays` (query, 선택): integer(int32)
- `inactiveForDays` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "bodyMaxLength": "integer(int32)",
  "quietHours": {
    "end": "string",
    "start": "string",
    "zone": "string"
  },
  "recipients": "integer(int64)",
  "sendableNow": "boolean",
  "testRecipients": "integer(int64)",
  "titleMaxLength": "integer(int32)"
}
```
응답 400 (대상 좁히기 조건이 말이 안 됨. code로 가른다):
```json
{
  "bodyMaxLength": "integer(int32)",
  "quietHours": {
    "end": "string",
    "start": "string",
    "zone": "string"
  },
  "recipients": "integer(int64)",
  "sendableNow": "boolean",
  "testRecipients": "integer(int64)",
  "titleMaxLength": "integer(int32)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "bodyMaxLength": "integer(int32)",
  "quietHours": {
    "end": "string",
    "start": "string",
    "zone": "string"
  },
  "recipients": "integer(int64)",
  "sendableNow": "boolean",
  "testRecipients": "integer(int64)",
  "titleMaxLength": "integer(int32)"
}
```

## POST /admin/v1/notice-images
공지 사진 올릴 자리 받기
인증: 필요 (Bearer)

공개 버킷에 사진 한 장을 올릴 주소(10분)를 준다. 받은 `uploadUrl`에 PUT한다 — 헤더 `Content-Type`은
요청한 형식, 본문은 정확히 `sizeBytes` 바이트. 다 올리면 `/{id}/complete`를 부른다.
형식은 JPEG·PNG·WebP만 받는다(HEIC는 관리자 페이지가 바꿔서 보낸다). 10MB까지.
올린 사진은 공지 본문에 넣고 저장해야 공지에 묶인다. 하루가 지나도록 묶이지 않으면 지워진다.
OPERATOR 이상.

요청 본문:
```json
{
  "height": "integer(int32)",
  "mimeType": "string",
  "sizeBytes": "integer(int64)",
  "width": "integer(int32)"
}
```

응답 201 (올릴 자리를 줌):
```json
{
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "uploadUrl": "string(uri)"
}
```
응답 400 (형식(code NOTICE_IMAGE_UNSUPPORTED_TYPE)·크기(code NOTICE_IMAGE_TOO_LARGE)·가로세로가 잘못됨):
```json
{
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "uploadUrl": "string(uri)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "uploadUrl": "string(uri)"
}
```

## POST /admin/v1/notice-images/{id}/complete
공지 사진 다 올림
인증: 필요 (Bearer)

다 올렸다고 알린다. 응답의 `url`을 본문에 `![설명](url)`로 넣는다. 만료가 없는 공개 주소다.
두 번 불러도 같은 답이다. OPERATOR 이상.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (다 올림으로 표시):
```json
{
  "height": "integer(int32)",
  "id": "string(uuid)",
  "url": "string",
  "width": "integer(int32)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "height": "integer(int32)",
  "id": "string(uuid)",
  "url": "string",
  "width": "integer(int32)"
}
```
응답 404 (그런 사진이 없다(정리됐거나 자리를 받지 않음)):
```json
{
  "height": "integer(int32)",
  "id": "string(uuid)",
  "url": "string",
  "width": "integer(int32)"
}
```

## GET /admin/v1/notices
공지 목록
인증: 필요 (Bearer)

**발행 여부를 가리지 않는다.** 사용자용 목록과 갈리는 지점이 이것이다 — 예약해 둔 글도
나와야 고칠 수 있고, publishedAt이 앞으로면 아직 사용자에게 보이지 않는다는 뜻이다.
고정 우선, 그다음 발행일 최신순. 본문은 실리지 않는다.
한 페이지는 최대 100건이고 기본은 20건이다. VIEWER 이상이면 볼 수 있다.
감사 로그를 남기지 않는다 — 공지는 원래 모두에게 공개되는 글이라 지킬 것이 없다.

파라미터:
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "pinned": "...",
      "publishedAt": "...",
      "title": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (page 또는 size가 허용 범위를 벗어남):
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "pinned": "...",
      "publishedAt": "...",
      "title": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "pinned": "...",
      "publishedAt": "...",
      "title": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## POST /admin/v1/notices
공지 작성
인증: 필요 (Bearer)

**publishedAt이 곧 예약이다.** 앞으로 두면 그때까지 사용자에게 보이지 않는다 —
사용자용 조회가 이미 `publishedAt <= now`만 주므로 별도 상태나 워커를 두지 않는다.
본문은 마크다운이다. 본문 속 사진(`![설명](url)`)은 `/admin/v1/notice-images`로 올린 것만 되고 40장까지다 —
다른 사이트 사진은 NOTICE_IMAGE_FOREIGN, 다 올리지 않았거나 다른 공지에 쓰인 사진은 NOTICE_IMAGE_UNAVAILABLE,
40장을 넘으면 NOTICE_IMAGE_LIMIT_EXCEEDED. 저장하면 본문 속 사진이 이 공지에 묶인다.
OPERATOR 이상만 쓸 수 있다. 감사 로그(PUBLISH_NOTICE)를 남긴다.
응답은 방금 쓴 공지의 상세다.

요청 본문:
```json
{
  "content": "string",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

응답 201 (작성 완료):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 400 (제목·본문·발행 시각이 비었거나 제목이 200자를 넘음, 또는 본문의 사진이 잘못됨(code NOTICE_IMAGE_*)):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 쓸 수 없다)):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

## GET /admin/v1/notices/{id}
공지 상세
인증: 필요 (Bearer)

아직 발행되지 않은 공지도 열린다. 예약해 둔 글을 고치려면 먼저 열어야 한다.
VIEWER 이상이면 볼 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 404 (그런 공지가 없다):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

## PATCH /admin/v1/notices/{id}
공지 수정
인증: 필요 (Bearer)

**보내지 않은 칸은 그대로 둔다.** 전체를 보내게 하면 두 관리자가 같은 공지를 열어 두었을 때
나중 저장이 앞의 수정을 통째로 되돌린다.
바꿀 것을 하나도 주지 않으면 400이다 — 값을 채우면 통과하므로 요청이 잘못된 것이다.
본문을 보내면 사진 검사는 작성과 같고, 본문에서 빠진 사진은 묶음이 풀려 하루 뒤 지워진다.
OPERATOR 이상만 고칠 수 있다. 감사 로그(EDIT_NOTICE)를 남긴다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "content": "string",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

응답 200 (수정 완료):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 400 (바꿀 칸을 하나도 주지 않았거나 값이 허용 범위를 벗어남, 또는 본문의 사진이 잘못됨(code NOTICE_IMAGE_*)):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 고칠 수 없다)):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 404 (그런 공지가 없다):
```json
{
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

## DELETE /admin/v1/notices/{id}
공지 삭제
인증: 필요 (Bearer)

**되돌릴 수 없다.** 지워진 뒤에는 그 글이 있었다는 사실을 감사 로그(DELETE_NOTICE) 말고는
말할 자리가 없다. 없는 공지를 지워 달라고 하면 404다 — 조용히 성공으로 답하면 운영자는
지웠다고 믿는데 화면에는 그대로 남아 있는 상태가 생긴다.
OPERATOR 이상만 지울 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 삭제 완료
응답 403: 정지된 계정이거나 등급이 모자람(VIEWER는 지울 수 없다)
응답 404: 그런 공지가 없다

## GET /admin/v1/ops/operators
운영 채널 짝 목록
인증: 필요 (Bearer)

활성 OPERATOR·OWNER 관리자 전부(이메일 차례)와 운영 채널(Discord) 사용자 id. 짝이 없으면 channelUserRef·linkedAt이
null이다. 버튼 권한은 짝 + 그때의 등급·상태로 판단하므로 VIEWER·정지된 관리자는 실리지 않는다. OPERATOR 이상.

응답 200 (조회 성공):
```json
[
  {
    "adminId": "string(uuid)",
    "channelUserRef": "string",
    "email": "string",
    "linkedAt": "string(date-time)",
    "role": "VIEWER | OPERATOR | OWNER"
  }
]
```
응답 403 (VIEWER는 볼 수 없다):
```json
[
  {
    "adminId": "string(uuid)",
    "channelUserRef": "string",
    "email": "string",
    "linkedAt": "string(date-time)",
    "role": "VIEWER | OPERATOR | OWNER"
  }
]
```

## PUT /admin/v1/ops/operators/{adminId}
운영 채널 짝 맺기
인증: 필요 (Bearer)

관리자 adminId에게 운영 채널 사용자 id(channelUserRef, 17~20자리 숫자)를 짝짓는다. 관리자 하나에 짝 하나라 이미 있으면 바꾼다.
같은 id로 다시 맺으면 그대로다(linkedAt도). 그 id가 이미 다른 관리자의 짝이면 409 OPS_CHANNEL_USER_TAKEN — 먼저 그
관리자의 짝을 푼다. 응답은 맺은 뒤의 그 관리자 줄. OPERATOR 이상, 감사 로그 LINK_OPS_OPERATOR(detail에 id).

파라미터:
- `adminId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "channelUserRef": "string"
}
```

응답 200 (맺음 — 그 관리자의 줄):
```json
{
  "adminId": "string(uuid)",
  "channelUserRef": "string",
  "email": "string",
  "linkedAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 400 (id가 17~20자리 숫자가 아니다(OPS_CHANNEL_USER_INVALID), 활성 OPERATOR·OWNER가 아니다(OPS_ADMIN_NOT_ELIGIBLE)):
```json
{
  "adminId": "string(uuid)",
  "channelUserRef": "string",
  "email": "string",
  "linkedAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 403 (VIEWER는 맺을 수 없다):
```json
{
  "adminId": "string(uuid)",
  "channelUserRef": "string",
  "email": "string",
  "linkedAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 404 (그런 관리자가 없다(ADMIN_NOT_FOUND)):
```json
{
  "adminId": "string(uuid)",
  "channelUserRef": "string",
  "email": "string",
  "linkedAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 409 (이미 다른 관리자의 짝이다(OPS_CHANNEL_USER_TAKEN)):
```json
{
  "adminId": "string(uuid)",
  "channelUserRef": "string",
  "email": "string",
  "linkedAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```

## DELETE /admin/v1/ops/operators/{adminId}
운영 채널 짝 풀기
인증: 필요 (Bearer)

관리자 adminId의 짝을 푼다. 그 뒤 그 운영 채널 사용자의 버튼은 아무것도 하지 않는다. 등급·상태를 보지 않으므로 정지·강등된
관리자의 짝도 풀린다. 짝이 없으면 404 OPS_OPERATOR_NOT_LINKED. OPERATOR 이상, 감사 로그 UNLINK_OPS_OPERATOR.

파라미터:
- `adminId` (path, 필수): string(uuid)

응답 204: 풀었음
응답 403: VIEWER는 풀 수 없다
응답 404: 짝이 없다(OPS_OPERATOR_NOT_LINKED)

## GET /admin/v1/ops/queues/interpretation-jobs
큐 목록 — 해석 잡
인증: 필요 (Bearer)

기다리는(PENDING)·도는(RUNNING) 해석 잡, 기다리기 시작한 차례(queuedAt 오름)로 50줄까지. status로 하나만 볼 수 있다.
줄마다 id·userId·status·inputSource·purpose·queuedAt·startedAt·attempts·retryDepth와 stuck(상태판과 같은 기준보다 오래
도는 중). 메시지·사진·오류 글은 싣지 않는다. more=true면 50줄 밖에 더 있다. readAt과 시각으로 기다린 시간을 센다. VIEWER 이상.

파라미터:
- `status` (query, 선택): PENDING | RUNNING

응답 200 (조회 성공):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "attempts": "...",
      "id": "...",
      "inputSource": "...",
      "purpose": "...",
      "queuedAt": "...",
      "retryDepth": "...",
      "startedAt": "...",
      "status": "...",
      "stuck": "...",
      "userId": "..."
    }
  ]
}
```
응답 400 (모르는 status):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "attempts": "...",
      "id": "...",
      "inputSource": "...",
      "purpose": "...",
      "queuedAt": "...",
      "retryDepth": "...",
      "startedAt": "...",
      "status": "...",
      "stuck": "...",
      "userId": "..."
    }
  ]
}
```

## GET /admin/v1/ops/queues/interpretation-jobs/failures
큐 목록 — 해석 잡 실패 사유
인증: 필요 (Bearer)

지난 24시간(since부터) 빈손으로 끝난 해석 잡. reasons는 status(NO_SCHEDULE·FAILED)·failureReason(InterpretationFailureReason,
옛 잡은 null)별 수로 많은 차례, recent는 최근에 끝난 차례로 50줄까지(id·userId·status·failureReason·inputSource·purpose·
queuedAt·finishedAt·attempts). 오류 글(last_error)은 싣지 않는다. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "reasons": [
    {
      "count": "...",
      "failureReason": "...",
      "status": "..."
    }
  ],
  "recent": [
    {
      "attempts": "...",
      "failureReason": "...",
      "finishedAt": "...",
      "id": "...",
      "inputSource": "...",
      "purpose": "...",
      "queuedAt": "...",
      "status": "...",
      "userId": "..."
    }
  ],
  "since": "string(date-time)"
}
```

## GET /admin/v1/ops/queues/marketing-push
큐 목록 — 마케팅 푸시
인증: 필요 (Bearer)

받는 사람이 남은 마케팅 푸시, 보내기(캠페인)마다 한 줄로 만든 차례(campaignCreatedAt 오름) 50줄까지. 줄마다 campaignId·
campaignStatus·test·pending(아직 안 집음)·claimed(집고 안 끝남)·claimStale(상태판과 같은 기준보다 오래 쥠)·oldestClaimedAt.
받는 사람 한 명씩은 싣지 않는다. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "campaignCreatedAt": "...",
      "campaignId": "...",
      "campaignStatus": "...",
      "claimStale": "...",
      "claimed": "...",
      "oldestClaimedAt": "...",
      "pending": "...",
      "test": "..."
    }
  ]
}
```

## GET /admin/v1/ops/queues/roster-solve-runs
큐 목록 — 근무표 계산
인증: 필요 (Bearer)

기다리는(QUEUED)·도는(RUNNING) 근무표 계산, queuedAt 오름으로 50줄까지. status로 하나만 볼 수 있다. 줄마다 id·rosterId·
kind(FULL·FILL·WHAT_IF)·status·triggeredBy·queuedAt·startedAt·leaseUntil·attempts·timeLimitSeconds와 leaseExpired(도는
중인데 기한이 지남). 실패 글은 싣지 않는다. VIEWER 이상.

파라미터:
- `status` (query, 선택): QUEUED | RUNNING

응답 200 (조회 성공):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "attempts": "...",
      "id": "...",
      "kind": "...",
      "leaseExpired": "...",
      "leaseUntil": "...",
      "queuedAt": "...",
      "rosterId": "...",
      "startedAt": "...",
      "status": "...",
      "timeLimitSeconds": "...",
      "triggeredBy": "..."
    }
  ]
}
```
응답 400 (모르는 status):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "attempts": "...",
      "id": "...",
      "kind": "...",
      "leaseExpired": "...",
      "leaseUntil": "...",
      "queuedAt": "...",
      "rosterId": "...",
      "startedAt": "...",
      "status": "...",
      "timeLimitSeconds": "...",
      "triggeredBy": "..."
    }
  ]
}
```

## GET /admin/v1/ops/queues/support-cases
큐 목록 — 문의·신고 처리
인증: 필요 (Bearer)

에이전트가 분류 중(lane TRIAGING)·조사 중(INVESTIGATING)이거나 운영 채널에 아직 올리지 않은(UNPOSTED — AWAITING인데 게시를
시도하지 않음) 운영 건, 만든 차례로 50줄까지. 줄마다 id·lane·kind·state·topic·ownerId·createdAt·triageStartedAt·
triageAttempts·investigationStartedAt. 판단 까닭·초안은 싣지 않는다 — 내용은 처리함 상세에서. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "limit": "integer(int32)",
  "more": "boolean",
  "readAt": "string(date-time)",
  "rows": [
    {
      "createdAt": "...",
      "id": "...",
      "investigationStartedAt": "...",
      "kind": "...",
      "lane": "...",
      "ownerId": "...",
      "state": "...",
      "topic": "...",
      "triageAttempts": "...",
      "triageStartedAt": "..."
    }
  ]
}
```

## GET /admin/v1/ops/snapshot
운영 상태판 스냅샷
인증: 필요 (Bearer)

서버 수집기가 주기(기본 30초)마다 만든 마지막 한 장. 이 요청은 Redis·DB 큐를 직접 세지 않는다 — 관리자 수·새로 고침 빈도와
무관하게 부하가 같다. redis(대기열 길이·방 묶음·구독 수·정기 작업 잠금), database(큐 표의 상태별 수와 가장 오래 기다린 시각),
process(수집한 인스턴스의 힙·GC 멈춤·CPU·스레드·커넥션 풀) 셋이고, 못 읽은 쪽·없는 지표는 null이다. 수집기가 75초 넘게
쓰지 않았으면 snapshot이 null이다. 개수와 시각만 있고 회원 정보는 없다. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "now": "string(date-time)",
  "snapshot": {
    "capturedAt": "string(date-time)",
    "database": "...",
    "process": "...",
    "redis": "..."
  }
}
```

## GET /admin/v1/ops/snapshot/trend
운영 상태판 추세
인증: 필요 (Bearer)

지난 24시간을 15분 칸으로 — 칸마다 값 이름별 최댓값(스냅샷의 납작한 값: 개수, *AgeSeconds, process.*). 쌓아 둔
ops_snapshots만 읽고, 인스턴스마다 1분 동안 같은 답을 낸다. 기록이 없는 칸은 빠진다. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "bucket": "string",
  "buckets": [
    {
      "peaks": "...",
      "start": "..."
    }
  ],
  "from": "string(date-time)",
  "to": "string(date-time)"
}
```

## GET /admin/v1/ops/workers
워커 표
인증: 필요 (Bearer)

이 서버가 아는 워커 전부(정기 작업 → 상주 워커, 이름 차례)와 그 마지막 기록. 이름은 <클래스>.<메서드>(정기 작업),
<클래스>.loop·UserEventStreams.heartbeat(루프), InboundStream.<제공자 키>(상시 연결)다. 기록이 아직 없으면
recorded=false이고 기록 칸이 전부 null이다 — 콘솔은 "기록 시작 전"으로 둔다. 지금은 없는 워커의 옛 줄은 running=false로 뒤에 붙는다.
정기 작업은 startedAt·finishedAt·outcome(OK·FAILED·SKIPPED_LOCK)·processed(워커가 알릴 때만)·errorSummary(예외 클래스 +
고정 글, 메시지는 싣지 않음), 상주 워커는 heartbeatAt(루프가 마지막으로 돈 때, 30초마다 덮어씀)·restartCount(이 프로세스에서),
상시 연결은 connectionState·lastReadyAt·lastResumedAt도 있다. recentFailures는 최근 7일 실패 3개까지. readAt과 비교해 묵은
정도를 본다. VIEWER 이상.

응답 200 (조회 성공):
```json
{
  "readAt": "string(date-time)",
  "workers": [
    {
      "connectionState": "...",
      "errorSummary": "...",
      "finishedAt": "...",
      "heartbeatAt": "...",
      "intervalSeconds": "...",
      "kind": "...",
      "lastReadyAt": "...",
      "lastResumedAt": "...",
      "name": "...",
      "outcome": "...",
      "processed": "...",
      "recentFailures": "...",
      "recorded": "...",
      "restartCount": "...",
      "running": "...",
      "startedAt": "...",
      "updatedAt": "..."
    }
  ]
}
```

## GET /admin/v1/registrations/ai
일정 등록 › AI로 등록
인증: 필요 (Bearer)

steps는 visited(conversation_opened, 앱 이벤트) → requested → found → registered → returned이고 ②~⑤는 서버 기록이다.
단계마다 users(사람 수)·events(건수)·rate(앞 단계 사람 수 대비 이 단계 사람 수, 첫 단계와 앞 단계가 0명이면 null)를
준다. requested는 방문에 이어 사용자가 보낸 요청(글·사진·음성·공유·메모·
AI 분석, 메신저 자동과 다시 보내기 제외)이 있는 사람이다. window=session(기본)은 AI 화면을 연 뒤 30분 안의 요청,
window=7d는 기간 안 첫 방문 뒤 7일 안의 요청을 그 방문의 요청으로 센다. found는 그 요청 가운데 제안을 하나 이상
남긴 것(다시 보내기가 남긴 것 포함), registered는 그 제안 가운데 캘린더에 들어간 것(수락·자동 반영·고쳐서 추가),
returned는 첫 요청 뒤 7일 안에 다른 요청을 또 보낸 사람이다. entry를 주면 그 들어온 곳의 방문만 센다.
entries는 들어온 곳별 [visits, visitors, requesters, requestRate]다. sources는 기간 안의 모든 요청을 보낸 방식
(text·image·voice·share·memo·analysis·messenger)별로 결과(found·noSchedule·failed·held·answered·inProgress)와
등록률(registered/proposals)로 나눈 것이고 messenger는 사용자 퍼널에 들어가지 않는다. outcomes는 사용자가 보낸
요청이 남긴 제안의 등록 결과 [tapped, automatic, edited, rejected, pending]다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `window` (query, 선택): string
- `entry` (query, 선택): string
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "counting": "string",
  "countingMinutes": "integer(int64)",
  "entries": [
    {
      "entry": "...",
      "requestRate": "...",
      "requesters": "...",
      "visitors": "...",
      "visits": "..."
    }
  ],
  "entry": "string",
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "outcomes": {
    "automatic": "integer(int64)",
    "edited": "integer(int64)",
    "pending": "integer(int64)",
    "rejected": "integer(int64)",
    "tapped": "integer(int64)",
    "total": "integer(int64)"
  },
  "returnDays": "integer(int64)",
  "sources": [
    {
      "answered": "...",
      "failed": "...",
      "failedRate": "...",
      "found": "...",
      "foundRate": "...",
      "held": "...",
      "inProgress": "...",
      "noSchedule": "...",
      "noScheduleRate": "...",
      "proposals": "...",
      "registered": "...",
      "registrationRate": "...",
      "requests": "...",
      "source": "...",
      "users": "..."
    }
  ],
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간·window·entry·필터가 규칙을 벗어남):
```json
{
  "counting": "string",
  "countingMinutes": "integer(int64)",
  "entries": [
    {
      "entry": "...",
      "requestRate": "...",
      "requesters": "...",
      "visitors": "...",
      "visits": "..."
    }
  ],
  "entry": "string",
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "outcomes": {
    "automatic": "integer(int64)",
    "edited": "integer(int64)",
    "pending": "integer(int64)",
    "rejected": "integer(int64)",
    "tapped": "integer(int64)",
    "total": "integer(int64)"
  },
  "returnDays": "integer(int64)",
  "sources": [
    {
      "answered": "...",
      "failed": "...",
      "failedRate": "...",
      "found": "...",
      "foundRate": "...",
      "held": "...",
      "inProgress": "...",
      "noSchedule": "...",
      "noScheduleRate": "...",
      "proposals": "...",
      "registered": "...",
      "registrationRate": "...",
      "requests": "...",
      "source": "...",
      "users": "..."
    }
  ],
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/registrations/manual
일정 등록 › 직접 등록
인증: 필요 (Bearer)

steps는 opened(event_form_opened, 앱 이벤트) → saved(손으로 만든 일정 — 출처 줄 schedule_origins가 없는 일정, 서버 기록)다.
서버 기록에는 들어온 곳이 없어 두 단계는 따로 센다. saved의 rate는 연 사람 대비 저장한 사람이라 1을 넘을 수 있다. entries는 들어온 곳(entry)별 [opens, openers, saves, savers,
saveRate]이고 저장 쪽은 manual_event_created 이벤트의 entry다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `appVersion` (query, 선택): string
- `deviceClass` (query, 선택): string
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "entries": [
    {
      "entry": "...",
      "openers": "...",
      "opens": "...",
      "saveRate": "...",
      "savers": "...",
      "saves": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간 또는 필터가 규칙을 벗어남):
```json
{
  "entries": [
    {
      "entry": "...",
      "openers": "...",
      "opens": "...",
      "saveRate": "...",
      "savers": "...",
      "saves": "..."
    }
  ],
  "filter": {
    "appVersion": "string",
    "deviceClass": "string",
    "excludeTestUsers": "boolean",
    "minAppVersion": "string"
  },
  "steps": [
    {
      "events": "...",
      "name": "...",
      "parts": "...",
      "rate": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/reports
신고함 목록
인증: 필요 (Bearer)

신고 한 건이 한 줄이다. status(PENDING·ACTIONED·DISMISSED)로 좁히고, 처리 대기는 오래 기다린 차례·그 밖은 최근 차례.
줄마다 같은 대상의 처리 대기·전체 신고 수(sameTargetPending·sameTargetTotal), 기다린 초(waitingSeconds — 처리 대기는
지금까지, 처리한 것은 처리까지). 대상의 이름·제목·닉네임은 가려서(maskedTarget "●●●●") 준다. pendingCount·
pendingTargets는 필터와 무관한 전체 처리 대기 수다(메뉴의 "처리 대기 N"). page 0부터, size 기본 20·최대 50. VIEWER 이상.

파라미터:
- `status` (query, 선택): string
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "maskedTarget": "...",
      "reason": "...",
      "sameTargetPending": "...",
      "sameTargetTotal": "...",
      "status": "...",
      "targetId": "...",
      "targetType": "...",
      "waitingSeconds": "..."
    }
  ],
  "page": "integer(int32)",
  "pendingCount": "integer(int64)",
  "pendingTargets": "integer(int64)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (모르는 status):
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "maskedTarget": "...",
      "reason": "...",
      "sameTargetPending": "...",
      "sameTargetTotal": "...",
      "status": "...",
      "targetId": "...",
      "targetType": "...",
      "waitingSeconds": "..."
    }
  ],
  "page": "integer(int32)",
  "pendingCount": "integer(int64)",
  "pendingTargets": "integer(int64)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/reports/stats
신고·차단 현황
인증: 필요 (Bearer)

기간(from 이상 to 미만, 주지 않으면 최근 7일) 안에 접수한 신고의 대상별·사유별 수, 기간 안에 처리한 신고 수와 걸린 시간
분포(under_1h·1_6h·6_24h·1_3d·over_3d)·24시간 안 처리 비율(처리 목표, 처리한 것이 없으면 null), 지금 처리 대기와 그중
24시간을 넘긴 것, 기간 안에 생긴 차단과 지금 남아 있는 차단 수. 서버 표에서 센다. VIEWER 이상.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200 (조회 성공):
```json
{
  "activeBlocks": "integer(int64)",
  "blocksInWindow": "integer(int64)",
  "pendingNow": "integer(int64)",
  "pendingOver24h": "integer(int64)",
  "reportsByReason": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "reportsByTarget": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "resolvedInWindow": "integer(int64)",
  "resolvedWithin24h": "number(double)",
  "timeToResolve": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 거꾸로이거나 92일을 넘는다):
```json
{
  "activeBlocks": "integer(int64)",
  "blocksInWindow": "integer(int64)",
  "pendingNow": "integer(int64)",
  "pendingOver24h": "integer(int64)",
  "reportsByReason": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "reportsByTarget": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "resolvedInWindow": "integer(int64)",
  "resolvedWithin24h": "number(double)",
  "timeToResolve": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/reports/{id}
신고 상세
인증: 필요 (Bearer)

이 신고와 같은 대상의 신고 모음 — 사유별 수, 신고한 사람 수, 책임자(subjectUserId — 사용자 신고는 그 사람, 모임은 모임장,
일정·조율은 만든 사람)의 가입일·모임 수, 대상이 속한 모임(teamId, 모임 숨김의 대상). 대상은 가려서 준다. VIEWER 이상.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "maskedTarget": "string",
  "reason": "string",
  "reasons": {},
  "reporterCount": "integer(int64)",
  "reporterId": "string(uuid)",
  "resolution": "string",
  "resolvedAt": "string(date-time)",
  "resolvedBy": "string(uuid)",
  "sameTargetPending": "integer(int64)",
  "sameTargetTotal": "integer(int64)",
  "status": "string",
  "subjectJoinedAt": "string(date-time)",
  "subjectTeamCount": "integer(int32)",
  "subjectUserId": "string(uuid)",
  "targetId": "string(uuid)",
  "targetType": "string",
  "teamId": "string(uuid)"
}
```
응답 404 (그런 신고가 없다(REPORT_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "maskedTarget": "string",
  "reason": "string",
  "reasons": {},
  "reporterCount": "integer(int64)",
  "reporterId": "string(uuid)",
  "resolution": "string",
  "resolvedAt": "string(date-time)",
  "resolvedBy": "string(uuid)",
  "sameTargetPending": "integer(int64)",
  "sameTargetTotal": "integer(int64)",
  "status": "string",
  "subjectJoinedAt": "string(date-time)",
  "subjectTeamCount": "integer(int32)",
  "subjectUserId": "string(uuid)",
  "targetId": "string(uuid)",
  "targetType": "string",
  "teamId": "string(uuid)"
}
```

## GET /admin/v1/reports/{id}/original
신고 대상 원문 보기
인증: 필요 (Bearer)

fields — 모임 name·description, 사용자 nickname, 모임 일정 title·location·description, 일정 조율 title·location·notes.
대상이 사라졌으면 비어 있다. OPERATOR 이상, 감사 로그(VIEW_REPORT_ORIGINAL)를 남긴다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "fields": {},
  "reportId": "string(uuid)",
  "targetDeleted": "boolean",
  "targetId": "string(uuid)",
  "targetType": "string"
}
```
응답 403 (VIEWER는 볼 수 없다):
```json
{
  "fields": {},
  "reportId": "string(uuid)",
  "targetDeleted": "boolean",
  "targetId": "string(uuid)",
  "targetType": "string"
}
```
응답 404 (그런 신고가 없다):
```json
{
  "fields": {},
  "reportId": "string(uuid)",
  "targetDeleted": "boolean",
  "targetId": "string(uuid)",
  "targetType": "string"
}
```

## POST /admin/v1/reports/{id}/resolve
신고 처리
인증: 필요 (Bearer)

action — SUSPEND_USER(책임자를 정지, suspendUntil을 비우면 풀 때까지), HIDE_TEAM(대상이 속한 모임을 숨김 — 모임이 없는
대상이면 400 REPORT_NO_TEAM), NONE(문제 없음으로 닫기). 한 트랜잭션에서 조치하고 같은 대상의 처리 대기 신고를 모두 닫는다
(조치면 ACTIONED, NONE이면 DISMISSED). 커밋 뒤 신고한 사람마다 한 번 "신고를 처리했어요." 푸시 — 무엇을 했는지는
말하지 않는다. 이미 처리한 신고는 409 REPORT_ALREADY_RESOLVED(알림도 다시 가지 않는다). OPERATOR 이상, 감사 로그
RESOLVE_REPORT(+ 조치의 SUSPEND_USER·HIDE_TEAM).

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "action": "SUSPEND_USER | HIDE_TEAM | NONE",
  "note": "string",
  "suspendUntil": "string(date-time)"
}
```

응답 200 (처리함 — closed(닫은 수)와 처리 뒤의 상세):
```json
{
  "closed": "integer(int32)",
  "report": {
    "createdAt": "string(date-time)",
    "id": "string(uuid)",
    "maskedTarget": "string",
    "reason": "string",
    "reasons": {},
    "reporterCount": "integer(int64)",
    "reporterId": "string(uuid)",
    "resolution": "string",
    "resolvedAt": "string(date-time)",
    "resolvedBy": "string(uuid)",
    "sameTargetPending": "integer(int64)",
    "sameTargetTotal": "integer(int64)",
    "status": "string",
    "subjectJoinedAt": "string(date-time)",
    "subjectTeamCount": "integer(int32)",
    "subjectUserId": "string(uuid)",
    "targetId": "string(uuid)",
    "targetType": "string",
    "teamId": "string(uuid)"
  }
}
```
응답 400 (모임이 없는 대상에 HIDE_TEAM(REPORT_NO_TEAM), 정지 기한이 지났음(SUSPENSION_INVALID)):
```json
{
  "closed": "integer(int32)",
  "report": {
    "createdAt": "string(date-time)",
    "id": "string(uuid)",
    "maskedTarget": "string",
    "reason": "string",
    "reasons": {},
    "reporterCount": "integer(int64)",
    "reporterId": "string(uuid)",
    "resolution": "string",
    "resolvedAt": "string(date-time)",
    "resolvedBy": "string(uuid)",
    "sameTargetPending": "integer(int64)",
    "sameTargetTotal": "integer(int64)",
    "status": "string",
    "subjectJoinedAt": "string(date-time)",
    "subjectTeamCount": "integer(int32)",
    "subjectUserId": "string(uuid)",
    "targetId": "string(uuid)",
    "targetType": "string",
    "teamId": "string(uuid)"
  }
}
```
응답 404 (그런 신고가 없거나 책임자가 탈퇴했다):
```json
{
  "closed": "integer(int32)",
  "report": {
    "createdAt": "string(date-time)",
    "id": "string(uuid)",
    "maskedTarget": "string",
    "reason": "string",
    "reasons": {},
    "reporterCount": "integer(int64)",
    "reporterId": "string(uuid)",
    "resolution": "string",
    "resolvedAt": "string(date-time)",
    "resolvedBy": "string(uuid)",
    "sameTargetPending": "integer(int64)",
    "sameTargetTotal": "integer(int64)",
    "status": "string",
    "subjectJoinedAt": "string(date-time)",
    "subjectTeamCount": "integer(int32)",
    "subjectUserId": "string(uuid)",
    "targetId": "string(uuid)",
    "targetType": "string",
    "teamId": "string(uuid)"
  }
}
```
응답 409 (이미 처리한 신고(REPORT_ALREADY_RESOLVED)):
```json
{
  "closed": "integer(int32)",
  "report": {
    "createdAt": "string(date-time)",
    "id": "string(uuid)",
    "maskedTarget": "string",
    "reason": "string",
    "reasons": {},
    "reporterCount": "integer(int64)",
    "reporterId": "string(uuid)",
    "resolution": "string",
    "resolvedAt": "string(date-time)",
    "resolvedBy": "string(uuid)",
    "sameTargetPending": "integer(int64)",
    "sameTargetTotal": "integer(int64)",
    "status": "string",
    "subjectJoinedAt": "string(date-time)",
    "subjectTeamCount": "integer(int32)",
    "subjectUserId": "string(uuid)",
    "targetId": "string(uuid)",
    "targetType": "string",
    "teamId": "string(uuid)"
  }
}
```

## GET /admin/v1/reports/{id}/support-case
신고의 운영 건
인증: 필요 (Bearer)

신고는 같은 대상끼리 건 하나로 모인다. 처리 대기인 신고는 그 대상의 열린 건, 처리한 신고는 그 대상의 닫힌 건 가운데 이 신고가
기다리던 동안 살아 있던 것(처리한 때보다 먼저 열렸고 신고가 들어온 뒤 닫힌 것) 중 닫힌 때가 처리한 때에 가장 가까운 것 — 이
신고를 닫은 건이다. 맞는 건이 없으면(운영 스위치가 꺼졌던 때, 없는 신고) 404 SUPPORT_CASE_NOT_FOUND. VIEWER 이상(신고
상세와 같다).
칸은 표에 있는 것뿐이다(분류의 확신도는 저장하지 않아 없다) — kind(INQUIRY·REPORT), state(TRIAGING·AUTO_REPLIED·
AWAITING·DECIDING·INVESTIGATING·CONFIRMED·DISMISSED), topic, opsReason(Omni의 판단 까닭), proposal(kind SEND_REPLY·RESOLVE,
action SUSPEND_USER·HIDE_TEAM·NONE, suspendDays), replyOnConfirm·replyOnDismiss(버튼마다 나갈 글), progressNotes(보낸
중간 안내와 보낸 관리자), decision(누른 버튼 CONFIRM·DISMISS·REPLY, 누른 관리자, 때 — 닫히지 않았거나 자동 답이면 null),
investigations(조사마다 outcome CONFIRMED·INCONCLUSIVE, guidance 코드, findings와 받치는 근거 번호, gaps, 서버가 번호를
매긴 evidence, 남긴 때). 운영 채널의 토큰·메시지 자리는 싣지 않는다. 감사 로그는 남기지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```
응답 403 (정지된 계정):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (운영 건이 없다(SUPPORT_CASE_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "decision": {
    "decidedAt": "string(date-time)",
    "decidedByEmail": "string",
    "decidedById": "string(uuid)",
    "decision": "string"
  },
  "id": "string(uuid)",
  "inquiryId": "string(uuid)",
  "investigations": [
    {
      "createdAt": "...",
      "droppedUnsupported": "...",
      "evidence": "...",
      "findings": "...",
      "gaps": "...",
      "guidance": "...",
      "outcome": "..."
    }
  ],
  "kind": "string",
  "opsReason": "string",
  "progressNotes": [
    {
      "body": "...",
      "createdAt": "...",
      "sentByEmail": "...",
      "sentById": "..."
    }
  ],
  "proposal": {
    "action": "string",
    "kind": "string",
    "suspendDays": "integer(int32)"
  },
  "replyOnConfirm": "string",
  "replyOnDismiss": "string",
  "state": "string",
  "targetId": "string(uuid)",
  "targetType": "string",
  "topic": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /admin/v1/schedules/deleted
지운 일정
인증: 필요 (Bearer)

기간 안에 지운(지움 표시가 기간 안인) 일정의 묶음 숫자. 일정 줄·제목·사람은 싣지 않는다. 되살린 일정은 세지 않는다.
total·omni(Omni가 만든 것, 출처 AI)·omniShare. byVia는 지운 길(deleted_via: APP 앱에서 · PROPOSAL 제안 반영 ·
SYNC 캘린더 동기화 · TEAM 모임을 나가며 넘길 사람이 없음 · TEAM_DELETED 모임 삭제 · ROSTER 근무표)별 [via, total, omni].
byActor는 OWNER(주인)·OTHER(주인 아닌 사람)·SERVER(사람 없이 서버가), byOrigin은 만든 길
MANUAL·AI·CALENDAR_DEVICE·CALENDAR_SERVER. ages는 만든 지 얼마 만에 지웠나
(under_1h·1h_1d·1d_7d·7d_30d·over_30d)별 [bucket, total, omni]. medianAgeMinutes·omniMedianAgeMinutes는 가운데 값(분),
없으면 비어 있다. 시험 계정은 일정 주인으로 거른다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "ages": [
    {
      "bucket": "...",
      "omni": "...",
      "total": "..."
    }
  ],
  "byActor": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "byOrigin": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "byVia": [
    {
      "omni": "...",
      "total": "...",
      "via": "..."
    }
  ],
  "medianAgeMinutes": "number(double)",
  "omni": "integer(int64)",
  "omniMedianAgeMinutes": "number(double)",
  "omniShare": "number(double)",
  "total": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "ages": [
    {
      "bucket": "...",
      "omni": "...",
      "total": "..."
    }
  ],
  "byActor": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "byOrigin": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "byVia": [
    {
      "omni": "...",
      "total": "...",
      "via": "..."
    }
  ],
  "medianAgeMinutes": "number(double)",
  "omni": "integer(int64)",
  "omniMedianAgeMinutes": "number(double)",
  "omniShare": "number(double)",
  "total": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/screening
메시지 선별
인증: 필요 (Bearer)

선별 상태 분포와 relevance_score 히스토그램(0.05 간격, 통과·탈락을 같은 칸에서 함께 센다).
wastedRate는 선별을 통과했는데 NO_SCHEDULE로 끝난 비율 — 임계값을 옮길 근거다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200 (조회 성공):
```json
{
  "byEmbeddingModel": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "countsByStatus": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "scoreHistogram": [
    {
      "accepted": "...",
      "lowerBound": "...",
      "rejected": "..."
    }
  ],
  "wastedRate": "number(double)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "byEmbeddingModel": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "countsByStatus": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "scoreHistogram": [
    {
      "accepted": "...",
      "lowerBound": "...",
      "rejected": "..."
    }
  ],
  "wastedRate": "number(double)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/teams
모임 목록
인증: 필요 (Bearer)

최근에 만든 차례. 모임 id(teamId)·모임장 id(ownerId)로만 찾는다 — 이름은 원문이라 검색하지 않는다. hiddenOnly=true면
운영자가 숨긴 모임만. 이름은 가려서(●●●●) 준다. schedulesLast30Days는 최근 30일 안에 만든 모임 일정 수,
reportCount는 모임과 그 일정·조율에 들어온 신고 수. page는 0부터, size는 기본 20·최대 50. VIEWER 이상.

파라미터:
- `teamId` (query, 선택): string(uuid)
- `ownerId` (query, 선택): string(uuid)
- `hiddenOnly` (query, 선택): boolean
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "createdAt": "...",
      "hidden": "...",
      "id": "...",
      "maskedName": "...",
      "memberCount": "...",
      "ownerId": "...",
      "reportCount": "...",
      "schedulesLast30Days": "...",
      "status": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "createdAt": "...",
      "hidden": "...",
      "id": "...",
      "maskedName": "...",
      "memberCount": "...",
      "ownerId": "...",
      "reportCount": "...",
      "schedulesLast30Days": "...",
      "status": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/teams/stats
모임 현황
인증: 필요 (Bearer)

지금 시점의 모임 표 집계 — 상태별 모임 수(숨긴 모임은 hiddenTeams로만), 진행 중인 모임의 멤버 수 분포(1·2·3-5·6-9·10+),
최근 7일 안에 만들었거나 시작한 일정이 있는 진행 중 모임 수, 모임 수가 무료 한도(freeTeamLimit)에 닿은 사람 수(신청
중 포함). excludeTestUsers(기본 참)는 시험 계정이 모임장인 모임·시험 계정을 뺀다. VIEWER 이상.

파라미터:
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "activeTeams": "integer(int64)",
  "archivedTeams": "integer(int64)",
  "freeTeamLimit": "integer(int32)",
  "hiddenTeams": "integer(int64)",
  "memberCountDistribution": [
    {
      "label": "...",
      "teams": "..."
    }
  ],
  "pendingDeleteTeams": "integer(int64)",
  "teamsWithScheduleLast7Days": "integer(int64)",
  "usersAtTeamLimit": "integer(int64)"
}
```

## GET /admin/v1/teams/{id}
모임 상세
인증: 필요 (Bearer)

상태(ACTIVE·ARCHIVED·PENDING_DELETE)·가입 방식·끝나는 날·모임장·멤버 수·기다리는 가입 신청·최근 30일 일정 수·일정
조율 결정/전체·신고 수(전체·대기)·숨긴 때. 이름은 가려서 준다. VIEWER 이상, 감사 로그 없음.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```
응답 404 (그런 모임이 없다(TEAM_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```

## PUT /admin/v1/teams/{id}/hidden
모임 숨기기
인증: 필요 (Bearer)

멤버를 포함한 모두에게서 모임과 그 일정을 가린다 — 앱에서는 없는 모임처럼 보이고(목록·상세·초대·가입 모두 404), 일정은
캘린더·목록·상세에서 빠진다. 숨긴 동안 끝나는 날·완전 삭제·일정 조율 마감 같은 정기 작업과 메신저 수집이 멈춘다. 모임장에게
"운영 정책에 따라 모임이 가려졌어요." 푸시를 한 번 보낸다. 이미 숨긴 모임이면 아무것도 하지 않는다(알림·감사 로그 없음).
삭제는 하지 않는다. 응답은 숨긴 뒤의 상세. OPERATOR 이상, 감사 로그(HIDE_TEAM).

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (숨겼거나 이미 숨겨 있다):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```
응답 404 (그런 모임이 없다):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```

## DELETE /admin/v1/teams/{id}/hidden
모임 숨김 풀기
인증: 필요 (Bearer)

모임과 일정이 그대로 돌아온다(삭제 대기 중인 모임의 일정은 삭제 대기의 숨김 그대로). 알리지 않는다. 숨겨 있지 않으면 아무것도
하지 않는다. OPERATOR 이상, 감사 로그(UNHIDE_TEAM).

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (풀었거나 원래 숨겨 있지 않다):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```
응답 404 (그런 모임이 없다):
```json
{
  "createdAt": "string(date-time)",
  "endPolicy": "string",
  "endsAt": "string(date-time)",
  "hasDescription": "boolean",
  "hiddenAt": "string(date-time)",
  "id": "string(uuid)",
  "joinPolicy": "string",
  "maskedName": "string",
  "memberCount": "integer(int32)",
  "ownerId": "string(uuid)",
  "pendingJoinRequests": "integer(int32)",
  "pendingReportCount": "integer(int64)",
  "reportCount": "integer(int64)",
  "schedulesLast30Days": "integer(int32)",
  "status": "string",
  "timePollsDecided": "integer(int32)",
  "timePollsTotal": "integer(int32)"
}
```

## GET /admin/v1/teams/{id}/original
모임 원문 보기
인증: 필요 (Bearer)

이름·설명 원문. OPERATOR 이상, 감사 로그(VIEW_TEAM_ORIGINAL)를 남긴다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "description": "string",
  "id": "string(uuid)",
  "name": "string"
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER는 볼 수 없다)):
```json
{
  "description": "string",
  "id": "string(uuid)",
  "name": "string"
}
```
응답 404 (그런 모임이 없다):
```json
{
  "description": "string",
  "id": "string(uuid)",
  "name": "string"
}
```

## GET /admin/v1/themes
테마 전체
인증: 필요 (Bearer)

내린 것까지 모두 보여 줄 순서대로. 줄마다 글자 대비가 모자란 곳(contrastProblems)을 함께 준다. VIEWER 이상.

응답 200 (조회 성공):
```json
[
  {
    "brightness": "LIGHT | DARK",
    "colors": {
      "accent": "...",
      "accentPressed": "...",
      "background": "...",
      "border": "...",
      "fill": "...",
      "holiday": "...",
      "onAccent": "...",
      "saturday": "...",
      "surface": "...",
      "textPrimary": "...",
      "textSecondary": "...",
      "textTertiary": "..."
    },
    "contrastProblems": [
      "string"
    ],
    "id": "string",
    "name": "string",
    "published": "boolean",
    "sortOrder": "integer(int32)",
    "tier": "FREE | PLUS"
  }
]
```
응답 403 (관리자 권한 없음):
```json
[
  {
    "brightness": "LIGHT | DARK",
    "colors": {
      "accent": "...",
      "accentPressed": "...",
      "background": "...",
      "border": "...",
      "fill": "...",
      "holiday": "...",
      "onAccent": "...",
      "saturday": "...",
      "surface": "...",
      "textPrimary": "...",
      "textSecondary": "...",
      "textTertiary": "..."
    },
    "contrastProblems": [
      "string"
    ],
    "id": "string",
    "name": "string",
    "published": "boolean",
    "sortOrder": "integer(int32)",
    "tier": "FREE | PLUS"
  }
]
```

## POST /admin/v1/themes
테마 만들기
인증: 필요 (Bearer)

OPERATOR 이상. 글자 대비가 모자라면 저장하지 않는다. CREATE_COLOR_THEME이 감사 로그에 남는다.

요청 본문:
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```

응답 201 (만듦):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 400 (형식이 맞지 않음(id·색 #RRGGBB 등)):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 403 (OPERATOR 미만):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 409 (같은 id가 이미 있음):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 422 (글자 대비가 모자람(code UNREADABLE_THEME, message에 모자란 곳)):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```

## PUT /admin/v1/themes/{id}
테마 고치기
인증: 필요 (Bearer)

id는 바꾸지 않고 나머지를 보낸 값으로 덮는다. 내리려면 published를 끈다(지우기는 없다). OPERATOR 이상. EDIT_COLOR_THEME이 남는다.

파라미터:
- `id` (path, 필수): string

요청 본문:
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```

응답 200 (고침):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 400 (형식이 맞지 않음):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 403 (OPERATOR 미만):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 404 (없는 테마):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```
응답 422 (글자 대비가 모자람(code UNREADABLE_THEME)):
```json
{
  "brightness": "LIGHT | DARK",
  "colors": {
    "accent": "string",
    "accentPressed": "string",
    "background": "string",
    "border": "string",
    "fill": "string",
    "holiday": "string",
    "onAccent": "string",
    "saturday": "string",
    "surface": "string",
    "textPrimary": "string",
    "textSecondary": "string",
    "textTertiary": "string"
  },
  "contrastProblems": [
    "string"
  ],
  "id": "string",
  "name": "string",
  "published": "boolean",
  "sortOrder": "integer(int32)",
  "tier": "FREE | PLUS"
}
```

## GET /admin/v1/usage/active-users
사용량
인증: 필요 (Bearer)

UTC 날짜별 DAU, 그날로 끝나는 7일 WAU·30일 MAU, WAU/MAU, 참여 사용자. 활성은 인증된 API 요청
(user_daily_activity)이다. **참여는 그날 일정을 캘린더에 등록한 사람이다**(서버 기록) — 손으로 만든 일정(만든 때)
또는 캘린더에 들어간 AI 제안(정해진 때, 메신저 자동 포함). summary는 기간 안의 활성 사용자와 그중 같은 기간에
등록한 사용자다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "days": [
    {
      "dau": "...",
      "day": "...",
      "engaged": "...",
      "mau": "...",
      "wau": "...",
      "wauOverMau": "..."
    }
  ],
  "summary": {
    "activeUsers": "integer(int64)",
    "engagedRate": "number(double)",
    "engagedUsers": "integer(int64)"
  },
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "days": [
    {
      "dau": "...",
      "day": "...",
      "engaged": "...",
      "mau": "...",
      "wau": "...",
      "wauOverMau": "..."
    }
  ],
  "summary": {
    "activeUsers": "integer(int64)",
    "engagedRate": "number(double)",
    "engagedUsers": "integer(int64)"
  },
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/usage/retention
가입 주 코호트 리텐션
인증: 필요 (Bearer)

[from, to)에 가입한 사용자를 UTC 주(월요일 시작, from은 그 주 월요일로 당긴다)로 묶어
D1/D7/D30을 준다. DN은 가입일(UTC) + N일 그 하루에 활성(인증된 API 요청)이었는지다 —
N일 안에 한 번이라도 온 것이 아니다. eligible은 그 날(UTC)이 이미 끝난 사람 수이고
rate = retained / eligible이다. 아직 그 날이 끝나지 않은 사람은 분모에도 분자에도 없다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `excludeTestUsers` (query, 선택): boolean

응답 200 (조회 성공):
```json
{
  "cohorts": [
    {
      "d1": "...",
      "d30": "...",
      "d7": "...",
      "users": "...",
      "weekStart": "..."
    }
  ],
  "signupFrom": "string(date-time)",
  "signupTo": "string(date-time)"
}
```
응답 400 (기간이 규칙을 벗어남):
```json
{
  "cohorts": [
    {
      "d1": "...",
      "d30": "...",
      "d7": "...",
      "users": "...",
      "weekStart": "..."
    }
  ],
  "signupFrom": "string(date-time)",
  "signupTo": "string(date-time)"
}
```

## GET /admin/v1/users
회원 목록
인증: 필요 (Bearer)

닉네임으로만 좁힌다. 이메일로 찾지 않는 이유는 검색어 자체가 원문 유출 경로가 되기 때문이다.
이메일은 서버가 가려서 내려보내고(ja****@gmail.com), 원문을 주는 경로는 없다.
lastActiveAt은 앱이 보낸 계측 이벤트를 서버가 마지막으로 받은 시각이다. 동기화·자동 모드로 바뀐 일정은 활동이 아니다.
페이지 번호(page, 0부터)로 넘긴다. 한 페이지는 기본 20건, 최대 50건이며 그보다 큰 size는 잘린다. 내보내기 경로는 없다.
status로 거른다: ALL(기본, 탈퇴한 회원까지 전부 — 이 인자가 생기기 전과 같다) · ACTIVE(탈퇴 안 함, 정지 포함) ·
WITHDRAWN(탈퇴, 유예 중·익명화됨 모두). 줄마다 status(ACTIVE·WITHDRAWN)·withdrawnAt(탈퇴 시각)·anonymized(유예 30일
뒤 익명화됨)가 붙는다. 익명화된 회원의 nickname은 익명화가 바꿔 둔 자리표시 글이다(이메일은 원래 비어 있다).

파라미터:
- `q` (query, 선택): string
- `status` (query, 선택): ALL | ACTIVE | WITHDRAWN
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "anonymized": "...",
      "createdAt": "...",
      "id": "...",
      "integrationCount": "...",
      "lastActiveAt": "...",
      "maskedEmail": "...",
      "nickname": "...",
      "providers": "...",
      "scheduleCount": "...",
      "status": "...",
      "withdrawnAt": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (page가 음수이거나 size가 1보다 작거나 status가 셋 밖):
```json
{
  "content": [
    {
      "anonymized": "...",
      "createdAt": "...",
      "id": "...",
      "integrationCount": "...",
      "lastActiveAt": "...",
      "maskedEmail": "...",
      "nickname": "...",
      "providers": "...",
      "scheduleCount": "...",
      "status": "...",
      "withdrawnAt": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "anonymized": "...",
      "createdAt": "...",
      "id": "...",
      "integrationCount": "...",
      "lastActiveAt": "...",
      "maskedEmail": "...",
      "nickname": "...",
      "providers": "...",
      "scheduleCount": "...",
      "status": "...",
      "withdrawnAt": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/users/{id}
회원 상세
인증: 필요 (Bearer)

**이 조회는 감사 로그(VIEW_USER)를 남긴다.** 남의 개인정보를 연 순간이기 때문이다.
목록 조회는 남기지 않는다 — 페이지를 넘길 때마다 쌓이면 정작 열람 기록이 묻힌다.
등급은 토큰이 아니라 요청마다 다시 읽은 계정에서 판단한다.
usage는 이번 달 AI 일정 변환 사용량으로, 앱의 사용량 화면과 같은 셈이다.
탈퇴 유예 중인 회원이면 셀 수 없어 비어 있다.
withdrawalFeedback은 가장 최근 탈퇴 사유 {id, reason, hasDetail, withdrawnAt, restoredAt}이고, 사유 없이 탈퇴했거나
탈퇴한 적이 없으면 비어 있다. "기타"의 글은 싣지 않는다 — GET /admin/v1/withdrawal-feedback/{id}로 읽는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "automationMode": "string",
  "calendarSyncProviders": [
    "string"
  ],
  "counts": {
    "inquiries": "integer(int64)",
    "jobsLast30d": "integer(int64)",
    "pendingProposals": "integer(int64)",
    "schedules": "integer(int64)"
  },
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "identities": [
    {
      "connectedAt": "...",
      "maskedEmail": "...",
      "provider": "..."
    }
  ],
  "integrations": [
    {
      "connectedAt": "...",
      "needsReconsent": "...",
      "providerKey": "...",
      "roomCount": "..."
    }
  ],
  "maskedEmail": "string",
  "minimumConfidence": "number(double)",
  "moderation": {
    "blockedBy": "integer(int64)",
    "blocksMade": "integer(int64)",
    "reportsPending": "integer(int64)",
    "reportsReceived": "integer(int64)",
    "reportsSubmitted": "integer(int64)"
  },
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "suspension": {
    "active": "boolean",
    "reason": "string",
    "suspendedAt": "string(date-time)",
    "suspendedUntil": "string(date-time)"
  },
  "timezone": "string",
  "usage": {
    "lastResetAt": "string(date-time)",
    "limit": "integer(int32)",
    "periodStartsAt": "string(date-time)",
    "resetsAt": "string(date-time)",
    "used": "integer(int64)"
  },
  "withdrawalFeedback": {
    "hasDetail": "boolean",
    "id": "string(uuid)",
    "reason": "string",
    "restoredAt": "string(date-time)",
    "withdrawnAt": "string(date-time)"
  }
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "automationMode": "string",
  "calendarSyncProviders": [
    "string"
  ],
  "counts": {
    "inquiries": "integer(int64)",
    "jobsLast30d": "integer(int64)",
    "pendingProposals": "integer(int64)",
    "schedules": "integer(int64)"
  },
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "identities": [
    {
      "connectedAt": "...",
      "maskedEmail": "...",
      "provider": "..."
    }
  ],
  "integrations": [
    {
      "connectedAt": "...",
      "needsReconsent": "...",
      "providerKey": "...",
      "roomCount": "..."
    }
  ],
  "maskedEmail": "string",
  "minimumConfidence": "number(double)",
  "moderation": {
    "blockedBy": "integer(int64)",
    "blocksMade": "integer(int64)",
    "reportsPending": "integer(int64)",
    "reportsReceived": "integer(int64)",
    "reportsSubmitted": "integer(int64)"
  },
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "suspension": {
    "active": "boolean",
    "reason": "string",
    "suspendedAt": "string(date-time)",
    "suspendedUntil": "string(date-time)"
  },
  "timezone": "string",
  "usage": {
    "lastResetAt": "string(date-time)",
    "limit": "integer(int32)",
    "periodStartsAt": "string(date-time)",
    "resetsAt": "string(date-time)",
    "used": "integer(int64)"
  },
  "withdrawalFeedback": {
    "hasDetail": "boolean",
    "id": "string(uuid)",
    "reason": "string",
    "restoredAt": "string(date-time)",
    "withdrawnAt": "string(date-time)"
  }
}
```
응답 404 (그런 회원이 없다. 탈퇴한 회원도 여기로 온다):
```json
{
  "automationMode": "string",
  "calendarSyncProviders": [
    "string"
  ],
  "counts": {
    "inquiries": "integer(int64)",
    "jobsLast30d": "integer(int64)",
    "pendingProposals": "integer(int64)",
    "schedules": "integer(int64)"
  },
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "identities": [
    {
      "connectedAt": "...",
      "maskedEmail": "...",
      "provider": "..."
    }
  ],
  "integrations": [
    {
      "connectedAt": "...",
      "needsReconsent": "...",
      "providerKey": "...",
      "roomCount": "..."
    }
  ],
  "maskedEmail": "string",
  "minimumConfidence": "number(double)",
  "moderation": {
    "blockedBy": "integer(int64)",
    "blocksMade": "integer(int64)",
    "reportsPending": "integer(int64)",
    "reportsReceived": "integer(int64)",
    "reportsSubmitted": "integer(int64)"
  },
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "suspension": {
    "active": "boolean",
    "reason": "string",
    "suspendedAt": "string(date-time)",
    "suspendedUntil": "string(date-time)"
  },
  "timezone": "string",
  "usage": {
    "lastResetAt": "string(date-time)",
    "limit": "integer(int32)",
    "periodStartsAt": "string(date-time)",
    "resetsAt": "string(date-time)",
    "used": "integer(int64)"
  },
  "withdrawalFeedback": {
    "hasDetail": "boolean",
    "id": "string(uuid)",
    "reason": "string",
    "restoredAt": "string(date-time)",
    "withdrawnAt": "string(date-time)"
  }
}
```

## GET /admin/v1/users/{id}/activity
회원 최근 활동
인증: 필요 (Bearer)

요청(request)·캘린더 등록(registration)·거절(rejection)·설정(setting)을 새것부터 한 줄로 섞는다. 줄마다
[at, kind, summary, subject, detail]이고 summary는 한 줄 요약("요청 · 사진 → 일정 2개 발견 → 2개 등록")이다.
요청은 보낸 방식(subject)과 결과(detail: found·no_schedule·failed·held·answered·in_progress), 등록은 조치(subject:
CREATE·UPDATE…·MANUAL)와 방식(detail: tapped·automatic·edited·manual), 설정은 automation(마지막으로 바꾼 한 번,
detail=모드)·calendar_import·integration(detail=제공자)이다. 사용자가 쓴 글은 싣지 않는다.
cursor는 앞 페이지의 nextCursor이고 읽을 수 없으면 첫 페이지다. 한 페이지는 기본 20건, 최대 50건이다.

파라미터:
- `id` (path, 필수): string(uuid)
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "at": "...",
      "detail": "...",
      "kind": "...",
      "subject": "...",
      "summary": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (size가 1보다 작음):
```json
{
  "content": [
    {
      "at": "...",
      "detail": "...",
      "kind": "...",
      "subject": "...",
      "summary": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "content": [
    {
      "at": "...",
      "detail": "...",
      "kind": "...",
      "subject": "...",
      "summary": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 404 (그런 회원이 없다. 탈퇴한 회원도 여기로 온다):
```json
{
  "content": [
    {
      "at": "...",
      "detail": "...",
      "kind": "...",
      "subject": "...",
      "summary": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/users/{id}/billing
회원 결제
인증: 필요 (Bearer)

지금 요금제(plan/source/expiresAt/adFree)와 거래(최근 것부터), 구독 상태(해지 예정·결제 실패 유예),
관리자가 준 권한, Apple 서버 알림 최근 50건. 결제 문의에 답하는 데 쓴다.
환불은 여기서 하지 않는다 — Apple이 받고 Apple이 정하며, 결과는 알림으로 와서 반영된다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```

## POST /admin/v1/users/{id}/billing/grants
권한 주기
인증: 필요 (Bearer)

기한을 정해 PLUS 또는 AD_FREE를 준다(지금부터 endsAt까지, 1년 안). 이유는 필수다.
**감사 로그(GRANT_ENTITLEMENT)를 남긴다.** OPERATOR 이상.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "endsAt": "string(date-time)",
  "entitlement": "string",
  "reason": "string"
}
```

응답 200 (준 뒤의 회원 결제):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```
응답 400 (끝나는 때·이유·종류가 맞지 않음):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```
응답 403 (등급이 모자람):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```
응답 404 (없거나 탈퇴한 회원):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```

## DELETE /admin/v1/users/{id}/billing/grants/{grantId}
권한 거두기
인증: 필요 (Bearer)

관리자가 준 권한을 거둔다. **감사 로그(REVOKE_ENTITLEMENT)를 남긴다.** OPERATOR 이상. 구매로 생긴 권한은 거둘 수 없다 — Apple이 환불해야 한다.

파라미터:
- `id` (path, 필수): string(uuid)
- `grantId` (path, 필수): string(uuid)

응답 200 (거둔 뒤의 회원 결제):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```
응답 404 (그 회원에게 거둘 그런 권한이 없음):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "grants": [
    {
      "endsAt": "...",
      "entitlement": "...",
      "grantedBy": "...",
      "id": "...",
      "reason": "...",
      "revokedAt": "...",
      "startsAt": "..."
    }
  ],
  "notifications": [
    {
      "outcome": "..."
    }
  ],
  "plan": "string",
  "purchases": [
    {
      "entitlement": "...",
      "environment": "...",
      "expiresAt": "...",
      "freeTrial": "...",
      "originalTransactionId": "...",
      "productId": "...",
      "purchasedAt": "...",
      "revokedAt": "...",
      "transactionId": "..."
    }
  ],
  "source": "string",
  "subscriptions": [
    {
      "autoRenew": "...",
      "gracePeriodExpiresAt": "...",
      "originalTransactionId": "..."
    }
  ]
}
```

## PUT /admin/v1/users/{id}/suspension
사용자 정지
인증: 필요 (Bearer)

정지를 건다(이미 걸려 있으면 새 값으로 갈아 끼운다). until을 비우면 운영자가 풀 때까지다. reason은 필수(500자까지)이고
사용자에게 보이지 않는다. 정지된 사람의 모든 요청(/v1/)은 403 ACCOUNT_SUSPENDED이고(탈퇴·로그아웃·문의만 열려 있다)
푸시도 가지 않는다. 쓴 글·일정은 지우지 않는다. 응답은 지금의 정지. OPERATOR 이상, 감사 로그(SUSPEND_USER).

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "reason": "string",
  "until": "string(date-time)"
}
```

응답 200 (정지함):
```json
{
  "active": "boolean",
  "reason": "string",
  "suspendedAt": "string(date-time)",
  "suspendedUntil": "string(date-time)"
}
```
응답 400 (까닭이 비었거나 길거나, until이 지금보다 앞이다(SUSPENSION_INVALID)):
```json
{
  "active": "boolean",
  "reason": "string",
  "suspendedAt": "string(date-time)",
  "suspendedUntil": "string(date-time)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람):
```json
{
  "active": "boolean",
  "reason": "string",
  "suspendedAt": "string(date-time)",
  "suspendedUntil": "string(date-time)"
}
```
응답 404 (없거나 탈퇴한 회원):
```json
{
  "active": "boolean",
  "reason": "string",
  "suspendedAt": "string(date-time)",
  "suspendedUntil": "string(date-time)"
}
```

## DELETE /admin/v1/users/{id}/suspension
사용자 정지 풀기
인증: 필요 (Bearer)

걸려 있지 않아도 204다. 실제로 풀었을 때만 감사 로그(UNSUSPEND_USER)를 남긴다. OPERATOR 이상.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 풀었거나 이미 풀려 있다
응답 403: 정지된 계정이거나 등급이 모자람

## POST /admin/v1/users/{id}/usage/reset
회원 이번 달 사용량 초기화
인증: 필요 (Bearer)

이번 달 AI 일정 변환 사용량을 0으로 되돌리고, 초기화 뒤의 사용량을 돌려준다.
해석 잡 기록은 지우지 않는다. 한도를 세는 구간의 시작만 지금으로 당기므로 상한 판정과 앱의
사용량 화면(GET /v1/me/usage)이 함께 바뀌고, 다음 자동 초기화 시각(resetsAt)은 그대로다.
**이 요청은 감사 로그(RESET_USER_USAGE)를 남긴다.** OPERATOR 이상만 할 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (초기화 뒤의 사용량):
```json
{
  "lastResetAt": "string(date-time)",
  "limit": "integer(int32)",
  "periodStartsAt": "string(date-time)",
  "resetsAt": "string(date-time)",
  "used": "integer(int64)"
}
```
응답 403 (정지된 계정이거나 등급이 모자람(VIEWER)):
```json
{
  "lastResetAt": "string(date-time)",
  "limit": "integer(int32)",
  "periodStartsAt": "string(date-time)",
  "resetsAt": "string(date-time)",
  "used": "integer(int64)"
}
```
응답 404 (그런 회원이 없거나 탈퇴한 회원):
```json
{
  "lastResetAt": "string(date-time)",
  "limit": "integer(int32)",
  "periodStartsAt": "string(date-time)",
  "resetsAt": "string(date-time)",
  "used": "integer(int64)"
}
```

## GET /admin/v1/withdrawal-feedback
탈퇴 사유
인증: 필요 (Bearer)

기간 안에 사유를 남기고 탈퇴한 줄. from·to는 ISO-8601 시각이고 from은 들고 to는 들지 않는다(다른 운영 지표와 같다) —
하루의 경계는 콘솔이 운영자 시간대로 정해 보낸다. 마지막 날까지 보려면 to에 그다음 날 0시를 보낸다. 둘 다 비우면 최근 30일,
한쪽만 비우면 to는 지금·from은 to의 30일 전. 기간은 92일까지.
counts는 기간 전체의 사유별 수로 사유 다섯 개(NOT_USING·INCONVENIENT·MISSING_FEATURE·SWITCHING_APP·OTHER)가 늘 다 있고
없는 사유는 0이다. total은 그 합이다. items는 새것부터 limit개(기본 20·최대 50) — userId는 유예가 끝나 계정이 익명화되면
비고, restoredAt은 유예 안에 복구했을 때만 있다. <b>사용자가 쓴 글은 싣지 않는다</b> — hasDetail은 OTHER에 글을 적었는지만
말하고, 글은 GET /admin/v1/withdrawal-feedback/{id}로 읽는다. nextCursor를 다음 요청의 cursor로 넘기고, 마지막 페이지면
비어 있다. 사유 없이 탈퇴한 사람(1.11.0 앱)은 줄이 없다. VIEWER 이상, 감사 로그를 남기지 않는다.

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "counts": [
    {
      "count": "...",
      "reason": "..."
    }
  ],
  "items": [
    {
      "daysSinceSignup": "...",
      "hasDetail": "...",
      "id": "...",
      "reason": "...",
      "restoredAt": "...",
      "userId": "...",
      "withdrawnAt": "..."
    }
  ],
  "nextCursor": "string",
  "total": "integer(int64)"
}
```
응답 400 (from이 to보다 늦거나 기간이 92일을 넘는다, limit이 1보다 작다):
```json
{
  "counts": [
    {
      "count": "...",
      "reason": "..."
    }
  ],
  "items": [
    {
      "daysSinceSignup": "...",
      "hasDetail": "...",
      "id": "...",
      "reason": "...",
      "restoredAt": "...",
      "userId": "...",
      "withdrawnAt": "..."
    }
  ],
  "nextCursor": "string",
  "total": "integer(int64)"
}
```

## GET /admin/v1/withdrawal-feedback/{id}
탈퇴 사유 상세
인증: 필요 (Bearer)

한 줄과 "기타"에 적은 글(detail, 없으면 비어 있다). VIEWER 이상, 열 때마다 감사 로그(VIEW_WITHDRAWAL_FEEDBACK, 대상 withdrawal_feedback)를 남긴다 — 사용자가 쓴 글을 읽는 유일한 자리다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "daysSinceSignup": "integer(int32)",
  "detail": "string",
  "id": "string(uuid)",
  "reason": "string",
  "restoredAt": "string(date-time)",
  "userId": "string(uuid)",
  "withdrawnAt": "string(date-time)"
}
```
응답 404 (그런 탈퇴 사유가 없다):
```json
{
  "daysSinceSignup": "integer(int32)",
  "detail": "string",
  "id": "string(uuid)",
  "reason": "string",
  "restoredAt": "string(date-time)",
  "userId": "string(uuid)",
  "withdrawnAt": "string(date-time)"
}
```

## GET /v1/ai-actions
AI가 확인을 기다리는 일
인증: 필요 (Bearer)

AI 대화에서 AI가 남긴 확인 카드 중 **기다리는 것**, 남긴 차례. 모임 만들기·고치기, 초대 링크, 가입 받기·거절,
멤버 내보내기, 모임 지우기, 일정 조율처럼 되돌리기 어렵거나 남에게 닿는 일은 AI가 바로 하지 않고 이 카드를 남긴다.
남긴 지 24시간이 지난 카드는 빠진다. 대화 턴의 `actions`에도 같은 카드가 상태를 가리지 않고 실린다.
자동 모드에서 AI가 바로 한 일(`autoApplied` 참, 처음부터 `DONE`)은 기다리는 것이 아니라 여기 없고 대화 턴의 `actions`에만
있다.

응답 200 (조회 성공):
```json
[
  {
    "autoApplied": "boolean",
    "closedMessage": "string",
    "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
    "createdAt": "string(date-time)",
    "details": "JsonNode",
    "expiresAt": "string(date-time)",
    "id": "string(uuid)",
    "kind": "string",
    "requestId": "string(uuid)",
    "result": "JsonNode",
    "status": "PENDING | RUNNING | DONE | DECLINED",
    "summary": "string",
    "undoable": "boolean",
    "undoableUntil": "string(date-time)",
    "undoneAt": "string(date-time)"
  }
]
```

## POST /v1/ai-actions/{id}/confirm
확인 카드 실행
인증: 필요 (Bearer)

누른 사람의 권한으로 **그때 다시 검사하고** 실행한다 — 앱의 같은 화면(모임 만들기, 가입 신청 받기 등)과 같은
규칙과 오류 코드다(예: 모임장이 아니면 403 `TEAM_OWNER_ONLY`, 앞으로 일정이 있으면 409, 금칙어면 422
`CONTENT_NOT_ALLOWED`). 규칙에 걸리면 아무것도 바뀌지 않고 카드는 다시 기다림(`PENDING`)이다 — 고쳐 다시
누르거나 거절한다. 두 기기에서 함께 눌러도 한 번만 실행된다.

**다시 눌러도 될 수 없는 까닭**(끝난·없어진 모임, 꽉 찬 모임, 마감·확정된 조율, 없어진 일정·메모, 이미 정해진 가입
신청)으로 막히면 서버가 카드를 닫는다 — 오류는 그대로 돌려주고(그 일의 상태 코드·`message`), 카드는 `DECLINED` +
`closedReason` `CANNOT_SUCCEED` + `closedMessage`(같은 한 줄)다. 실행하면 같은 종류·같은 대상의 다른 기다리는 카드도
닫힌다(`SIBLING_DONE`). AI가 같은 대상의 새 카드를 내면 앞 카드가 닫힌다(`SUPERSEDED`, 그 턴의 `closedActions`).

본문은 카드에서 사람이 채운 값이다. 채울 것이 없는 카드는 본문 없이 부른다.
- `time_poll`: `{"myAnswer": {"none": false, "slotStarts": [...], "days": [...]}}` — 일정 조율 만들기의 `myAnswer`와
  같은 모양. 카드의 `details.myAnswer`가 비어 있으면(말에 내 시간이 없었다) 칠해서 보내야 한다(없으면 400
  `TIME_POLL_CREATOR_ANSWER_REQUIRED`). 보내면 카드의 값보다 앞선다
- `settings`(설정 바꾸기): 본문 없음. `details.device`의 기기 설정은 앱이 그 폰에서 **먼저** 바꾸고 확인을 보낸다 —
  서버는 기기 몫을 모르고 카드를 끝냄으로만 남긴다. 계정 몫(`details.account`)은 서버가 설정 화면과 같은 처리로
  바꾸고(이미 쓰는 이름 409·금칙어 422 `CONTENT_NOT_ALLOWED` 등 설정 화면과 같다), `result.accountChanged`가
  거짓이면 그사이 이미 같은 값이었다. 바꾼 뒤 알림·Omni 일정 변환·시간대·프로필 화면은 다시 읽는다
- `shift_plan`(Omni 개인 근무 넣기, 근무 종류 하나에 카드 한 장): 본문 없음이면 카드의 날 그대로 넣는다. [수정하기]로 고친 날은
  `{"days": [{"date", "shiftTypeId", "start"?, "end"?}], "title"?}`(근무 넣기 끝점의 `days`와 같은 모양)로 보낸다 — 서버가
  근무 넣기와 같은 규칙(최대 `limits.maxShiftDaysPerBatch`개 400 `SHIFT_BATCH_LIMIT`·내 근무 종류·시간대)으로 다시 센다.
  그사이 넣은 같은 날 같은 시간대는 `ALREADY_EXISTS`, 지운 시간대의 날은 `SHIFT_TYPE_GONE`으로 빼고 나머지를 넣는다.
  `result` = `{created, createdIds, skipped: [{date, code, reason}], edited, message}`(message 예 "근무 7개를 추가했어요.
  이미 있는 근무 2개는 제외했어요."). [수정하기] 화면에서 근무 넣기 끝점으로 직접 저장했으면 `done-in-app`으로 닫는다.
  `details`: `categoryId`·`categoryName`·`title`·`from`·`to`·`period`("11월 2일~30일")·`days[{date, shiftTypeId, code,
  name, start, end, endsNextDay, color}]`·`summary{total, days, byCode, line}`(line 예 "근무 9회 · 데이 3회 · 나이트 4회")·
  `excluded{existing, unknownShifts}`·`notices[]`(예 "이미 있는 근무 2개는 제외했어요.")·`more{leftOut, madeUntil}`?·`open`·`edit`
  (`{screen: "shift_batch", categoryId, month, prefill: {title, days}}`). 바로 넣은 카드의 되돌리기는 만든 근무만 삭제한다
- `shift_types`(근무 시간대 저장, 늘 카드): 본문 없음. 누를 때의 목록에 얹어 저장한다(같은 약칭은 그 시간대를 고친다) —
  근무 시간대 저장과 같은 오류(400 `SHIFT_TYPE_INVALID`·`SHIFT_TYPE_LIMIT`). `details`: `categoryId`·`categoryName`·
  `types[{name, code, start, end, breakMinutes, updates, endsNextDay, label}]`·`open`·`edit`(`{screen: "shift_types",
  categoryId, prefill: {types}}`)
- `shift_overtime`(Omni 연장 남기기): 본문 없음이면 카드의 값. 카드에서 고쳤으면 `{"minutes", "side"?, "note"?}`. 연장
  입력 창과 같은 규칙(1~720분 400 `SHIFT_OVERTIME_INVALID`, 개인 근무는 주인·모임 근무는 배정된 본인만 404)이고, 카드를 만든
  뒤 그 근무의 연장이 바뀌었으면 덮지 않고 409 `SHIFT_OVERTIME_PLAN_CHANGED`다. `details`: `scheduleId`·`date`·`kind`
  (`PERSONAL`|`TEAM`)·`categoryName` 또는 `teamId`·`teamName`·`shiftName`·`shiftCode`·`start`·`end`·`minutes`·`label`
  ("연장 2시간 15분")·`side`·`note`?·`before`(이미 있던 연장 `{minutes, side, planned, label}` 또는 null — 있으면 `question`
  "연장 예정 2시간 → 2시간 15분으로 변경할까요?")·`open`(`schedule_detail`)·`edit`(`{screen: "shift_overtime", scheduleId,
  prefill: {minutes, side, note?}}`). 바로 남긴 카드의 되돌리기는 그 연장을 지운다(그사이 고쳤으면 409 `NOT_UNDOABLE`)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
"JsonNode"
```

응답 200 (실행했다. `result`에 돌려준 것):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 404 (없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 409 (이미 확인·거절했거나 실행 중인 카드 (code AI_ACTION_DECIDED) · 그 밖은 그 일의 오류 코드):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```

## POST /v1/ai-actions/{id}/decline
확인 카드 거절
인증: 필요 (Bearer)

실행하지 않고 닫는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 닫았다
응답 404: 없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)
응답 409: 이미 확인·거절한 카드 (code AI_ACTION_DECIDED)

## POST /v1/ai-actions/{id}/done-in-app
확인 카드를 앱 화면에서 한 것으로 닫기
인증: 필요 (Bearer)

카드의 [수정하기]로 연 앱 화면에서 사람이 저장했을 때 부른다 — 거절(`decline`) 대신. 카드는 `DECLINED` +
`closedReason` `DONE_IN_APP`으로 닫히고, 앱은 "화면에서 저장했어요"로 그린다(다시 불러와도 같다). 그만둔 것이
아니라 한 것이라 Omni도 그렇게 읽는다.
카드의 일은 실행하지 않고 카드 말고는 아무것도 바꾸지 않는다 — 일은 앱 화면이 이미 했다. 같은 대상의 다른 카드도
닫지 않는다. 기다리는(`PENDING`) 카드만 되고, 두 기기에서 함께 불러도 한쪽만 닫는다. 본문은 없다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (닫았다. 닫은 카드(`closedReason` `DONE_IN_APP`)):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 404 (없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 409 (이미 확인·거절했거나 실행 중이거나 닫힌 카드 (code AI_ACTION_DECIDED)):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```

## POST /v1/ai-actions/{id}/undo
AI가 바로 한 일 되돌리기
인증: 필요 (Bearer)

자동 모드에서 AI가 카드를 기다리지 않고 바로 한 일(`autoApplied` 참)을 되돌린다 — 응답의 `undoable`이 참인
카드만 된다. 되돌리는 처리는 앱의 같은 화면과 같다: 완료 체크 ↔ 체크 풀기, 지운 일정 되살리기 → 다시 지우기,
일정 조율 답 → 앞의 답(처음 답이었으면 답을 거둔다), 새 모임 → 지우기(7일 삭제 대기, 그사이 멤버가 들었거나 가입
신청이 왔으면 안 된다). 메모 지우기·취소 제안 되돌리기는 되돌리는 길이 없어 `undoable`이 거짓이다.
기한은 `undoableUntil`(한 때 + 7일, `interpretation.undo-window`)이다. 두 기기에서 함께 눌러도 한 번만 된다.
규칙에 걸리면(그사이 마감된 조율 409 등 그 일의 오류) 아무것도 바뀌지 않고 다시 누를 수 있다. 본문은 없다.

AI가 바로 반영한 **일정 제안**(새 일정·바꾸기·지우기)은 이 카드가 아니라 제안이다 — 지운 일정의 되돌리기는
`POST /v1/schedule-proposals/{id}/undo`다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (되돌렸다. `undoneAt`이 차고 `undoable`은 거짓):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 404 (없거나 남의 것 (code AI_ACTION_NOT_FOUND)):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```
응답 409 (바로 한 일이 아니거나 되돌리는 길이 없거나 그사이 남에게 닿게 됨 (code NOT_UNDOABLE) · 기한 지남 (code UNDO_EXPIRED) · 이미 되돌림 (code ALREADY_REVERTED) · 그 밖은 그 일의 오류 코드):
```json
{
  "autoApplied": "boolean",
  "closedMessage": "string",
  "closedReason": "SUPERSEDED | SIBLING_DONE | CANNOT_SUCCEED | DISMISSED | DONE_IN_APP",
  "createdAt": "string(date-time)",
  "details": "JsonNode",
  "expiresAt": "string(date-time)",
  "id": "string(uuid)",
  "kind": "string",
  "requestId": "string(uuid)",
  "result": "JsonNode",
  "status": "PENDING | RUNNING | DONE | DECLINED",
  "summary": "string",
  "undoable": "boolean",
  "undoableUntil": "string(date-time)",
  "undoneAt": "string(date-time)"
}
```

## GET /v1/ai-conversation
AI 대화 (최근 30일, 커서 페이지)
인증: 필요 (Bearer)

AI 대화를 **새 턴부터** 한 페이지 10턴씩 돌려준다. 대화 표는 따로 없고 **요청 하나가 한 턴**이다.

**범위와 페이지** (2026-10-28)
- 사용자 시간대(`timezone`)로 **30일 전 0시부터** 지금까지의 턴이다. 그보다 오래된 턴은 대화에서 빠진다(요청 기록
  `GET /v1/interpretation-jobs`에는 남는다).
- **커서 페이지다.** 첫 요청은 `cursor` 없이 — 가장 새 10턴과 `nextCursor`가 온다. 위로 올리면 받은 `nextCursor`를
  그대로 `cursor`로 보내 그 바로 앞의 10턴을 받는다. 커서는 마지막 턴의 id(UUIDv7)라 사이에 새 턴이 생겨도
  겹치거나 빠지지 않는다. 30일 끝에 닿으면 `hasNext` false, `nextCursor` null이다. 우리가 만든 커서가 아니면 400이다.

**턴이 되는 요청**: AI 화면에서 보낸 글·사진·음성·함께 고른 메모(기다리는 묶음 `WAITING`과 한도로 붙잡힌
`HELD`도 든다), 일정 화면의 ✦ 분석(`POST /v1/schedules/{id}/analysis`), **공유하기**(`source.kind` SHARE).
**턴이 아닌 요청**: 다시 보내기(원본 턴이 대화에 있다).

- `source`: 턴이 어디서 왔는지 `{kind, teamId, teamName, providerKey, roomName}` — `kind`는 APP·SHARE·ROOM이고
  모임·방 칸은 ROOM 턴에만 있다. 앱은 SHARE를 "📎 공유한 글"로 줄여 그린다

한 턴에는 보낸 말(`messages`, 보낸 차례)과 그 답이 있다. 에이전트가 쓴 말 답은 `answer`에 싣는다. 말 답이 없는
턴(말 없이 끝난 턴·옛 턴)의 문장은 앱이 `status`·`failureReason`·말 수·제안 수·`truncated`로 만든다.

- `status`: WAITING · PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED · HELD
- `failureReason`: 제안 없이 끝난 이유(NO_SCHEDULE · FAILED일 때). 그 밖에는 null. 이어 찾은 턴에서 사진을 다시 볼 수
  없었으면 PHOTO_UNAVAILABLE
- `resetsAt`: 한도가 다시 차는 때. `HELD`일 때만 있고 보관함 목록(`GET /v1/schedule-interpretations/held`)의 값과 같다
- `analysis`: ✦ AI 분석 턴에만 있다. `title`은 그 일정의 **지금** 제목이고 부른 사람이 보는 모습이다(함께 편집하는
  사람도 같다). 일정이 지워졌거나 이제 볼 수 없으면 `title`이 null이다
- `truncated`: 답이 찾은 것이 내민 제안보다 많았다
- `proposals`: 이 요청이 낳은 제안 **전부**다. 상태를 가리지 않는다(확인 대기·수락·거절·밀려난 것 모두) —
  모양은 `GET /v1/interpretation-jobs/{id}/proposals`와 같다. 앞 턴의 대기 중인 새 일정을 고쳐 말하면("아니
  4시로") 고친 제안은 새 턴의 것이고, 앞 턴의 옛 제안은 `status` CORRECTED에 `correctedById`로 그것을 가리킨다 —
  "고쳐졌어요"로 접는다
- `view`: 달력에 물은 말("10월 6일 일정 뭐 있어?", "이번 주 남은 할 일", "다음 치과 언제야?")의 답. 묻지 않은
  턴에는 null이다. 아래에 따로 적는다
- `dismissed`: 이 턴이 닫은 앞 턴의 **대기 중인 새 일정 카드** `[{proposalId, title}]`. 없으면 빈 배열이다.
  "그거 넣지 마"·"치과는 취소"가 앞 턴 번호로 아직 넣지 않은 카드를 가리키면, 사용자가 그 카드의 "무시"를 누른
  것과 같게 **묻지 않고 바로** 닫는다 — 앞 턴의 그 제안은 `status` REJECTED로 그대로 남고, 이 턴에 "‘치과’를
  넣지 않았어요"를 그린다(`title`은 닫은 초안의 제목, 없으면 null). 닫기만 한 턴도 `status`가 DONE이고
  `proposals`·`view`가 비어 있다 — NO_SCHEDULE이 아니다. 닫기와 추가·변경을 섞어 말하면 함께 든다.
  그사이 그 카드를 수락했으면 닫지 않고 만들어진 일정의 취소 제안(확인 대기)을 내고, 이미 무시·고쳐진 카드면
  번호를 버리고 이름·때로 찾는다. 닫을 카드가 그사이 정해져 아무것도 하지 않았으면 NO_SCHEDULE(NOTHING_TO_CHANGE)이다.
  닫기만 한 턴은 결과 푸시를 보내지 않는다(대화 안에서 사용자가 한 일이다)
- `actions`: AI가 이 턴에 남긴 **확인 카드**(모임 만들기·고치기, 초대 링크, 가입 받기·거절, 멤버 내보내기, 모임
  지우기). 상태를 가리지 않는다. 사용자가 누르기 전에는 아무 일도 일어나지 않았다 — 실행·거절은
  `POST /v1/ai-actions/{id}/confirm`·`/decline`, [수정하기] 화면에서 저장했으면 `/done-in-app`. 없으면 빈 배열이다. 서버가 닫은 카드는 `DECLINED`에
  `closedReason`(`SUPERSEDED`·`SIBLING_DONE`·`CANNOT_SUCCEED`·`DISMISSED`·`DONE_IN_APP`)·`closedMessage`가 붙는다
- `closedActions`: 이 턴이 같은 대상의 새 카드를 내거나 말로("그거 하지 마") 닫은 **앞 턴의 확인 카드** `[{actionId, kind, summary}]` —
  "앞 카드를 닫았어요"를 그린다. 없으면 빈 배열이다
- `canContinue`(2026-11-02): [남은 일정 찾기]를 그릴지 — 사진이 붙은 이 요청에서 한 응답의 상한(15)을 넘어 남은 일정이
  있고, 정상으로 끝났고(DONE), 아직 아무 요청도 이 턴을 이어 찾지 않았다(실패로 끝난 이어 찾기는 세지 않는다). 지난
  턴이어도 참일 수 있다. 누르면 `POST /v1/schedule-interpretations`에 `continueFrom`(이 `requestId`)만 싣는다. 방 턴은 늘 false
- `continuesRequestId`: 이 턴이 [남은 일정 찾기]로 이어 찾은 앞 요청. 그 밖에는 null — 보낸 말풍선은 사진 수 + "남은 일정
  찾기"로, 제안 없이 끝났으면 "사진에서 더 찾지 못했어요."로 그린다. 받은 뒤 사진이 지워졌으면 NO_SCHEDULE에
  `failureReason` PHOTO_UNAVAILABLE이다

**달력에 물은 말의 답(`view`)**. AI는 물은 말을 **찾기 조건**으로만 옮기고, 일정은 서버가 달력에서 찾는다.
문장("10월 6일(월) 일정은 3개예요", "비어 있어요")은 앱이 이 값으로 쓴다. 보기도 AI 사용 한 번이다(요청의 한도
그대로, 더 깎지 않는다). 보기만 물은 턴은 맞은 일정이 없어도 `status`가 DONE이고 `proposals`가 비어 있다 —
NO_SCHEDULE이 아니다. 보기와 추가·변경을 섞어 말하면 한 턴에 `view`와 `proposals`가 함께 있다.
- `from`·`to`: 서버가 **실제로 찾은** 기간. 사용자 시간대의 날짜이고 반열린 구간 [from, to)다(하루면 to는 다음 날).
  기간을 말하지 않았으면 오늘 하루, 최대 366일이다. 앱의 "N개 더 보기"는 AI를 다시 부르지 않고
  `GET /v1/ai-conversation/{requestId}/view/items`로 연다 — 서버가 이 기간과 아래 조건을 다시 적용한다
- `kinds`: 거른 성격(PLAIN · TODO · CHALLENGE · ANNIVERSARY · ITINERARY). 빈 배열이면 전부이고 종류 없는 일정도 든다.
  성격은 보는 사람이 보는 종류의 것이다 — 내 일정은 내 종류, 함께하는 일정은 소유자 종류
- `query`: 제목에 든 말(대소문자를 가리지 않는 부분 일치). 없으면 null
- `status`: OPEN(남은 것) · DONE(끝낸 것) · null. 값이 있으면 체크가 붙는 성격(TODO · CHALLENGE)만 든다
- `next`: "다음 ~ 언제야" — 지금부터 366일 안에서 처음 맞는 회차 하나다(지금 진행 중인 회차도 든다). `total`은 1이나 0
- `total`: 맞은 회차 전부의 수. `items`보다 많으면 "N개 더 보기"
- `items`: 앞의 **5개**, 회차 시작 순. 내 일정과 함께하는 일정(보기만 하는 자리도)이 들고, 반복 일정은 회차마다
  한 줄이다 — 달력과 같다. 값은 **지금** 값이다(부른 사람이 보는 모습, 옮긴 회차는 옮긴 시각, 이 회차만 바꾼
  이름). `number`는 답을 낸 때의 차례(1부터)이고 **줄의 일정이 지워지거나 이제 볼 수 없거나 그 회차가 지워지면
  그 줄만 빠지고 남은 줄의 번호는 그대로다** — "2번 4시로"가 계속 같은 일정을 가리킨다.
  `occurrenceDate`는 회차가 여럿인 일정(반복·며칠째 기념일)의 **원래 날짜**(완료·편집의 키)이고 그 밖에는 null.
  `endAt`은 끝이 없는 일정이면 null. `categoryKind`는 보는 사람이 보는 성격(없으면 null).
  `done`은 TODO · CHALLENGE에서만 true/false(달력의 체크와 같은 완료 기록)이고 그 밖에는 null

한 페이지는 10턴이다. `nextCursor`를 `cursor`로 넘겨 더 오래된 턴을 받는다. 총 개수는 세지 않는다.

파라미터:
- `cursor` (query, 선택): string

응답 200 (조회 성공. 지금의 대화에 턴이 없으면 빈 content):
```json
{
  "content": [
    {
      "actions": "...",
      "analysis": "...",
      "answer": "...",
      "canContinue": "...",
      "closedActions": "...",
      "continuesRequestId": "...",
      "dismissed": "...",
      "failureReason": "...",
      "messages": "...",
      "proposals": "...",
      "requestId": "...",
      "resetsAt": "...",
      "resolvedBy": "...",
      "source": "...",
      "status": "...",
      "truncated": "...",
      "view": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (우리가 만든 형식이 아닌 커서):
```json
{
  "content": [
    {
      "actions": "...",
      "analysis": "...",
      "answer": "...",
      "canContinue": "...",
      "closedActions": "...",
      "continuesRequestId": "...",
      "dismissed": "...",
      "failureReason": "...",
      "messages": "...",
      "proposals": "...",
      "requestId": "...",
      "resetsAt": "...",
      "resolvedBy": "...",
      "source": "...",
      "status": "...",
      "truncated": "...",
      "view": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /v1/ai-conversation/{requestId}/view/items
보기 답의 "N개 더 보기"
인증: 필요 (Bearer)

달력에 물은 말의 답(`view`)이 찾은 조건 — 기간·성격·이름·해냈는지 — 을 **서버가 다시 적용해** 맞은 회차 전부를
시각 순으로 20개씩 준다. AI를 부르지 않는다. 앱의 "N개 더 보기"는 언제나 이것을 연다 — 달력 목록 API는 기간만 받아
대화의 목록과 어긋나고 받는 기간의 상한도 다르다.

- 값은 **지금** 값이다. 답을 낸 뒤 넣거나 지운 일정도 반영된다. 그래서 첫 줄들이 대화의 `items`와 다를 수 있다
- **번호(`number`)는 없다.** 번호는 대화에 보인 앞의 5줄에만 있다("2번 4시로")
- "다음 ~ 언제야"(`next`)의 답이면 지금부터 처음 맞는 하나다
- 줄의 칸은 대화의 `view.items`와 같다(번호만 빠진다)

`nextCursor`를 `cursor`로 넘겨 다음 20개를 받는다. 조건을 매번 다시 적용하므로 그 사이 일정이 바뀌면 줄이 한두 칸
밀릴 수 있다.

파라미터:
- `requestId` (path, 필수): string(uuid)
- `cursor` (query, 선택): string

응답 200 (조회 성공. 맞은 것이 없으면 빈 content):
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryKind": "...",
      "done": "...",
      "endAt": "...",
      "occurrenceDate": "...",
      "recurring": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (우리가 만든 형식이 아닌 커서):
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryKind": "...",
      "done": "...",
      "endAt": "...",
      "occurrenceDate": "...",
      "recurring": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 404 (내 요청이 아니거나, 달력에 물은 답이 없는 요청):
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryKind": "...",
      "done": "...",
      "endAt": "...",
      "occurrenceDate": "...",
      "recurring": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /v1/app-versions/{platform}
앱 버전 정책
인증: 불필요 (공개)

minimumVersion보다 낮은 앱은 업데이트 화면으로 막고, latestVersion보다 낮은 앱은 새 버전이 있다고 한 번 알린다. 버전은 1.6 또는 1.6.1 꼴이고 빈 자리는 0으로 읽는다. 로그인 전에도 부른다.

파라미터:
- `platform` (path, 필수): string

응답 200 (정책):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string"
}
```
응답 404 (정책이 없는 플랫폼):
```json
{
  "latestVersion": "string",
  "minimumVersion": "string"
}
```

## POST /v1/assets/upload-url
업로드용 presigned URL 발급
인증: 필요 (Bearer)

타입·MIME 타입·크기를 검증하고 S3에 직접 PUT할 수 있는 presigned URL을 발급한다. IMAGE는 비공개 버킷({userId}/…)에, PROFILE_PHOTO는 공개 버킷(public/{userId}/…)에 놓인다 — 프로필 사진은 PROFILE_PHOTO로 올린다(PUT /v1/me/profile-photo는 그 objectKey만 받는다).

요청 본문:
```json
{
  "mimeType": "string",
  "sizeBytes": "integer(int64)",
  "type": "IMAGE | PROFILE_PHOTO | DOCUMENT"
}
```

응답 201 (발급 성공):
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "objectKey": "string",
  "uploadUrl": "string(uri)"
}
```
응답 400 (지원하지 않는 MIME 타입이거나 크기가 허용 범위를 벗어남):
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "objectKey": "string",
  "uploadUrl": "string(uri)"
}
```

## POST /v1/assets/{id}/complete
업로드 완료 처리
인증: 필요 (Bearer)

클라이언트가 presigned URL로 업로드를 마친 뒤 호출한다. 자산 상태를 완료로 바꾸고 공개 URL을 돌려준다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (완료 처리 성공):
```json
{
  "assetId": "string(uuid)",
  "status": "PENDING | UPLOADED",
  "url": "string(uri)"
}
```
응답 404 (다른 사용자의 자산이거나 존재하지 않음):
```json
{
  "assetId": "string(uuid)",
  "status": "PENDING | UPLOADED",
  "url": "string(uri)"
}
```

## GET /v1/assets/{id}/read-url
읽기용 presigned URL 발급
인증: 필요 (Bearer)

업로드한 자산을 내려받을 수 있는 서명 주소를 만료 시각과 함께 돌려준다. AI가 사진에서 만든 일정의 원본 보기가 이 주소로 그려진다.

같은 자산을 다시 물으면 캐시된 창 안에서는 같은 주소가 나온다. 주소가 매번 달라지면 앱의 이미지 캐시가 매번 빗나가기 때문이다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (발급 성공):
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "url": "string(uri)"
}
```
응답 404 (다른 사용자의 자산이거나 존재하지 않음):
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "url": "string(uri)"
}
```

## POST /v1/auth/refresh
토큰 재발급
인증: 불필요 (공개)

리프레시 토큰을 회전시켜 새 액세스·리프레시 토큰 쌍을 발급한다.

요청 본문:
```json
{
  "refreshToken": "string"
}
```

응답 200 (재발급 성공):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401 (리프레시 토큰이 없거나 이미 사용되어 세션이 폐기됨, 또는 탈퇴한 계정):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```

## POST /v1/auth/restore
탈퇴 계정 복구
인증: 불필요 (공개)

로그인이 돌려준 복구 토큰으로 탈퇴 후 30일 유예 중인 계정을 되살리고 토큰 쌍을 발급한다. 연동은 탈퇴 때 끊겼으므로 다시 연결해야 한다.

요청 본문:
```json
{
  "restoreToken": "string"
}
```

응답 200 (복구 성공):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401 (복구 토큰이 유효하지 않거나 유예 기간이 끝남):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```

## POST /v1/auth/sign-in
소셜 로그인
인증: 불필요 (공개)

기존 회원이면 토큰을, 계정이 없으면 가입 토큰을, 탈퇴 후 30일 유예 중인 계정이면 복구 토큰과 복구 기한을 돌려준다. 모두 200이고 result 필드로 구분한다. 유예 중인 소셜 계정으로는 새로 가입할 수 없다.

요청 본문:
```json
{
  "idToken": "string",
  "provider": "GOOGLE | APPLE | KAKAO"
}
```

응답 200 (로그인 성공(SIGNED_IN), 가입 필요(SIGNUP_REQUIRED), 복구 가능(RESTORE_AVAILABLE)):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "restorableUntil": "string(date-time)",
  "restoreToken": "string",
  "result": "SIGNED_IN | SIGNUP_REQUIRED | RESTORE_AVAILABLE",
  "signupToken": "string",
  "tokenType": "string"
}
```
응답 401 (id_token 검증 실패):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "restorableUntil": "string(date-time)",
  "restoreToken": "string",
  "result": "SIGNED_IN | SIGNUP_REQUIRED | RESTORE_AVAILABLE",
  "signupToken": "string",
  "tokenType": "string"
}
```

## POST /v1/auth/sign-out
로그아웃
인증: 불필요 (공개)

리프레시 토큰이 속한 세션 계열을 통째로 폐기한다.

요청 본문:
```json
{
  "refreshToken": "string"
}
```

응답 204: 로그아웃 성공

## POST /v1/auth/sign-up
회원가입
인증: 불필요 (공개)

가입 토큰과 프로필 정보로 계정을 만들고 토큰 쌍을 발급한다.

요청 본문:
```json
{
  "signupToken": "string",
  "timezone": "string"
}
```

응답 201 (가입 성공):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401 (가입 토큰이 유효하지 않음):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 409 (이미 같은 소셜 계정으로 가입됨):
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```

## POST /v1/billing/app-store/notifications
App Store 서버 알림
인증: 필요 (Bearer)

Apple이 보내는 App Store Server Notifications V2. 로그인 없이 받는다 — 본문이 Apple 인증서로 서명돼 있다. 갱신·만료·환불·결제 실패 유예·해지 예정이 여기로 온다. 같은 알림은 한 번만 반영한다. 앱은 이 경로를 부르지 않는다.

요청 본문:
```json
{
  "signedPayload": "string"
}
```

응답 200 (받음 — outcome: APPLIED/DUPLICATE/UNOWNED/REJECTED):
```json
{
  "outcome": "string"
}
```
응답 422 (INVALID_TRANSACTION — Apple 서명이 아니다):
```json
{
  "outcome": "string"
}
```

## POST /v1/billing/app-store/transactions
App Store 거래 등록
인증: 필요 (Bearer)

구매·복원 직후 StoreKit 2의 서명된 거래(Transaction.jwsRepresentation)를 보낸다. 서버가 Apple 서명을 검증해 받아 두고 결과 요금제를 돌려준다. 같은 거래는 여러 번 보내도 한 번만 반영된다. 앱은 이 응답을 받은 뒤에 거래를 끝낸다(finish).

요청 본문:
```json
{
  "signedTransaction": "string"
}
```

응답 200 (등록 성공 — 새 요금제):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "limits": {
    "maxCategories": "integer(int32)",
    "maxIntegrations": "integer(int32)",
    "maxInterpretationTextLength": "integer(int32)",
    "maxMembersPerTeam": "integer(int32)",
    "maxMemoLength": "integer(int32)",
    "maxMemos": "integer(int32)",
    "maxNotesLength": "integer(int32)",
    "maxRoomsPerIntegration": "integer(int32)",
    "maxRosterMemberDays": "integer(int32)",
    "maxRosterMembers": "integer(int32)",
    "maxRosterPeriodDays": "integer(int32)",
    "maxShiftDaysPerBatch": "integer(int32)",
    "maxStepsPerSchedule": "integer(int32)",
    "maxTeams": "integer(int32)",
    "monthlyInterpretations": "integer(int32)",
    "voiceCharacters": "integer(int32)",
    "voiceSeconds": "integer(int32)"
  },
  "plan": "string",
  "purchasable": "boolean",
  "source": "string"
}
```
응답 409 (OTHER_ACCOUNT — 다른 Omnime 계정이 산 것):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "limits": {
    "maxCategories": "integer(int32)",
    "maxIntegrations": "integer(int32)",
    "maxInterpretationTextLength": "integer(int32)",
    "maxMembersPerTeam": "integer(int32)",
    "maxMemoLength": "integer(int32)",
    "maxMemos": "integer(int32)",
    "maxNotesLength": "integer(int32)",
    "maxRoomsPerIntegration": "integer(int32)",
    "maxRosterMemberDays": "integer(int32)",
    "maxRosterMembers": "integer(int32)",
    "maxRosterPeriodDays": "integer(int32)",
    "maxShiftDaysPerBatch": "integer(int32)",
    "maxStepsPerSchedule": "integer(int32)",
    "maxTeams": "integer(int32)",
    "monthlyInterpretations": "integer(int32)",
    "voiceCharacters": "integer(int32)",
    "voiceSeconds": "integer(int32)"
  },
  "plan": "string",
  "purchasable": "boolean",
  "source": "string"
}
```
응답 422 (INVALID_TRANSACTION(서명·앱이 맞지 않음) / FAMILY_SHARED(가족 공유) / UNKNOWN_PRODUCT(파는 상품 아님)):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "limits": {
    "maxCategories": "integer(int32)",
    "maxIntegrations": "integer(int32)",
    "maxInterpretationTextLength": "integer(int32)",
    "maxMembersPerTeam": "integer(int32)",
    "maxMemoLength": "integer(int32)",
    "maxMemos": "integer(int32)",
    "maxNotesLength": "integer(int32)",
    "maxRoomsPerIntegration": "integer(int32)",
    "maxRosterMemberDays": "integer(int32)",
    "maxRosterMembers": "integer(int32)",
    "maxRosterPeriodDays": "integer(int32)",
    "maxShiftDaysPerBatch": "integer(int32)",
    "maxStepsPerSchedule": "integer(int32)",
    "maxTeams": "integer(int32)",
    "monthlyInterpretations": "integer(int32)",
    "voiceCharacters": "integer(int32)",
    "voiceSeconds": "integer(int32)"
  },
  "plan": "string",
  "purchasable": "boolean",
  "source": "string"
}
```

## GET /v1/billing/products
파는 상품
인증: 필요 (Bearer)

상품 ID와 각각이 켜 주는 것(PLUS/AD_FREE). 가격은 없다 — 앱이 StoreKit에서 받는다. 비어 있으면 파는 것이 없다.

응답 200 (조회 성공):
```json
{
  "products": [
    {
      "grants": "...",
      "productId": "..."
    }
  ]
}
```

## GET /v1/calendar-sync/accounts/{providerKey}
가져오기 계정 조회
인증: 필요 (Bearer)

설정 화면이 연결 상태를 그릴 때 부른다. 외부를 부르지 않는다. status가 NEEDS_RECONNECT면 네이버가 자격을 거절한 것이라 다시 연결해야 한다. lastSyncedAt이 비어 있으면 아직 한 번도 가져오지 못했다.

파라미터:
- `providerKey` (path, 필수): string

응답 200 (조회 성공):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 404 (연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```

## PUT /v1/calendar-sync/accounts/{providerKey}
가져오기 계정 연결
인증: 필요 (Bearer)

아이디와 애플리케이션 비밀번호로 연결하고 곧바로 한 번 가져온다. 이미 연결돼 있으면 자격을 갈아 끼운다(재연결). 가져온 일정은 readOnly이고 응답의 source는 IMPORTED(저장된 출처는 CALENDAR), sourcePlatform은 제공자 키, sourceChannelName은 캘린더 이름이다 — 둘 다 캘린더 이음에서 읽는다. 첫 가져오기가 네이버에 닿지 못해도 연결은 성공이다.

파라미터:
- `providerKey` (path, 필수): string

요청 본문:
```json
{
  "password": "string",
  "username": "string"
}
```

응답 200 (연결 성공):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 400 (서버가 가져오지 않는 제공자이거나 본문이 잘못됨):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 422 (네이버가 자격을 거절함 (code CALENDAR_CREDENTIALS_REJECTED — 로그인 비밀번호를 넣은 경우가 흔하다) 또는 로그인은 됐지만 예약 캘린더가 없음 (code IMPORT_CALENDAR_NOT_FOUND)):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 502 (네이버에 닿지 못함 (code CALENDAR_UNAVAILABLE). 저장하지 않았다):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```

## DELETE /v1/calendar-sync/accounts/{providerKey}
가져오기 계정 연결 해제
인증: 필요 (Bearer)

가져온 일정, 대응표, 저장한 비밀번호를 함께 지운다. 네이버의 예약은 건드리지 않는다.

파라미터:
- `providerKey` (path, 필수): string

응답 204: 해제 성공
응답 404: 연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)

## POST /v1/calendar-sync/accounts/{providerKey}/sync
지금 가져오기
인증: 필요 (Bearer)

원본에 바로 맞춘다. 1분 안에 이미 맞췄으면 네이버를 다시 부르지 않고 지금 상태를 돌려준다. 자격이 거절되면 오류가 아니라 status NEEDS_RECONNECT로 돌려준다.

파라미터:
- `providerKey` (path, 필수): string

응답 200 (맞춘 뒤의 상태):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 404 (연결한 계정이 없음 (code CALENDAR_ACCOUNT_NOT_FOUND)):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```
응답 502 (네이버에 닿지 못함 (code CALENDAR_UNAVAILABLE)):
```json
{
  "calendarName": "string",
  "connectedAt": "string(date-time)",
  "lastSyncedAt": "string(date-time)",
  "providerKey": "string",
  "status": "string",
  "username": "string"
}
```

## GET /v1/calendar-sync/identity
캘린더 동기화 식별자
인증: 필요 (Bearer)

기기 캘린더에 남긴 미러가 이 계정의 것임을 표시할 때 쓰는 계정별 비밀값. 앱은 미러의 표시를 이 값으로 서명하고(HMAC-SHA256), 다시 읽을 때 서명이 맞는 것만 자기 것으로 본다. 기기 캘린더는 공용 자원이라 한 기기를 여러 계정이 거쳐 갈 수 있고, 서명이 없으면 나중 계정이 앞 계정의 미러를 자기 것으로 읽어 다시 가져오거나 지운다. 처음 부르면 만들어 주고 그다음부터는 같은 값이다 — 값이 바뀌면 이미 남긴 미러를 알아보지 못해 같은 일정이 두 벌이 된다. 그래서 기기가 만들지 않고 서버가 갖는다: 새 기기에서도 iCloud에 남아 있는 자기 미러를 알아봐야 한다. calendarLabel은 기기 캘린더 이름 'Omnime · <표시>'에 붙는 이 계정의 표시(대문자 16진수 6자리)로, 비밀값에서 만들어 같은 계정이면 늘 같다. 앱은 이 계정의 미러를 그 캘린더에만 쓰고, 이름이 'Omnime · '로 시작하지만 표시가 다른 캘린더는 다른 계정 것으로 보고 읽지 않는다. previousLabels는 이 계정이 예전에 쓰던 표시로 지금은 늘 빈 배열이다(계정 합치기 때 채운다) — 앱은 그 캘린더의 미러를 지금 캘린더로 옮긴다. 대상은 언제나 토큰의 주체다 — 계정을 가리키는 파라미터가 없다.

응답 200 (조회 성공. 없었으면 이번 호출이 만든 것이다):
```json
{
  "calendarLabel": "string",
  "previousLabels": [
    "string"
  ],
  "secret": "string"
}
```

## POST /v1/calendar-sync/{providerKey}/disconnect
캘린더 동기화 끄기(옮긴 일정 삭제)
인증: 필요 (Bearer)

동기화를 끄며 서버 쪽을 동기화 전으로 되돌린다. 한 트랜잭션에서 네 가지를 한다. (1) 사용자가 소유한 그 제공자 짝 일정 중 가져온 사본(pairs의 imported=true)과 importedScheduleIds에 든 것을 지운다 — 함께하는 사람이 있어도 지우고(그 사람들의 달력에서도 사라진다), 하위 작업·체크 기록·회차 예외도 함께 보이지 않는다. 목록의 id 중 이 사용자의 그 제공자 짝이 아닌 것(남의 일정·짝 없는 일정·다른 제공자)은 조용히 건너뛴다. 읽기 전용 일정(서버가 가져온 네이버 예약 등)은 지우지 않고 짝만 푼다. (2) 남은 짝 일정의 짝을 푼다(externalCalendar* 비움, 가져온 사본 표시도 풀림, version 증가). (3) 그 제공자의 서버 쪽 이음(서버가 읽는 캘린더의 것)을 지운다. (4) 끄기 세대를 1 올린다. importedScheduleIds는 끄는 기기가 옛 가져온 사본으로 가려낸 일정 id로, 최대 5000개이고 없으면 빈 배열로 읽는다. 응답의 pairedScheduleIds는 끄기 전에 그 제공자와 짝지어져 있던 일정 id 전부(지운 것과 짝만 푼 것)다 — 외부 캘린더에 남은 표식이 이 계정의 것인지 가르는 데 쓴다. 외부 캘린더 쪽 사본은 기기가 이 호출이 성공한 뒤에 지운다.

파라미터:
- `providerKey` (path, 필수): string

요청 본문:
```json
{
  "importedScheduleIds": [
    "string(uuid)"
  ]
}
```

응답 200 (끄기 성공):
```json
{
  "deleted": "integer(int32)",
  "deletedShared": "integer(int32)",
  "generation": "integer(int64)",
  "pairedScheduleIds": [
    "string(uuid)"
  ],
  "unpaired": "integer(int32)"
}
```
응답 400 (캘린더 제공자가 아니거나, importedScheduleIds가 5000개를 넘거나 id 형식이 잘못됐다):
```json
{
  "deleted": "integer(int32)",
  "deletedShared": "integer(int32)",
  "generation": "integer(int64)",
  "pairedScheduleIds": [
    "string(uuid)"
  ],
  "unpaired": "integer(int32)"
}
```
응답 404 (카탈로그에 없는 providerKey):
```json
{
  "deleted": "integer(int32)",
  "deletedShared": "integer(int32)",
  "generation": "integer(int64)",
  "pairedScheduleIds": [
    "string(uuid)"
  ],
  "unpaired": "integer(int32)"
}
```

## GET /v1/calendar-sync/{providerKey}/pairs
캘린더 동기화 짝 목록
인증: 필요 (Bearer)

사용자가 소유한 일정 중 그 제공자와 짝지어진 것(externalCalendarProvider = providerKey)을 일정 id 오름차순으로 준다. 앱이 동기화를 끄기 전에 무엇을 지우고 무엇의 짝만 풀지 세는 데 쓴다. imported는 만들기 요청에 짝이 실려 만들어진 일정(외부 원본을 가져온 사본)이다 — 거짓이어도 그 표시가 생기기 전에 가져온 옛 사본일 수 있다. shared는 함께하는 사람이 한 명 이상 있는지다. 함께하는 일정(남이 소유한 것)은 들지 않는다. limit은 기본 500, 최대 1000. cursor는 앞 응답의 nextCursor를 그대로 보낸다(불투명 문자열). nextCursor가 null이면 마지막 장이다.

파라미터:
- `providerKey` (path, 필수): string
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "items": [
    {
      "externalEventId": "...",
      "imported": "...",
      "scheduleId": "...",
      "shared": "..."
    }
  ],
  "nextCursor": "string"
}
```
응답 400 (캘린더 제공자가 아니거나, limit이 1~1000 밖이거나, cursor 형식이 잘못됐다):
```json
{
  "items": [
    {
      "externalEventId": "...",
      "imported": "...",
      "scheduleId": "...",
      "shared": "..."
    }
  ],
  "nextCursor": "string"
}
```
응답 404 (카탈로그에 없는 providerKey):
```json
{
  "items": [
    {
      "externalEventId": "...",
      "imported": "...",
      "scheduleId": "...",
      "shared": "..."
    }
  ],
  "nextCursor": "string"
}
```

## GET /v1/calendar-sync/{providerKey}/state
캘린더 동기화 끄기 세대
인증: 필요 (Bearer)

그 제공자의 동기화를 몇 번 껐는지(generation)와 마지막으로 끈 서버 시각(disconnectedAt). 한 번도 끈 적 없으면 {"generation": 0, "disconnectedAt": null}이다. 기기는 켤 때의 세대를 기억하고, 대조를 시작할 때와 삭제를 외부 캘린더에 전파하기 직전에 이것과 견준다 — 커졌으면 다른 기기가 동기화를 끄고 양쪽을 정리한 것이므로 대조를 멈추고 스스로 동기화를 끈다.

파라미터:
- `providerKey` (path, 필수): string

응답 200 (조회 성공):
```json
{
  "disconnectedAt": "string(date-time)",
  "generation": "integer(int64)"
}
```
응답 400 (캘린더 제공자가 아닌 providerKey):
```json
{
  "disconnectedAt": "string(date-time)",
  "generation": "integer(int64)"
}
```
응답 404 (카탈로그에 없는 providerKey):
```json
{
  "disconnectedAt": "string(date-time)",
  "generation": "integer(int64)"
}
```

## GET /v1/categories
카테고리 목록 조회
인증: 필요 (Bearer)

사용자의 카테고리를 정렬 순서대로 돌려준다. 가입 시 만들어진 6개(성격마다 하나, 근무가 맨 끝)를 포함하며, 그것은 builtIn=true로 표시된다.
scheduleCount는 그 카테고리를 쓰는 살아 있는 일정 수다 — 한도에 막혔을 때 무엇을 지울지 정하는 값이라
0이면 지워도 잃을 것이 없다는 뜻이다.
shiftTypes는 근무 종류(type SHIFT)의 근무 시간대 목록(차례대로)이고 다른 성격은 빈 배열이다.

응답 200 (조회 성공):
```json
[
  {
    "builtIn": "boolean",
    "color": "string",
    "id": "string(uuid)",
    "name": "string",
    "scheduleCount": "integer(int64)",
    "shiftTypes": [
      "..."
    ],
    "sortOrder": "integer(int32)",
    "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
  }
]
```

## POST /v1/categories
카테고리 생성
인증: 필요 (Bearer)

카테고리를 만든다. 색은 #RRGGBB 헥스다.
type은 이 카테고리로 지정한 일정이 앱에서 어떻게 동작하는지를 정한다
(PLAIN/TODO/CHALLENGE/ANNIVERSARY/ITINERARY/SHIFT). **보내지 않으면 PLAIN이다.**
개수 상한은 요금제가 정하고(GET /v1/me/plan의 limits.maxCategories), 가입 시 만들어진 6개도 센다.

요청 본문:
```json
{
  "color": "string",
  "name": "string",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```

응답 201 (생성 성공):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 400 (색이 #RRGGBB 형식이 아님):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 409 (이름이 이미 있거나 직접 만든 카테고리 수가 요금제 상한에 닿음):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```

## GET /v1/categories/shared
공유 종류 조회
인증: 필요 (Bearer)

공유받은 일정이 달력에 보이는 색. 받은 일정의 종류는 소유자만 정하므로 받은 사람에게는 이 색 하나로 보인다.
이름("공유")과 성격은 고정이라 싣지 않는다. 바꾼 적이 없으면 #FFB937이다.
종류 목록(GET /v1/categories)에는 들지 않고 종류 수 한도에도 세지 않는다.

응답 200 (조회 성공):
```json
{
  "color": "string"
}
```

## PUT /v1/categories/shared
공유 종류 색 바꾸기
인증: 필요 (Bearer)

색만 바꾼다. #RRGGBB 헥스이고 대문자로 적는다.

요청 본문:
```json
{
  "color": "string"
}
```

응답 200 (바꾼 색):
```json
{
  "color": "string"
}
```
응답 400 (#RRGGBB가 아님):
```json
{
  "color": "string"
}
```

## POST /v1/categories/{categoryId}/shift-schedules
근무 여러 날 만들기
인증: 필요 (Bearer)

근무 종류(type SHIFT)에 근무를 여러 날 한 번에 넣는다. 날마다 개인 일정 하나이고, 고른 근무 시간대의 약칭·이름·색을
값으로 복사해 응답의 shift에 싣는다(시간대를 나중에 고쳐도 그대로). 하루 만들기도 days 하나로 부른다.
시각: start·end를 비우면 시간대의 시각, 끝이 시작보다 이르면 다음 날 끝난다. timezone으로 순간을 만든다(서머타임으로
없는 시각이면 뒤로 민다). 반복은 없다. title을 비우면 그 순간의 종류 이름이다.
같은 날 같은 시간대가 이미 있거나 요청 안에 두 번 오면 그것만 빼고 나머지를 만들고 skipped(reason ALREADY_EXISTS)로
돌려준다 — 다시 보내도 두 벌이 생기지 않는다. 다른 시간대면 같은 날 여럿이 된다. 시간이 겹치는 것은 막지 않는다.
종류·시간대·날 수가 하나라도 틀리면 아무것도 만들지 않는다. 한 트랜잭션이다.

파라미터:
- `categoryId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "days": [
    {
      "date": "...",
      "end": "...",
      "shiftTypeId": "...",
      "start": "..."
    }
  ],
  "description": "string",
  "location": "string",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "timezone": "string",
  "title": "string"
}
```

응답 201 (created(날짜·시작 차례)와 skipped):
```json
{
  "created": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ],
  "skipped": [
    {
      "code": "...",
      "date": "...",
      "reason": "...",
      "shiftTypeId": "..."
    }
  ]
}
```
응답 400 (CATEGORY_NOT_SHIFT(근무 종류가 아님) · SHIFT_TYPE_NOT_FOUND(그 종류의 시간대가 아님, details[].date) · SHIFT_BATCH_LIMIT(days가 limits.maxShiftDaysPerBatch 초과, details[0].limit) · SHIFT_TIME_INVALID(이날만 바꾼 시작=끝) · 형식 오류(days 비었음 등)):
```json
{
  "created": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ],
  "skipped": [
    {
      "code": "...",
      "date": "...",
      "reason": "...",
      "shiftTypeId": "..."
    }
  ]
}
```
응답 402 (SCHEDULE_NOTES_LIMIT — 메모가 요금제 한도를 넘음):
```json
{
  "created": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ],
  "skipped": [
    {
      "code": "...",
      "date": "...",
      "reason": "...",
      "shiftTypeId": "..."
    }
  ]
}
```
응답 404 (CATEGORY_NOT_FOUND — 내 종류가 아님):
```json
{
  "created": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ],
  "skipped": [
    {
      "code": "...",
      "date": "...",
      "reason": "...",
      "shiftTypeId": "..."
    }
  ]
}
```

## PATCH /v1/categories/{id}
카테고리 수정
인증: 필요 (Bearer)

이름·색을 바꾼다. 색은 #RRGGBB 헥스다. 보내지 않은 칸은 그대로 둔다.
**성격(type)은 실어 보내도 읽지 않는다** — 성격은 PATCH /v1/categories/{id}/type으로만 바뀐다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "color": "string",
  "name": "string"
}
```

응답 200 (수정 성공):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 400 (색이 #RRGGBB 형식이 아님):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 404 (다른 사용자의 카테고리이거나 존재하지 않음):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 409 (바꾸려는 이름이 이미 있음):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```

## DELETE /v1/categories/{id}
카테고리 삭제
인증: 필요 (Bearer)

카테고리를 지운다. 그 카테고리를 쓰던 일정은 무카테고리가 된다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 삭제 성공
응답 404: 다른 사용자의 카테고리이거나 존재하지 않음

## GET /v1/categories/{id}/shift-types
근무 시간대 목록
인증: 필요 (Bearer)

근무 종류의 근무 시간대(차례대로). 성격이 근무가 아닌 종류는 빈 배열이다(근무에서 바꾼 종류의 시간대는 숨길 뿐
지우지 않아, 다시 근무로 바꾸면 돌아온다). start·end는 "HH:mm"이고 끝이 시작보다 이르면 다음 날 끝난다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "end": "string",
    "id": "string(uuid)",
    "name": "string",
    "night": "boolean",
    "start": "string"
  }
]
```
응답 404 (CATEGORY_NOT_FOUND — 내 종류가 아님):
```json
[
  {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "end": "string",
    "id": "string(uuid)",
    "name": "string",
    "night": "boolean",
    "start": "string"
  }
]
```

## PUT /v1/categories/{id}/shift-types
근무 시간대 저장(목록 통째)
인증: 필요 (Bearer)

화면의 목록 그대로 보낸다 — id가 있으면 고치기, 없으면 새로, 빠진 것은 지우기. 한 트랜잭션이고 응답은 저장된
목록이다. 종류당 최대 6개. 이름 1~20자·약칭 1~3자(한 종류 안에서 겹치지 않음, 대소문자 무시)·시작≠끝·
휴게 < 근무 길이·색 16자 이하. night를 비우면 22시~06시와 3시간 이상 겹칠 때 야간이다.
고친 시간대는 앞으로 넣는 근무에만 쓰이고 이미 넣은 근무의 약칭·이름·색·시각은 그대로다. 지운 시간대로 넣은
근무는 shift.typeId만 빠지고 약칭·이름·색은 남는다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ]
}
```

응답 200 (저장된 목록):
```json
[
  {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "end": "string",
    "id": "string(uuid)",
    "name": "string",
    "night": "boolean",
    "start": "string"
  }
]
```
응답 400 (CATEGORY_NOT_SHIFT(근무 종류가 아님) · SHIFT_TYPE_LIMIT(7개 이상, details[0].limit=6) · SHIFT_TYPE_INVALID(details[0].reason: INVALID_NAME·INVALID_CODE·INVALID_TIME·INVALID_BREAK·INVALID_COLOR·DUPLICATE_CODE) · SHIFT_TYPE_NOT_FOUND(이 종류에 없는 id)):
```json
[
  {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "end": "string",
    "id": "string(uuid)",
    "name": "string",
    "night": "boolean",
    "start": "string"
  }
]
```
응답 404 (CATEGORY_NOT_FOUND — 내 종류가 아님):
```json
[
  {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "end": "string",
    "id": "string(uuid)",
    "name": "string",
    "night": "boolean",
    "start": "string"
  }
]
```

## PATCH /v1/categories/{id}/type
성격 바꾸기
인증: 필요 (Bearer)

성격을 바꾸고 그 종류의 일정을 한 단위로 정리한다.
단계는 메모 맨 아래로 옮겨 적고 표에서 지운다. **완료 기록은 지우지 않는다** — 되돌리면 되살아나야 한다.
챌린지로 갈 때 오는 쪽에 반복이 없으면 recurrence를 함께 보내야 하고, 없으면 400이다.
일정이 든 종류는 근무(SHIFT)로 바꿀 수 없다(400 SHIFT_TYPE_CHANGE_HAS_SCHEDULES) — 그 일정들에는 근무 시간대가 없다.
근무로 옮기려면 일정마다 수정(PATCH /v1/schedules/{id})에서 근무 종류와 shiftTypeId를 함께 보낸다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "recurrence": "string",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```

응답 200 (바꾼 카테고리):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 400 (챌린지로 바꾸는데 반복을 주지 않음 · SHIFT_TYPE_CHANGE_HAS_SCHEDULES(일정이 든 종류를 근무로 바꾸려 함)):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```
응답 404 (다른 사용자의 카테고리이거나 존재하지 않음):
```json
{
  "builtIn": "boolean",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "scheduleCount": "integer(int64)",
  "shiftTypes": [
    {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "night": "...",
      "start": "..."
    }
  ],
  "sortOrder": "integer(int32)",
  "type": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT"
}
```

## GET /v1/categories/{id}/type-change
성격을 바꾸면 무슨 일이 일어나나
인증: 필요 (Bearer)

**아무것도 바꾸지 않는다.** 확인 창의 재료만 돌려준다.
affected는 이 종류로 지정한 일정 수, movesToDescription은 메모로 옮겨 적을 단계 수다
(지우는 것이 아니라 옮기는 것이다).
needsRecurrence가 참이면 앱이 반복을 먼저 받아야 한다 — 챌린지는 반복이 필수다.
loses는 RECURRENCE/STEPS/STREAK/CHECK/COURSE_HIDDEN/SHIFT_HIDDEN 중 해당하는 것들이다.
blocked가 참이면 이 바꾸기는 막힌다 — 일정이 든 종류(affected > 0)는 근무(SHIFT)로 바꿀 수 없다
(바꾸기는 400 SHIFT_TYPE_CHANGE_HAS_SCHEDULES). 빈 종류는 바꿀 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)
- `to` (query, 필수): PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY | SHIFT

응답 200 (조회 성공):
```json
{
  "affected": "integer(int32)",
  "blocked": "boolean",
  "loses": [
    "string"
  ],
  "movesToDescription": "integer(int32)",
  "needsRecurrence": "boolean"
}
```
응답 404 (다른 사용자의 카테고리이거나 존재하지 않음):
```json
{
  "affected": "integer(int32)",
  "blocked": "boolean",
  "loses": [
    "string"
  ],
  "movesToDescription": "integer(int32)",
  "needsRecurrence": "boolean"
}
```

## GET /v1/events
이벤트 스트림 구독
인증: 필요 (Bearer)

text/event-stream으로 사용자 한 명의 사건을 밀어 준다. 이벤트 이름은 interpretation.completed · proposal.created · schedule.confirmed이고 본문에는 식별자만 실린다 — 내용은 각자의 조회 API로 읽는다.
스트림은 잡별이 아니라 사용자 단위다. 메신저에서 온 해석은 앱이 잡 id를 모르므로 잡별 스트림으로는 받을 수 없다.
끊겨 있던 사이의 사건은 다시 오지 않는다. GET /v1/interpretation-jobs/{id} 폴링이 그 구멍을 메우는 폴백이고, 앱은 아직 그쪽만 쓴다.

응답 200 (스트림 열림):
```json
"string"
```

## POST /v1/events
행동 이벤트 배치 수집
인증: 필요 (Bearer)

앱이 모아 둔 이벤트를 한 번에 받는다. clientEventId가 멱등키이고, 같은 값이 다시 오면 접힌다. 쓸 수 없는 이벤트는 그 한 건만 빠지고 나머지는 저장된다 — 배치를 거절하면 클라이언트가 같은 배치를 영원히 다시 보낸다.

요청 본문:
```json
{
  "events": [
    {
      "anonymousId": "...",
      "appBuild": "...",
      "appVersion": "...",
      "clientEventId": "...",
      "deviceClass": "...",
      "locale": "...",
      "name": "...",
      "occurredAt": "...",
      "osVersion": "...",
      "props": "...",
      "sessionId": "...",
      "timezone": "..."
    }
  ]
}
```

응답 202: 접수함. 몇 건이 저장됐는지는 돌려주지 않는다

## GET /v1/holidays
한 해의 공휴일 조회
인증: 필요 (Bearer)

그 해의 공휴일을 통째로 돌려준다. 사용자가 고칠 수 없는 불변 데이터라 조회만 있다.

`coverage`가 이 답을 어디까지 믿을 수 있는지 말한다.
- `CONFIRMED` — 출처가 그 해를 확인했다. 음력·대체·임시공휴일·선거일이 모두 들어 있다.
- `PARTIAL` — 양력 고정까지만 안다. 설날과 추석이 빠져 있으므로 그대로 그리면 안 된다.
- `UNKNOWN` — 그 해를 모른다. 목록은 비어 있다.

파라미터:
- `year` (query, 필수): integer(int32)

응답 200 (조회 성공):
```json
{
  "coverage": "CONFIRMED | PARTIAL | UNKNOWN",
  "holidays": [
    {
      "date": "...",
      "name": "...",
      "substitute": "..."
    }
  ],
  "year": "integer(int32)"
}
```
응답 400 (달력이 다루는 범위(1900~2100) 밖의 연도):
```json
{
  "coverage": "CONFIRMED | PARTIAL | UNKNOWN",
  "holidays": [
    {
      "date": "...",
      "name": "...",
      "substitute": "..."
    }
  ],
  "year": "integer(int32)"
}
```

## GET /v1/inquiries
내 문의 목록(문의함)
인증: 필요 (Bearer)

내가 보낸 문의, 새것부터. 본문과 답변은 싣지 않는다 — 상세에서 읽는다.
unreadAnswer는 마지막으로 상세를 연 뒤에 답이나 중간 안내가 온 문의다(이름은 답만 보던 때의 것이다).
커서는 (createdAt, id)이고 응답의 nextCursor를 그대로 다시 보낸다. 읽을 수 없는 커서는 첫 페이지다.
limit은 기본 20, 최대 50(넘으면 50까지). 1보다 작으면 400.

파라미터:
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "category": "...",
      "createdAt": "...",
      "id": "...",
      "status": "...",
      "title": "...",
      "unreadAnswer": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (limit이 1보다 작다):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "category": "...",
      "createdAt": "...",
      "id": "...",
      "status": "...",
      "title": "...",
      "unreadAnswer": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## POST /v1/inquiries
문의 접수
인증: 필요 (Bearer)

사용자의 문의를 접수한다.

요청 본문:
```json
{
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string(email)",
  "content": "string",
  "title": "string"
}
```

응답 201 (접수 성공):
```json
{
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED"
}
```

## GET /v1/inquiries/unread-count
읽지 않은 답 수
인증: 필요 (Bearer)

마지막으로 상세를 연 뒤에 답이나 중간 안내가 온 내 문의 수. 문의함 버튼과 설정의 문의하기 줄에 점을 켤지 정한다.

응답 200 (조회 성공):
```json
{
  "count": "integer(int64)"
}
```

## GET /v1/inquiries/{id}
내 문의 상세
인증: 필요 (Bearer)

내 문의 하나와 그 답, 답 전에 받은 중간 안내(notes, 오래된 것부터). 열면 그때까지 온 답과 안내를 읽은 것으로
적는다(읽지 않은 답 수에서 빠진다) — 답이 오기 전에 열어도 적고, 그 뒤에 온 안내나 답은 다시 읽지 않은 것이다.
answeredDirectly는 사람을 거치지 않고 바로 답한 것이다(답이 없으면 false).
답한 관리자·안내를 보낸 관리자와 답장 받을 이메일은 싣지 않는다. 남의 문의와 없는 문의는 구분하지 않고 404다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredDirectly": "boolean",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "notes": [
    {
      "body": "...",
      "createdAt": "..."
    }
  ],
  "status": "RECEIVED | ANSWERED",
  "title": "string"
}
```
응답 404 (그런 문의가 없거나 내 문의가 아니다):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "answeredDirectly": "boolean",
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "content": "string",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "notes": [
    {
      "body": "...",
      "createdAt": "..."
    }
  ],
  "status": "RECEIVED | ANSWERED",
  "title": "string"
}
```

## GET /v1/integrations
설정 › 연동
인증: 필요 (Bearer)

내가 연동한 것만 — 내가 모임장인 진행 중·삭제 대기 모임별로 묶는다. 연동이 없는 모임도 칸이 온다. 멤버로만 있는 모임의 연동은 오지 않는다(그 모임 화면 GET /v1/teams/{teamId}/integrations에서 본다). usage.used/limit은 내가 모임장인 모임들에 붙인 연동의 합계(무료 2개), roomsPerIntegration은 연동 하나가 고를 수 있는 방 수다. 상태는 조회 시점으로 계산한다. NEEDS_RECONSENT면 다시 연결해야 한다. 삭제 대기 모임의 연동은 paused=true다.

응답 200 (조회 성공):
```json
{
  "teams": [
    {
      "color": "...",
      "connections": "...",
      "name": "...",
      "status": "...",
      "teamId": "..."
    }
  ],
  "usage": {
    "integrationRooms": "...",
    "integrations": "...",
    "monthlyInterpretations": "..."
  }
}
```

## GET /v1/integrations/providers
연동 가능한 서비스 목록
인증: 필요 (Bearer)

서버가 카탈로그를 소유한다. available이 false면 목록에는 보이되 아직 연결할 수 없다. 클라이언트는 모르는 key를 준비 중으로 그린다. requirementNotice는 고르기 전 목록 행에 붙는 한 줄 제약이고, consentNotice는 고른 뒤 보여 주는 설명이다. 둘 다 비어 있을 수 있다. kind를 주지 않으면 MESSENGER만 온다 — 캘린더가 카탈로그에 들어오기 전에 배포된 앱이 파라미터 없이 이 목록을 연동하기 화면에 그리고 있어, 전부 돌려주면 캘린더 행이 거기 끼어든다.

파라미터:
- `kind` (query, 선택): MESSENGER | CALENDAR

응답 200 (조회 성공):
```json
[
  {
    "available": "boolean",
    "consentNotice": "string",
    "displayName": "string",
    "key": "string",
    "kind": "MESSENGER | CALENDAR",
    "logoUrl": "string",
    "requirementNotice": "string",
    "sortOrder": "integer(int32)"
  }
]
```
응답 400 (알 수 없는 kind):
```json
[
  {
    "available": "boolean",
    "consentNotice": "string",
    "displayName": "string",
    "key": "string",
    "kind": "MESSENGER | CALENDAR",
    "logoUrl": "string",
    "requirementNotice": "string",
    "sortOrder": "integer(int32)"
  }
]
```

## GET /v1/integrations/{providerKey}/callback
OAuth 콜백 처리
인증: 필요 (Bearer)

제공자가 브라우저를 이 주소로 되돌린다. 로그인 토큰이 없는 요청이므로 주인은 state로 되찾는다. state를 한 번만 쓰고 code를 client secret과 함께 토큰으로 교환한 뒤, 제공자의 계정 API로 연동 계정을 확인하고 토큰을 암호화해 저장한다. 시작할 때 적어 둔 모임에, 모임장·진행 중인지 잠금 안에서 다시 확인하고 붙인다(같은 모임에 같은 계정이면 토큰만 새로). 결과와 무관하게 앱 스킴으로 302를 보낸다 — 사용자를 브라우저에 남겨두지 않는다.

파라미터:
- `providerKey` (path, 필수): string
- `code` (query, 선택): string
- `state` (query, 선택): string
- `error` (query, 선택): string

응답 302: 앱으로 복귀. status=connected|denied|failed. connected에는 방금 만들어진 연동의 connectionId와 붙은 모임의 teamId가 함께 실린다 — 한 제공자에 계정을 여러 개 붙일 수 있어 앱이 제공자만으로는 어느 연동인지 알 수 없다. failed에는 원인을 좁힐 수 있으면 reason이 실린다. 붙일 수 있는 연동 수를 넘었으면 reason=INTEGRATION_LIMIT, 로그인하는 사이 모임장이 아니게 됐으면 TEAM_OWNER_ONLY, 모임이 끝났으면 TEAM_ENDED.

## POST /v1/integrations/{providerKey}/events
메신저 이벤트 수신
인증: 필요 (Bearer)

제공자가 직접 부르는 주소다. 앱은 부르지 않는다. 로그인 토큰이 없는 요청이므로 신원은 서명 검증으로만 선다 — 서명은 알고리즘도 헤더도 키의 출처도 제공자마다 달라 제공자별 어댑터가 검증한다. 본문은 파싱하지 않고 원문 바이트 그대로 검증에 쓴다. 파싱 후 재직렬화하면 HMAC이 어긋난다. 사용자가 고르지 않은 대화방의 메시지는 조용히 버리고, 같은 메시지는 재전송이 와도 한 번만 저장한다.

파라미터:
- `providerKey` (path, 필수): string

요청 본문:
```json
"string(byte)"
```

응답 200 (받았다. 주소 확인 요청이면 제공자가 요구한 응답 본문이 실린다):
```json
"string"
```
응답 401 (서명이 서지 않았다. 사유는 알려 주지 않는다):
```json
"string"
```
응답 404 (수신을 받는 provider가 아니다):
```json
"string"
```

## GET /v1/interpretation-jobs
AI 요청 기록 조회
인증: 필요 (Bearer)

AI에 보낸 요청과 그 결과를 최신순으로 돌려준다. 요청 하나가 한 줄이고 그것이 낳은 제안이 함께 실린다.
사용자가 직접 넣은 요청(inputSource가 text · image)은 결과와 무관하게 전부 나온다 — 일정을 찾지 못한 요청도 사용자가 보낸 것이라 기록에 남는다.
연동 메신저에서 자동으로 읽은 요청은 일정을 찾은 것(DONE)만 나온다. 사용자가 보낸 적 없는 잡담은 기록에 오르지 않는다.
inputSource는 열린 키다. 직접 입력이면 모달리티 이름이고 연동에서 왔으면 제공자 키라, 앱이 모르는 값이 올 수 있다.
inputAssets는 그 요청이 올린 사진이다. 제안이 아니라 요청에 달려 있어, 일정을 찾지 못한 요청에서도 무엇을 올렸는지 볼 수 있다.
제안 본문은 싣지 않는다. 목록은 근거와 scheduleCount까지이고, 무엇이 만들어졌는지는 GET /v1/interpretation-jobs/{id}/proposals로 따로 가져간다.
retryable이 true면 POST /v1/interpretation-jobs/{id}/retry로 다시 보낼 수 있다.
한 페이지는 10건이다. nextCursor를 cursor로 넘겨 다음 페이지를 받는다. 총 개수는 세지 않으므로 totalElements는 비어 있다.

파라미터:
- `cursor` (query, 선택): string

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "failureReason": "...",
      "hint": "...",
      "inputAssets": "...",
      "inputSource": "...",
      "messages": "...",
      "purpose": "...",
      "requestId": "...",
      "requestedAt": "...",
      "retriedFromRequestId": "...",
      "retryable": "...",
      "scheduleCount": "...",
      "status": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (우리가 만든 형식이 아닌 커서):
```json
{
  "content": [
    {
      "failureReason": "...",
      "hint": "...",
      "inputAssets": "...",
      "inputSource": "...",
      "messages": "...",
      "purpose": "...",
      "requestId": "...",
      "requestedAt": "...",
      "retriedFromRequestId": "...",
      "retryable": "...",
      "scheduleCount": "...",
      "status": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /v1/interpretation-jobs/{id}
해석 잡 조회
인증: 필요 (Bearer)

접수한 해석의 상태를 확인한다. status는 WAITING · PENDING · RUNNING · DONE · NO_SCHEDULE · FAILED · HELD다.
WAITING은 AI가 앞의 요청을 읽는 동안 보낸 말이 모여 기다리는 묶음이다. 앞의 것이 끝나면 저절로 PENDING이 되어 묶음째 한 번에 읽힌다.
DONE이면 interpretationId가 채워지고 그 값으로 AI 제안을 읽는다. NO_SCHEDULE은 실패가 아니라 입력에 일정이 없었다는 뜻이라 결과가 없고 다시 시도해도 같다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (없는 잡이거나 다른 사용자의 잡):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## GET /v1/interpretation-jobs/{id}/detail
요청 기록 한 건 조회
인증: 필요 (Bearer)

기록 목록의 한 줄과 같은 것을 id 하나로 돌려준다. 목록을 거치지 않고 상세를 여는 길이다 — 제안 카드처럼 requestId만 들고 있는 자리에서 같은 화면을 세울 수 있어야 한다.
GET /v1/interpretation-jobs/{id}와 다른 것이다. 그쪽은 업로드 직후의 폴링용이라 상태와 결과 id만 돌려준다.
무엇이 만들어졌는지는 여기에도 싣지 않는다. GET /v1/interpretation-jobs/{id}/proposals로 따로 가져간다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "hint": "string",
  "inputAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "inputSource": "string",
  "messages": [
    {
      "clientMessageId": "...",
      "imageCount": "...",
      "memos": "...",
      "mentions": "...",
      "sentAt": "...",
      "text": "..."
    }
  ],
  "purpose": "INTERPRET | ANALYZE",
  "requestId": "string(uuid)",
  "requestedAt": "string(date-time)",
  "retriedFromRequestId": "string(uuid)",
  "retryable": "boolean",
  "scheduleCount": "integer(int64)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (없는 잡이거나 다른 사용자의 잡):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "hint": "string",
  "inputAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "inputSource": "string",
  "messages": [
    {
      "clientMessageId": "...",
      "imageCount": "...",
      "memos": "...",
      "mentions": "...",
      "sentAt": "...",
      "text": "..."
    }
  ],
  "purpose": "INTERPRET | ANALYZE",
  "requestId": "string(uuid)",
  "requestedAt": "string(date-time)",
  "retriedFromRequestId": "string(uuid)",
  "retryable": "boolean",
  "scheduleCount": "integer(int64)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## GET /v1/interpretation-jobs/{id}/proposals
요청이 낳은 제안 조회
인증: 필요 (Bearer)

기록에서 요청 하나를 열었을 때 그 요청이 만든 제안 전부를 돌려준다. 한 입력에서 여러 건이 나왔으면 전부 들어 있다.
아직 결과가 없거나 일정을 찾지 못한 요청은 빈 배열이다 — 없는 것이지 오류가 아니다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "acceptedEdited": "boolean",
    "categoryNotFound": "string",
    "changeUnclearReason": "END_BEFORE_START | SERIES_DATE_FIXED | OCCURRENCE_COLLIDES | ANNIVERSARY_TIME | MULTI_DAY_ALL_DAY_TIME | NO_TIME_GIVEN",
    "confidence": "number(double)",
    "correctedById": "string(uuid)",
    "courseEdits": {
      "added": "...",
      "changed": "...",
      "removed": "...",
      "unmatched": "..."
    },
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "inviteAnswer": "string",
    "invites": [
      "..."
    ],
    "occurrenceDate": "string(date)",
    "occurrenceScope": "THIS | ALL",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "courseStops": "...",
      "courseTruncated": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "kind": "...",
      "location": "...",
      "lunar": "...",
      "newCategoryId": "...",
      "newTitle": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "settings": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "timeShiftMinutes": "...",
      "title": "..."
    },
    "proposedSteps": [
      "string"
    ],
    "recommendedCategoryId": "string(uuid)",
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "revertedAt": "string(date-time)",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED | STEP_ROOM_SHORT | STEPS_UNMATCHED | COURSE_UNCLEAR | COURSE_UNMATCHED | CATEGORY_UNCLEAR | CHANGE_UNCLEAR",
    "scheduleId": "string(uuid)",
    "source": {
      "providerKey": "...",
      "roomName": "..."
    },
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED",
    "stepEdits": {
      "checks": "...",
      "removals": "...",
      "renames": "...",
      "unchecks": "..."
    },
    "stepRoom": "integer(int32)",
    "stepsMovedToNote": "integer(int32)",
    "targetAfter": [
      "..."
    ],
    "targetCandidates": [
      "..."
    ],
    "targetRecurring": "boolean",
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "team": {
      "color": "...",
      "id": "...",
      "name": "...",
      "settings": "..."
    },
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL | ADD_STEPS | EDIT_STEPS | EDIT_COURSE | ANSWER_INVITE",
    "undoableUntil": "string(date-time)",
    "userCorrection": "string"
  }
]
```
응답 404 (없는 잡이거나 다른 사용자의 잡):
```json
[
  {
    "acceptedEdited": "boolean",
    "categoryNotFound": "string",
    "changeUnclearReason": "END_BEFORE_START | SERIES_DATE_FIXED | OCCURRENCE_COLLIDES | ANNIVERSARY_TIME | MULTI_DAY_ALL_DAY_TIME | NO_TIME_GIVEN",
    "confidence": "number(double)",
    "correctedById": "string(uuid)",
    "courseEdits": {
      "added": "...",
      "changed": "...",
      "removed": "...",
      "unmatched": "..."
    },
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "inviteAnswer": "string",
    "invites": [
      "..."
    ],
    "occurrenceDate": "string(date)",
    "occurrenceScope": "THIS | ALL",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "courseStops": "...",
      "courseTruncated": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "kind": "...",
      "location": "...",
      "lunar": "...",
      "newCategoryId": "...",
      "newTitle": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "settings": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "timeShiftMinutes": "...",
      "title": "..."
    },
    "proposedSteps": [
      "string"
    ],
    "recommendedCategoryId": "string(uuid)",
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "revertedAt": "string(date-time)",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED | STEP_ROOM_SHORT | STEPS_UNMATCHED | COURSE_UNCLEAR | COURSE_UNMATCHED | CATEGORY_UNCLEAR | CHANGE_UNCLEAR",
    "scheduleId": "string(uuid)",
    "source": {
      "providerKey": "...",
      "roomName": "..."
    },
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED",
    "stepEdits": {
      "checks": "...",
      "removals": "...",
      "renames": "...",
      "unchecks": "..."
    },
    "stepRoom": "integer(int32)",
    "stepsMovedToNote": "integer(int32)",
    "targetAfter": [
      "..."
    ],
    "targetCandidates": [
      "..."
    ],
    "targetRecurring": "boolean",
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "team": {
      "color": "...",
      "id": "...",
      "name": "...",
      "settings": "..."
    },
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL | ADD_STEPS | EDIT_STEPS | EDIT_COURSE | ANSWER_INVITE",
    "undoableUntil": "string(date-time)",
    "userCorrection": "string"
  }
]
```

## POST /v1/interpretation-jobs/{id}/retry
실패한 요청 다시 보내기
인증: 필요 (Bearer)

실패한 요청을 같은 입력으로 다시 보낸다. 새 잡이 만들어지므로 기록에는 실패한 요청과 다시 시도한 요청이 각각 남는다.
FAILED이고 사용자가 직접 넣은 요청만 다시 보낼 수 있다. NO_SCHEDULE은 다시 돌려도 같은 답이라 대상이 아니고, 메신저에서 받은 메시지는 원본 메시지마다 잡이 하나라는 제약이 있어 대상이 아니다.
새 요청은 원본의 말(messages)을 그대로 옮겨 담고, additionalText가 있으면 그것을 다시 보낸 때에 보낸 말 하나로 뒤에 붙인다. 기록에서는 그 한 줄이 hint로 보인다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "additionalText": "string"
}
```

응답 200 (다시 접수됨):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (없는 잡이거나 다른 사용자의 잡):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 409 (아직 끝나지 않은 요청. [남은 일정 찾기]로 만든 요청은 다시 보내도 같은 앞 요청을 잇는다 — 그 앞 요청을 이은 것이 살아 있으면(이 요청이 실패가 아니거나 실패 뒤 다시 이었으면) ALREADY_CONTINUED):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## POST /v1/marketing-pushes/{campaignId}/opens
광고성 푸시 열람 알리기
인증: 필요 (Bearer)

광고성 푸시(payload type=marketing)를 눌러 앱을 열었을 때 payload의 campaignId로 한 번 부른다.
서버는 이 사람이 그 캠페인의 받는 사람이고 실제로 닿았을 때만, 한 사람에 한 번 센다 — 여러 번 불러도
한 번이다. 세지 않은 경우(받는 사람이 아님·닿지 않음·이미 셈)도 204다. 본문은 없다.

파라미터:
- `campaignId` (path, 필수): string(uuid)

응답 204: 받음
응답 400: campaignId가 UUID가 아님
응답 401: 로그인하지 않음

## GET /v1/me
내 프로필 조회
인증: 필요 (Bearer)

액세스 토큰의 사용자 id로 프로필과 연결된 소셜 계정을 조회한다. profilePhotoUrl은 프로필 사진의 공개 주소로 만료가 없다. 사진이 없으면 비어 있다.

응답 200 (조회 성공):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## DELETE /v1/me
회원 탈퇴
인증: 필요 (Bearer)

계정에 탈퇴 표시를 남기고 세션·기기 토큰·연동을 끊는다. 30일 동안은 같은 소셜 계정으로 로그인하면
복구할 수 있고(POST /v1/auth/restore), 그동안 같은 소셜 계정으로 새로 가입할 수 없다.
탈퇴하는 순간 다른 사람에게 내 프로필 사진이 보이지 않고, 복구하면 다시 보인다.
30일이 지나면 계정 정보(소셜 신원·이메일·닉네임·프로필 사진)와 연동 정보, 알림·자동화 설정이 지워진다.
일정·메시지 기록은 계정과 분리해 탈퇴 후 3년간 보관한 뒤 계정과 함께 모두 지운다.
진행·끝난 모임에 모임장·멤버으로 있으면 탈퇴할 수 없다(409) — 나가거나, 모임장은 넘기거나 모임을 삭제한 뒤에
탈퇴한다. 삭제 대기 중인 모임은 막지 않는다. 기다리던 가입 신청은 탈퇴하면 취소된다.

본문은 선택이다. 본문 없이 부르면 사유 없이 탈퇴한다(1.11.0 앱). 본문을 보내면 reason이 반드시 있어야 하고
(NOT_USING·INCONVENIENT·MISSING_FEATURE·SWITCHING_APP·OTHER), detail은 reason이 OTHER일 때만 남는다 —
앞뒤 공백을 걷어 200자까지, 비었으면 없는 것으로 보고, 다른 사유면 버린다. OTHER에 detail이 없어도 된다.
사유는 탈퇴가 실제로 됐을 때만 남는다(409로 막히면 남지 않는다).

요청 본문:
```json
{
  "detail": "string",
  "reason": "NOT_USING | INCONVENIENT | MISSING_FEATURE | SWITCHING_APP | OTHER"
}
```

응답 204: 탈퇴 성공
응답 400: 본문을 보냈는데 reason이 없거나 알 수 없는 값, 또는 OTHER의 detail이 200자를 넘는다
응답 409: 모임에 남아 있음 (code WITHDRAWAL_BLOCKED_BY_TEAMS, details[{teamId, name, role, status, memberCount}]). 아무것도 바뀌지 않는다

## GET /v1/me/automation-settings
자동화 설정 조회
인증: 필요 (Bearer)

입력 소스별 자동 처리 모드와 최소 신뢰도를 조회한다. 설정이 없으면 기본값(defaultMode MANUAL, 재정의 없음)으로 만들어 돌려준다.
메신저 연동은 여기 설정을 따르지 않는다 — 연동은 모임에 붙고, 모임 연동에서 찾은 일정은 언제나 모임의 AI가 찾은 일정으로 올라와 멤버가 확인해 만든다.
AUTOMATIC은 생성·변경을 확인 없이 반영하고 취소(삭제)는 어느 모드에서도 묻는다(reviewReason AUTOMATION_MODE). 새 일정은 AI가 읽은 성격의 종류가 꼭 하나일 때만 그 종류로 넣고, 없거나 여럿이면 묻는다(reviewReason CATEGORY_UNCLEAR). 변경이 대상의 모양 때문에 애매하면(여러 날 종일에 시각, 시각 없이 종일 풀기, 끝이 시작보다 앞, 반복 계열에 날짜 못 박기, 회차 겹침, 기념일에 시각) 묻는다(reviewReason CHANGE_UNCLEAR). MANUAL은 전부 확인이다.

응답 200 (조회 성공):
```json
{
  "defaultMode": "AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

## PATCH /v1/me/automation-settings
자동화 설정 변경
인증: 필요 (Bearer)

준 필드만 바꾼다. sourceOverrides는 준 키만 갱신하고, 값이 null이면 그 재정의를 제거해 기본 모드를 따르게 한다.
모드는 AUTOMATIC·MANUAL 둘뿐이다. 그 밖의 값(옛 SEMI_AUTOMATIC 포함)은 400이다.

요청 본문:
```json
{
  "defaultMode": "AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

응답 200 (변경 성공):
```json
{
  "defaultMode": "AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```
응답 400 (모드가 AUTOMATIC·MANUAL이 아니거나, 모르는 출처 키다):
```json
{
  "defaultMode": "AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

## GET /v1/me/blocks
차단한 사용자 목록
인증: 필요 (Bearer)

설정 › 차단한 사용자. 내가 차단한 사람만, 최근에 차단한 차례다. 나를 차단한 사람은 알려 주지 않는다.
비어 있으면 앱은 "차단한 사용자가 없어요"를 보인다.

응답 200 (조회 성공):
```json
{
  "items": [
    {
      "blockedAt": "...",
      "nickname": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ]
}
```

## POST /v1/me/blocks
차단하기
인증: 필요 (Bearer)

한 번에(한 트랜잭션): 차단을 적고, 고른 것만 정리하고(내보내기·나가기·참석 취소·빼기), 묻지 않는 정리를 한다 — 둘
사이의 기다리는 가입 신청(M4, 양쪽), 모임 일정 참여 요청·신청(S1′·S2′), 둘 중 누가 만든 진행 중 일정 조율의 서로의
응답(T1·T2). 고른 id는 모두 시트에 있던 것이어야 한다(하나라도 밖이면 아무것도 하지 않고 400). 고르지 않은 확정
일정은 그대로 남고 둘에게 보이며 서로 이름만 빠진다. 상대에게는 어떤 알림도 가지 않는다. 내가 모임장인 모임에서
나가기는 고를 수 없다(모임장은 멤버가 남아 있으면 나갈 수 없다) — 내가 만든 일정은 가장 먼저 참여한 사람에게 저절로
넘어간다. 이미 차단한 사람이면 차단 시각은 그대로 두고 고른 정리만 한다.

요청 본문:
```json
{
  "cancelAttendanceEventIds": [
    "string(uuid)"
  ],
  "kickFromTeamIds": [
    "string(uuid)"
  ],
  "leaveTeamIds": [
    "string(uuid)"
  ],
  "removeFromEventIds": [
    "string(uuid)"
  ],
  "userId": "string(uuid)"
}
```

응답 201 (차단함):
```json
{
  "blockedAt": "string(date-time)",
  "nickname": "string",
  "photoUrl": "string",
  "userId": "string(uuid)"
}
```
응답 400 (나 자신(BLOCK_SELF)이거나 시트에 없던 것을 골랐다(BLOCK_CHOICE_INVALID)):
```json
{
  "blockedAt": "string(date-time)",
  "nickname": "string",
  "photoUrl": "string",
  "userId": "string(uuid)"
}
```
응답 404 (없거나 탈퇴한 사람(USER_NOT_FOUND)):
```json
{
  "blockedAt": "string(date-time)",
  "nickname": "string",
  "photoUrl": "string",
  "userId": "string(uuid)"
}
```

## GET /v1/me/blocks/preview
차단 확인 시트
인증: 필요 (Bearer)

차단하기 전에 보여 줄 것. 바꾸지 않는다. teamsToKickFrom(내가 모임장·상대가 멤버, M1), teamsToLeave(상대가 모임장·
내가 멤버, M2), theirEvents(상대가 만들고 내가 참석 확정한 앞으로의 일정 — 고르면 참석 취소, S1), myEvents(내가
만들고 상대가 참석 확정한 앞으로의 일정 — 고르면 상대를 뺌, S2). 일정은 모임 일정과 공유 일정을 같은 규칙으로
싣는다(S7). "앞으로"는 아직 시작하지 않은 것이고 반복은 한 줄(remainingCount = 남은 회차, 끝없으면 null)이다.
확정 전인 것(참여 요청·신청 대기, 진행 중 일정 조율)은 싣지 않는다 — 차단하면 묻지 않고 빠진다. 다음 회차가 이른 차례.

파라미터:
- `userId` (query, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "myEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "nickname": "string",
  "photoUrl": "string",
  "teamsToKickFrom": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "teamsToLeave": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "theirEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "userId": "string(uuid)"
}
```
응답 400 (나 자신이다(BLOCK_SELF)):
```json
{
  "myEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "nickname": "string",
  "photoUrl": "string",
  "teamsToKickFrom": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "teamsToLeave": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "theirEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "userId": "string(uuid)"
}
```
응답 404 (없거나 탈퇴한 사람(USER_NOT_FOUND)):
```json
{
  "myEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "nickname": "string",
  "photoUrl": "string",
  "teamsToKickFrom": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "teamsToLeave": [
    {
      "name": "...",
      "teamId": "..."
    }
  ],
  "theirEvents": [
    {
      "allDay": "...",
      "nextStartAt": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "recurring": "...",
      "remainingCount": "...",
      "scheduleId": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "userId": "string(uuid)"
}
```

## DELETE /v1/me/blocks/{userId}
차단 풀기
인증: 필요 (Bearer)

앞으로의 일정·조율이 다시 서로 보인다. 차단할 때 빠졌던 참석·응답·신청·멤버 자격·공유는 되돌리지 않는다(U1).
상대에게 알리지 않는다(U2). 차단하지 않은 사람이어도 204다.

파라미터:
- `userId` (path, 필수): string(uuid)

응답 204: 풀었거나 원래 차단하지 않았다

## GET /v1/me/consents
동의 이력 조회
인증: 필요 (Bearer)

타입별 가장 최근 동의 상태를 조회한다.

응답 200 (조회 성공):
```json
[
  {
    "agreed": "boolean",
    "agreedAt": "string(date-time)",
    "policyVersion": "string",
    "type": "AGE_14_OVER | TERMS_OF_SERVICE | PRIVACY_POLICY | MARKETING"
  }
]
```

## PUT /v1/me/consents
약관 동의 일괄 기록
인증: 필요 (Bearer)

만 14세 이상/이용약관/개인정보 수집·이용 필수 3종이 모두 동의되지 않으면 아무 것도 저장하지 않고 거부한다. 동의한 약관 버전은 서버가 시행 중인 문서에서 정한다.

요청 본문:
```json
{
  "agreedToAge": "boolean",
  "agreedToMarketing": "boolean",
  "agreedToPrivacy": "boolean",
  "agreedToTerms": "boolean"
}
```

응답 200 (기록 성공):
```json
[
  {
    "agreed": "boolean",
    "agreedAt": "string(date-time)",
    "policyVersion": "string",
    "type": "AGE_14_OVER | TERMS_OF_SERVICE | PRIVACY_POLICY | MARKETING"
  }
]
```
응답 400 (필수 동의 항목이 모두 agreed=true가 아님):
```json
[
  {
    "agreed": "boolean",
    "agreedAt": "string(date-time)",
    "policyVersion": "string",
    "type": "AGE_14_OVER | TERMS_OF_SERVICE | PRIVACY_POLICY | MARKETING"
  }
]
```

## POST /v1/me/device-tokens
기기 푸시 토큰 등록
인증: 필요 (Bearer)

기기가 받은 푸시 토큰을 등록한다. 같은 기기가 다시 등록해도 행은 하나이고, 다른 계정이 등록하면 그 기기의 수신자가 바뀐다. environment를 비우면 서버 설정의 기본 환경(개발 빌드는 SANDBOX)을 쓴다.

요청 본문:
```json
{
  "environment": "SANDBOX | PRODUCTION",
  "platform": "IOS | ANDROID",
  "provider": "APNS | FCM",
  "token": "string"
}
```

응답 204: 등록 성공
응답 404: 그런 회원이 없다. 탈퇴한 회원도 여기로 온다

## DELETE /v1/me/device-tokens
기기 푸시 토큰 해제
인증: 필요 (Bearer)

로그아웃하는 기기가 자기 토큰을 놓는다. 놓지 않으면 그 기기에 다음으로 로그인한 사람이 앞사람의 알림을 받는다. 토큰이 URL에 남지 않도록 본문으로 받는다. 없는 토큰을 해제해도 성공이다.

요청 본문:
```json
{
  "provider": "APNS | FCM",
  "token": "string"
}
```

응답 204: 해제 성공

## PATCH /v1/me/nickname
닉네임 변경
인증: 필요 (Bearer)

내 닉네임을 바꾼다. 닉네임은 사용자 사이에서 유일하며 대소문자와 유니코드 정규화 차이를 무시하고 비교한다. 지금 쓰는 자기 닉네임으로 바꾸는 것은 충돌이 아니다.

요청 본문:
```json
{
  "nickname": "string"
}
```

응답 200 (변경 성공):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```
응답 409 (다른 사용자가 이미 쓰는 닉네임):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## GET /v1/me/notification-settings
알림 설정 조회
인증: 필요 (Bearer)

푸시 마스터 스위치와 갈래별 수신 여부, 마케팅 동의 시각을 조회한다. 갈래는 일곱이다 — requestedAnalysis(직접 요청한 분석 결과), eventReminder(일정 시작 전), heldRequest(보관함·한도), sharedChallenge(함께하는 챌린지), team(모임 — 가입 신청·승인·거절, 참여·내보냄, 모임장 넘김, 삭제·되살림, 곧 종료, 모임에 연동한 메신저에서 찾은 일정), 옛 connectedSource(연동 일정)는 없앴다, shiftOvertimeAsk(근무 종료 후 연장 여부 묻기 — 근무가 끝나면 '연장 근무를 했나요?', 기본 켬), marketingPush(광고성 정보를 푸시로도 받을지). marketingPush는 수신 동의(marketingAgreedAt)가 있어야 의미가 있다 — 동의가 없으면 켜져 있어도 보내지 않는다. pushEnabled가 false면 갈래 값과 무관하게 아무것도 보내지 않는다. marketingAgreedAt이 있으면 수신 동의 상태다. 설정이 없으면 기본값으로 만들어 돌려준다.

응답 200 (조회 성공):
```json
{
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean",
  "sharedChallengeEnabled": "boolean",
  "shiftOvertimeAskEnabled": "boolean",
  "teamEnabled": "boolean"
}
```

## PATCH /v1/me/notification-settings
알림 설정 변경
인증: 필요 (Bearer)

준 필드만 바꾼다. null인 필드는 값을 유지한다. 마스터를 껐다 켜도 갈래별 선택은 그대로 남는다 — 끄기 전 상태로 돌아온다. marketingEnabled를 켜면 서버가 동의 시각을 찍고 끄면 비운다.

요청 본문:
```json
{
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingEnabled": "boolean",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean",
  "sharedChallengeEnabled": "boolean",
  "shiftOvertimeAskEnabled": "boolean",
  "teamEnabled": "boolean"
}
```

응답 200 (변경 성공):
```json
{
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean",
  "sharedChallengeEnabled": "boolean",
  "shiftOvertimeAskEnabled": "boolean",
  "teamEnabled": "boolean"
}
```

## GET /v1/me/plan
내 요금제
인증: 필요 (Bearer)

지금 요금제(free/plus)와 그 상한, 광고를 보일지, 지금 파는 상품이 있는지(purchasable)를 준다. 음성 한 번의 길이·글자 수는 앱이 막는 상한이라 앱이 이 값을 읽어 쓴다. source는 이 요금제인 이유(DEFAULT/SUBSCRIPTION/GRANT), expiresAt은 무료면 없다. limits.maxRosterMembers·maxRosterPeriodDays·maxRosterMemberDays는 근무표 하나의 크기 상한(설정값, 지금은 요금제와 관계없이 같다)이다. 앱이 근무표 만들기·근무할 멤버 편집에서 미리 막고, 서버도 400으로 막는다. limits.maxShiftDaysPerBatch는 개인 근무 여러 날 만들기 한 번에 담는 날 수(설정값, 기본 62)다 — 앱이 미리 막고 서버도 400 SHIFT_BATCH_LIMIT로 막는다.

응답 200 (조회 성공):
```json
{
  "adFree": "boolean",
  "expiresAt": "string(date-time)",
  "limits": {
    "maxCategories": "integer(int32)",
    "maxIntegrations": "integer(int32)",
    "maxInterpretationTextLength": "integer(int32)",
    "maxMembersPerTeam": "integer(int32)",
    "maxMemoLength": "integer(int32)",
    "maxMemos": "integer(int32)",
    "maxNotesLength": "integer(int32)",
    "maxRoomsPerIntegration": "integer(int32)",
    "maxRosterMemberDays": "integer(int32)",
    "maxRosterMembers": "integer(int32)",
    "maxRosterPeriodDays": "integer(int32)",
    "maxShiftDaysPerBatch": "integer(int32)",
    "maxStepsPerSchedule": "integer(int32)",
    "maxTeams": "integer(int32)",
    "monthlyInterpretations": "integer(int32)",
    "voiceCharacters": "integer(int32)",
    "voiceSeconds": "integer(int32)"
  },
  "plan": "string",
  "purchasable": "boolean",
  "source": "string"
}
```

## PUT /v1/me/profile-photo
프로필 사진 넣기·바꾸기
인증: 필요 (Bearer)

POST /v1/assets/upload-url(type PROFILE_PHOTO)로 올린 사진의 objectKey를 내 프로필 사진으로 둔다. PROFILE_PHOTO는 공개 버킷(public/<userId>/…)에 올라가고 주소는 만료가 없다. 앱은 정사각형 512×512 JPEG로 줄여 올린다. 바꾸면 옛 사진은 서버에서 지운다(사진은 하나만 둔다). 지금 쓰는 사진을 다시 보내면 아무것도 바뀌지 않는다. 사진은 로그인한 누구나 본다 — 멤버·참여자·함께하는 사람 줄의 photoUrl. 응답은 GET /v1/me와 같다.

요청 본문:
```json
{
  "objectKey": "string"
}
```

응답 200 (바꿈):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```
응답 404 (내가 올린 프로필 사진(PROFILE_PHOTO)이 아니거나 없는 objectKey):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## DELETE /v1/me/profile-photo
프로필 사진 지우기
인증: 필요 (Bearer)

내 프로필 사진을 빼고 그 사진을 서버에서 지운다. 사진이 없어도 204다.

응답 204: 지움

## POST /v1/me/push-test
인증: 필요 (Bearer)

응답 200:
```json
{
  "deviceCount": "integer(int32)",
  "environments": [
    "string"
  ],
  "gateway": "string"
}
```

## POST /v1/me/schedule-conflicts
겹치는 내 일정
인증: 필요 (Bearer)

보낸 시간에 겹치는 내 일정(내가 만든 것 + 공유받아 함께하는 것 + 참여 중인 모임 일정)의 회차를 시작 순으로 돌려준다. 시간만 보내므로 만들기 화면(아직 없는 일정)·다시 묻기(바뀐 시간)·요청 상세가 모두 이것을 쓴다. 빼는 것: excludeScheduleId(확인하는 그 일정 자신)·할 일(성격 TODO)·취소된 일정·숨긴 모임 일정·내가 빠진 모임 일정 회차·지운 회차. 공휴일은 일정이 아니라 없다. 겹침은 반열린 구간이라 끝 = 시작은 겹치지 않는다. 하루 종일 일정은 그 일정 시간대의 날 전부로 재고 allDay=true로 나간다. 길이 없는 일정(시각 하나)은 그 순간이 안에 있으면 겹치고 overlapMinutes는 0이다. 반복(recurrence)이면 지금(시작이 더 늦으면 시작)부터 반복 끝과 앞으로 92일(회차 조회 /v1/schedules/occurrences의 상한과 같은 설정) 중 이른 때까지의 회차 전부와 견준다. 반복하지 않으면 그 시간 하나(92일보다 뒤여도)다. 내 일정 한 회차는 한 번만 든다 — at은 처음 겹친 회차의 날(사용자 시간대), overlapMinutes는 그 회차와 겹친 분. checkedUntil은 실제로 확인한 끝이다. 50개까지, 넘으면 truncated=true. 날은 사용자 프로필 시간대에서 센다. timezone이 없으면 프로필 시간대로 종일을 잰다.

요청 본문:
```json
{
  "allDay": "boolean",
  "endAt": "string(date-time)",
  "excludeScheduleId": "string(uuid)",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string"
}
```

응답 200 (확인 성공(없으면 conflicts가 빈 배열)):
```json
{
  "checkedUntil": "string(date-time)",
  "conflicts": [
    {
      "allDay": "...",
      "at": "...",
      "endAt": "...",
      "overlapMinutes": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "truncated": "boolean"
}
```
응답 400 (startAt 없음 · 종일이 아닌데 endAt 없음 · endAt이 startAt보다 앞섬 · recurrenceEndAt이 startAt보다 앞섬 · 반복하지 않는데 recurrenceEndAt · WEEKLY가 아닌데 recurrenceWeekdays · 요일이 1~7 밖 · timezone이 틀림):
```json
{
  "checkedUntil": "string(date-time)",
  "conflicts": [
    {
      "allDay": "...",
      "at": "...",
      "endAt": "...",
      "overlapMinutes": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "truncated": "boolean"
}
```

## GET /v1/me/sharing
내 공유 목록
인증: 필요 (Bearer)

side=OWNED(내가 공유 중인 일정 — 함께하는 사람이나 켜진 링크가 있는 것) 또는 RECEIVED(공유받은 일정). 시작이 이른 순(startAt, id)이라 이미 지난 일정이 앞에 온다. cursor로 이어 읽는다(limit 기본 5, 최대 50). 공유 관리 화면과 공유 한도 시트가 쓴다.

파라미터:
- `side` (query, 선택): OWNED | RECEIVED
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "allDay": "...",
      "endAt": "...",
      "liveLinkCount": "...",
      "memberCount": "...",
      "myRole": "...",
      "ownerBlocked": "...",
      "ownerName": "...",
      "recurrence": "...",
      "recurrenceWeekdays": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 400 (limit이 범위 밖이거나 커서가 잘못됨):
```json
{
  "content": [
    {
      "allDay": "...",
      "endAt": "...",
      "liveLinkCount": "...",
      "memberCount": "...",
      "myRole": "...",
      "ownerBlocked": "...",
      "ownerName": "...",
      "recurrence": "...",
      "recurrenceWeekdays": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```

## POST /v1/me/sharing/links/revoke-all
켜진 링크 모두 끄기
인증: 필요 (Bearer)

내가 켜 둔 링크 전부. 이미 들어온 사람은 그대로 남는다.

응답 200 (끈 수):
```json
{
  "revoked": "integer(int32)"
}
```

## GET /v1/me/sharing/summary
내 공유 숫자
인증: 필요 (Bearer)

공유 관리 머리와 프로필의 "공유 관리 N개"가 쓴다.

응답 200 (조회 성공):
```json
{
  "categoryType": "string",
  "hasLiveLink": "boolean",
  "liveLinkUntil": "string(date-time)",
  "memberCount": "integer(int32)",
  "role": "string",
  "together": {
    "days": [
      "..."
    ],
    "participants": "integer(int32)"
  }
}
```

## GET /v1/me/team-requests
내가 답할 것
인증: 필요 (Bearer)

기다리는 참여 요청(INVITE)과 다시 묻기(RECONFIRM)를 모든 모임에서 모은다(진행 중이고 내가 멤버인 모임만). 일정이 이른 차례. count가 함께 탭·예정 탭 띠의 수다. 줄마다 conflicts{count, first{title,startAt,endAt,allDay}}(겹치는 내 일정, POST /v1/me/schedule-conflicts와 같은 규칙)가 실린다 — 참여 요청은 그 일정 전부(반복이면 앞으로 92일까지의 회차), 다시 묻기는 바뀐 지금 시간(회차 하나에 대한 것이면 그 회차). timePolls는 내가 아직 고르지 않은 모으는 중 시간 투표(진행 중이고 내가 멤버인 모임만, 마감이 이른 차례) {pollId, title, categoryType, unit, firstDay, lastDay, timezone, deadlineAt, askedAt, team{id,name,color}, creatorId, creatorName}다. count는 items와 timePolls를 함께 센 수다. count 0은 확인했고 없다는 뜻이다.

응답 200 (조회 성공):
```json
{
  "count": "integer(int32)",
  "items": [
    {
      "allDay": "...",
      "categoryType": "...",
      "conflicts": "...",
      "creatorId": "...",
      "creatorName": "...",
      "endAt": "...",
      "handedOver": "...",
      "kind": "...",
      "lunar": "...",
      "occurrenceDate": "...",
      "recurrence": "...",
      "requestedAt": "...",
      "scheduleId": "...",
      "startAt": "...",
      "team": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "timePolls": [
    {
      "askedAt": "...",
      "categoryType": "...",
      "creatorId": "...",
      "creatorName": "...",
      "deadlineAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "pollId": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "unit": "..."
    }
  ]
}
```

## PATCH /v1/me/timezone
시간대 변경
인증: 필요 (Bearer)

내 시간대를 바꾼다. **AI가 "내일 3시" 같은 말을 푸는 기준 달력이다.** 가입할 때 기기에서 한 번 받지만 사람은 옮겨 다니므로 앱이 앞으로 나올 때마다 기기 시간대를 보낸다. 같은 값이면 아무것도 쓰지 않는다. 값은 IANA 식별자(예: Asia/Seoul)다.

요청 본문:
```json
{
  "timezone": "string"
}
```

응답 200 (변경 성공):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```
응답 400 (알 수 없는 시간대):
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "profilePhotoUrl": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## GET /v1/me/usage
내 사용량 조회
인증: 필요 (Bearer)

이번 달 AI 일정 변환 사용량과 지금 붙어 있는 연동 수를 함께 준다. 해석 상한은 달마다 초기화되므로 초기화 시각을 함께 주고, 연동 상한은 지금 이 순간의 상태라 초기화가 없다. integrationRooms.limit은 연동 하나가 고를 수 있는 대화방 수다. 연동마다 따로 세므로 used가 없다.

응답 200 (조회 성공):
```json
{
  "integrationRooms": {
    "limit": "integer(int32)"
  },
  "integrations": {
    "limit": "integer(int32)",
    "used": "integer(int32)"
  },
  "monthlyInterpretations": {
    "limit": "integer(int32)",
    "resetsAt": "string(date-time)",
    "used": "integer(int64)"
  }
}
```

## GET /v1/memos
메모 목록
인증: 필요 (Bearer)

쓴 시각(writtenAt)이 늦은 것부터. 고친 메모는 고친 시각으로 바뀌어 맨 위로 온다.
다음 페이지는 받은 nextCursor를 그대로 돌려준다. 커서는 마지막 줄의 쓴 시각과 id를 들고 있어, 넘기는 사이에
메모를 고쳐도 뒤 페이지가 겹치거나 빠지지 않는다(고친 메모는 처음부터 다시 읽을 때 맨 위에 보인다).
totalElements는 첫 페이지에만 있고 뒷 페이지에서는 null이다.

파라미터:
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "id": "...",
      "text": "...",
      "writtenAt": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (size가 1..50 밖이거나 커서가 틀림):
```json
{
  "content": [
    {
      "id": "...",
      "text": "...",
      "writtenAt": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## POST /v1/memos
메모 쓰기
인증: 필요 (Bearer)

앞뒤 공백을 걷어 내고 저장한다. 걷어 내고 남는 것이 없으면 400이다.
**글자 수는 요금제로 막는다**(`/me/plan`의 `limits.maxMemoLength` — 무료 500·Plus 1,500, Java 문자열 길이 즉
UTF-16 단위). 넘으면 402 `MEMO_LENGTH_LIMIT`다.
**메모 수도 요금제로 막는다**(`limits.maxMemos` — 무료 30·Plus 100). 다 차면 402 `MEMO_COUNT_LIMIT`다. 기다린다고
풀리지 않는다 — 메모를 지우거나 구독해야 한다. 구독이 끝나 이미 한도보다 많이 가진 메모는 그대로 두고 새로 쓰는
것만 막는다.

요청 본문:
```json
{
  "text": "string"
}
```

응답 201 (저장됨):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 400 (빈 메모):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 402 (요금제 한도를 넘음 (code MEMO_LENGTH_LIMIT 또는 MEMO_COUNT_LIMIT)):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```

## POST /v1/memos/delete
메모 여러 장 한꺼번에 지우기
인증: 필요 (Bearer)

메모장 목록에서 고른 메모를 한 번에 지운다. **이미 없는 메모(다른 기기에서 보냈거나 지운 것)와 다른 사용자의 메모는
건너뛴다** — 하나 때문에 나머지를 못 지우지 않는다. 한 번에 100개까지. 한도와 무관하다.

요청 본문:
```json
{
  "ids": [
    "string(uuid)"
  ]
}
```

응답 204: 지웠다(건너뛴 것이 있어도)
응답 400: 100개보다 많이 골랐다

## GET /v1/memos/{id}
메모 한 장
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 404 (그런 메모가 없음 (다른 사용자의 메모도 이것이다)):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```

## PATCH /v1/memos/{id}
메모 고치기
인증: 필요 (Bearer)

글을 바꾸고 **쓴 시각(writtenAt)을 지금으로 바꾼다** — 고친 메모는 그때 새로 쓴 것으로 본다. 목록 맨 위로 온다.
글 규칙은 쓰기와 같다(빈 메모 400, 글자 수 402 `MEMO_LENGTH_LIMIT`). 메모 수 한도는 보지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "text": "string"
}
```

응답 200 (고친 메모):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 400 (빈 메모):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 402 (글자 수가 요금제 한도를 넘음 (code MEMO_LENGTH_LIMIT)):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```
응답 404 (그런 메모가 없음 (다른 사용자의 메모도 이것이다)):
```json
{
  "id": "string(uuid)",
  "text": "string",
  "writtenAt": "string(date-time)"
}
```

## DELETE /v1/memos/{id}
메모 지우기
인증: 필요 (Bearer)

한도와 무관하게 언제나 지울 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 지웠다
응답 404: 그런 메모가 없음 (이미 지웠거나 다른 사용자의 메모)

## GET /v1/notices
공지사항 목록 조회
인증: 불필요 (공개)

발행된 공지를 고정 우선, 발행일 최신순으로 페이지네이션해 돌려준다.

파라미터:
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "id": "...",
      "pinned": "...",
      "publishedAt": "...",
      "title": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```
응답 400 (page 또는 size 파라미터가 허용 범위를 벗어남):
```json
{
  "content": [
    {
      "id": "...",
      "pinned": "...",
      "publishedAt": "...",
      "title": "..."
    }
  ],
  "page": "integer(int32)",
  "size": "integer(int32)",
  "totalElements": "integer(int64)"
}
```

## GET /v1/notices/{id}
공지사항 상세 조회
인증: 불필요 (공개)

발행된 공지 하나. `content`는 마크다운 원문이고, 앱은 그것을 서버가 나눈 `blocks`로 그린다 —
기기마다 마크다운을 다르게 읽지 않게 서버가 한 번만 읽는다.
블록 `type`: `heading`(level 1·2, spans), `paragraph`(spans), `list`(ordered, start, items[].spans),
`image`(url, width, height, alt?), `divider`. span은 `text`·`bold`·`link?`이고 줄 바꿈은 text 안의 `\n`.
모르는 type은 건너뛴다 — 종류는 늘 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "blocks": [
    {
      "alt": "...",
      "height": "...",
      "items": "...",
      "level": "...",
      "ordered": "...",
      "spans": "...",
      "start": "...",
      "type": "...",
      "url": "...",
      "width": "..."
    }
  ],
  "content": "string",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 404 (해당 id의 발행된 공지가 없음):
```json
{
  "blocks": [
    {
      "alt": "...",
      "height": "...",
      "items": "...",
      "level": "...",
      "ordered": "...",
      "spans": "...",
      "start": "...",
      "type": "...",
      "url": "...",
      "width": "..."
    }
  ],
  "content": "string",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

## POST /v1/ops/interactions
운영 채널 상호작용 수신
인증: 필요 (Bearer)

운영 채널(지금은 Discord)이 직접 부르는 주소다. 앱은 부르지 않는다. 로그인 토큰이 없으므로 신원은 서명(Ed25519, 시각 + 본문 원문)으로만 서고, 누른 사람은 운영자 짝으로만 믿는다. 몇 초 안에 응답해야 하므로 바로 "처리 중"이나 창을 돌려주고, 실행 결과는 누른 사람에게만 보이는 한 줄로 뒤이어 간다.

요청 본문:
```json
"string(byte)"
```

응답 200 (받았다. 채널이 기대하는 응답 본문이 실린다):
```json
"string"
```
응답 401 (서명이 서지 않았다. 사유는 알려 주지 않는다):
```json
"string"
```

## GET /v1/policies/{type}
현재 시행 중인 정책 문서 조회
인증: 불필요 (공개)

약관 종류(kebab-case 경로)로 지금 시행 중인 버전을 돌려준다.

파라미터:
- `type` (path, 필수): string

응답 200 (조회 성공):
```json
{
  "content": "string",
  "effectiveAt": "string(date-time)",
  "id": "string(uuid)",
  "type": "string",
  "version": "string"
}
```
응답 404 (해당 종류의 시행 중인 정책 문서가 없음):
```json
{
  "content": "string",
  "effectiveAt": "string(date-time)",
  "id": "string(uuid)",
  "type": "string",
  "version": "string"
}
```

## GET /v1/reports
내 신고 목록(문의·신고함)
인증: 필요 (Bearer)

내가 한 신고, 새것부터. 무엇을 신고했는지는 종류(targetType)만 싣는다 — 대상 id·이름은 없다.
status는 RECEIVED(처리 전)·ANSWERED(처리함) 둘뿐이다. 어떻게 처리했는지(정지·숨김·문제 없음)는 알리지 않는다.
answeredAt은 처리한 때(처리 전이면 null). unread는 마지막으로 상세를 연 뒤에 처리되었거나 중간 안내가 온 신고다.
커서는 (createdAt, id)이고 응답의 nextCursor를 그대로 다시 보낸다. 읽을 수 없는 커서는 첫 페이지다.
limit은 기본 20, 최대 50(넘으면 50까지). 1보다 작으면 400.

파라미터:
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "createdAt": "...",
      "id": "...",
      "reason": "...",
      "status": "...",
      "targetType": "...",
      "unread": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (limit이 1보다 작다):
```json
{
  "content": [
    {
      "answeredAt": "...",
      "createdAt": "...",
      "id": "...",
      "reason": "...",
      "status": "...",
      "targetType": "...",
      "unread": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## POST /v1/reports
신고하기
인증: 필요 (Bearer)

모임(TEAM)·사용자(USER)·모임 일정(TEAM_SCHEDULE, 공유 일정 포함)·일정 조율(TIME_POLL)을 신고한다. 내가 볼 수 있는
것만 신고할 수 있다 — 모임은 멤버·가입 신청 중이거나 초대 미리보기(inviteToken 또는 inviteCode를 함께 보낸다),
사용자는 같은 모임·일정·조율에서 마주쳤거나 내가 차단한 사람이거나 그 사람이 모임장인 초대를 열었을 때, 일정·조율은
상세를 열 수 있을 때. 나 자신·내 모임·내가 만든 일정·조율은 신고할 수 없다. 같은 대상을 24시간 안에 다시 신고하면
새로 접수하지 않고 처음 신고를 200(merged=true)으로 돌려준다 — 운영팀이 처리를 끝낸 신고에는 묶지 않고 새로 접수한다. 신고한 사실은 상대에게 알리지 않는다. 운영팀이 처리하면
"신고를 처리했어요" 푸시가 간다(무엇을 했는지는 말하지 않는다). 차단은 따로(POST /v1/me/blocks) 부른다.

요청 본문:
```json
{
  "inviteCode": "string",
  "inviteToken": "string",
  "reason": "SPAM | HARASSMENT | SEXUAL_OR_OFFENSIVE | IMPERSONATION | OTHER",
  "targetId": "string(uuid)",
  "targetType": "TEAM | USER | TEAM_SCHEDULE | TIME_POLL"
}
```

응답 200 (24시간 안에 같은 대상을 이미 신고했고 아직 처리 전이다(merged=true)):
```json
{
  "createdAt": "string(date-time)",
  "merged": "boolean",
  "reportId": "string(uuid)"
}
```
응답 201 (접수함):
```json
{
  "createdAt": "string(date-time)",
  "merged": "boolean",
  "reportId": "string(uuid)"
}
```
응답 400 (내 것이다(REPORT_TARGET_OWN)이거나 본문이 틀렸다):
```json
{
  "createdAt": "string(date-time)",
  "merged": "boolean",
  "reportId": "string(uuid)"
}
```
응답 404 (없거나 볼 수 없는 대상(REPORT_TARGET_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "merged": "boolean",
  "reportId": "string(uuid)"
}
```

## GET /v1/reports/unread-count
읽지 않은 신고 수
인증: 필요 (Bearer)

마지막으로 상세를 연 뒤에 처리되었거나 중간 안내가 온 내 신고 수. 문의·신고함에 점을 켤지 정한다.

응답 200 (조회 성공):
```json
{
  "count": "integer(int64)"
}
```

## GET /v1/reports/{id}
내 신고 상세
인증: 필요 (Bearer)

내 신고 하나와 처리 전에 받은 중간 안내(notes, 오래된 것부터), 처리하며 남긴 말(answer, 처리 전이면 null).
열면 그때까지 온 안내와 처리 결과를 읽은 것으로 적는다 — 그 뒤에 온 것은 다시 읽지 않은 것이다.
대상 id·이름, 처리한 조치, 처리한 운영자는 싣지 않는다. 남의 신고와 없는 신고는 구분하지 않고 404다.
푸시 report_progress·report_resolved의 data.reportId가 이 id다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "notes": [
    {
      "body": "...",
      "createdAt": "..."
    }
  ],
  "reason": "SPAM | HARASSMENT | SEXUAL_OR_OFFENSIVE | IMPERSONATION | OTHER",
  "status": "RECEIVED | ANSWERED",
  "targetType": "TEAM | USER | TEAM_SCHEDULE | TIME_POLL"
}
```
응답 404 (그런 신고가 없거나 내 신고가 아니다):
```json
{
  "answer": "string",
  "answeredAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "notes": [
    {
      "body": "...",
      "createdAt": "..."
    }
  ],
  "reason": "SPAM | HARASSMENT | SEXUAL_OR_OFFENSIVE | IMPERSONATION | OTHER",
  "status": "RECEIVED | ANSWERED",
  "targetType": "TEAM | USER | TEAM_SCHEDULE | TIME_POLL"
}
```

## GET /v1/roster-asks/{askId}
내게 온 물어보기
인증: 필요 (Bearer)

물어본 사람만 본다.

파라미터:
- `askId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```
응답 404 (내게 온 것이 아니거나 근무표가 없다 (ROSTER_ASK_NOT_FOUND)):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```

## POST /v1/roster-asks/{askId}/accept
물어보기 수락
인증: 필요 (Bearer)

대기 중일 때 한 번. 그 칸이 다듬기 revision에 직접 고친 칸(MANUAL)으로 들어간다(조건 무시 표시 없이, 그날 다른 근무는 그대로) — 게시된 근무표면 다음 게시에 간다. 대안 고르기(CHOOSING)면 같은 요청 안에서 대안 다섯 계산(FULL)이 저절로 실린다(화면 4-1 ② "응답이 오면 다시 계산") — 수락한 칸은 직접 고친 칸 남기기로 고정되고, 아직 부족한 칸이 있으면 풀지 않고 outcome SHORTAGE로 남은 부족을 다시 적는다. 끝나면 모임장에게 roster_run 알림. 다듬기·게시 뒤 편집에서는 칸만 넣는다. 그날의 "안 돼요"는 신청에서 빠진다. 모임장에게 "{이름}님이 {M월 d일} {근무}를 맡기로 했어요."(data.type roster_ask_answered, status accepted, 열쇠 team:roster:{id}:ask:{askId}:accepted) 그 사람이 근무표에서 빠졌거나 근무표가 다듬기·대안 고르기 밖이거나 그날이 지났으면(게시된 근무표의 지난날) 물어보기를 닫고 (CANCELLED) 409다.

파라미터:
- `askId` (path, 필수): string(uuid)

응답 200 (답한 물어보기):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```
응답 404 (ROSTER_ASK_NOT_FOUND):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```
응답 409 (이미 답했거나 닫혔다 (ROSTER_ASK_CLOSED)):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```

## POST /v1/roster-asks/{askId}/decline
물어보기 거절
인증: 필요 (Bearer)

대기 중일 때 한 번. 모임장에게 "{이름}님이 {M월 d일} {근무}를 맡기 어렵대요."(data.type roster_ask_answered, status declined, 열쇠 team:roster:{id}:ask:{askId}:declined)

파라미터:
- `askId` (path, 필수): string(uuid)

응답 200 (답한 물어보기):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```
응답 404 (ROSTER_ASK_NOT_FOUND):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```
응답 409 (이미 답했거나 닫혔다 (ROSTER_ASK_CLOSED)):
```json
{
  "askId": "string(uuid)",
  "date": "string(date)",
  "positionName": "string",
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "shift": {
    "code": "string",
    "end": "string",
    "name": "string",
    "start": "string"
  },
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
  "teamName": "string"
}
```

## GET /v1/roster-swaps/{swapId}
근무 바꾸기 보기
인증: 필요 (Bearer)

요청한 사람·상대·모임장만. 받는 쪽 시트·승인 시트가 연다. 열린 요청은 check를 싣는다 — 바꾼 뒤 두 사람의 그날 근무(load)와 새로 생기는 어김(있으면 멤버의 수락 버튼을 끈다). draftKept는 모임장에게만. OPEN_CALL은 invitees(물은 사람과 answer NONE|DECLINED)를 싣는다 — 요청한 사람·모임장에게는 모두, 물은 사람에게는 자기 한 줄. 아직 아무도 맡지 않았으면 물은 사람의 check는 그 사람이 맡는다고 센 것이고 요청한 사람·모임장에게는 check가 없다. 맡은 사람이 생긴 뒤 다른 물은 사람이 열면 409 ROSTER_SWAP_TAKEN(details 없음). ownerAlertedAt은 요청한 사람·모임장에게만.

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND · TEAM_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_TAKEN(대신할 사람 찾기를 다른 멤버가 맡았다)):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/accept
근무 바꾸기 수락(상대) · 맡을게요(물은 사람)
인증: 필요 (Bearer)

상대만, PENDING_ACCEPT에서. 근무표를 잠근 뒤 다시 본다 — 마감이 지났으면 EXPIRED로, 두 사람 중 하나가 근무표에서 빠졌거나 모임을 떠났거나 차단 관계가 됐거나 걸린 칸이 게시본과 다르면 STALE로 닫고 409. 바꾼 뒤 조건을 어기면 409 ROSTER_SWAP_BREAKS_CONDITIONS(상태 그대로). 모임장 승인이면 PENDING_APPROVAL, 아니면 바로 반영(APPLIED). OPEN_CALL은 물은 사람의 "맡을게요" — 아직 PENDING_ACCEPT이고 맡은 사람이 없을 때만 그 사람이 target이 된다(동시에 눌러도 한 사람만, 늦은 사람은 409 ROSTER_SWAP_TAKEN). 맡을 때 그 사람으로 다시 센다 — 그날 근무가 생겼거나 그 포지션을 할 수 없게 됐거나 그날 "안 돼요"면 409 ROSTER_SWAP_CANNOT_TAKE, 조건을 어기면 409 ROSTER_SWAP_BREAKS_CONDITIONS — 둘 다 요청은 열린 채다. 이미 "어려워요"라고 했으면 NOT_ALLOWED. 맡으면 넘기기를 수락한 것과 같다(모임장이 두 사람 중 하나면 바로 반영). 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (수락한 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_STALE · ROSTER_SWAP_BREAKS_CONDITIONS · ROSTER_SWAP_TAKEN · ROSTER_SWAP_CANNOT_TAKE):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/approve
근무 바꾸기 승인(모임장)
인증: 필요 (Bearer)

진행 중인 모임의 모임장만, PENDING_APPROVAL에서. 수락과 같은 다시 보기(EXPIRED·STALE). 바꾼 뒤 조건을 어기면 {forced: true}를 함께 보낼 때만 승인된다("조건 무시하고 승인") — 아니면 409 ROSTER_SWAP_BREAKS_CONDITIONS. 조건 무시로 들어온 칸은 "조건 어김"(forced) 표시가 남는다. 어기지 않으면 forced는 보지 않는다. 승인은 차단과 상관없다. 반영되면 APPLIED — 모임장이 다듬던 초안의 같은 칸을 이미 다르게 고쳤으면 초안은 그대로이고 draftKept가 참이다. 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다). 403 TEAM_OWNER_ONLY · 410 TEAM_ENDED는 모임 화면과 같다.

파라미터:
- `swapId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "forced": "boolean"
}
```

응답 200 (승인한 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_STALE · ROSTER_SWAP_BREAKS_CONDITIONS):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/cancel
근무 바꾸기 취소
인증: 필요 (Bearer)

요청한 사람은 승인 전까지(PENDING_ACCEPT·PENDING_APPROVAL), 상대는 수락한 뒤 승인 전까지(PENDING_APPROVAL) → CANCELLED. 수락 전의 상대는 거절한다. OPEN_CALL을 맡기 전에 취소하면 초대도 함께 닫힌다(물은 사람은 닫힌 요청을 보고 답할 수 없다). 물은 사람은 취소하지 않는다(어려워요). 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (취소한 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/decline
근무 바꾸기 거절(상대) · 어려워요(물은 사람)
인증: 필요 (Bearer)

상대만, PENDING_ACCEPT에서 → DECLINED. OPEN_CALL은 물은 사람의 "어려워요" — 맡은 사람이 없는 PENDING_ACCEPT에서 한 번(두 번째는 NOT_ALLOWED). 상태는 그대로이고 invitees의 answer가 DECLINED가 된다. 지금도 맡을 수 있는 물은 사람(근무표에 있고 모임 멤버이며 요청한 사람과 차단 관계가 아닌)이 모두 어렵다고 하면 → DECLINED("대신할 사람을 찾지 못했어요."). 다른 사람이 맡은 뒤면 409 ROSTER_SWAP_TAKEN. 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (거절한 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED · ROSTER_SWAP_TAKEN):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/owner-alert
모임장에게 알리기(대신할 사람 찾기)
인증: 필요 (Bearer)

요청한 사람만. 아무도 맡지 않고 닫힌 OPEN_CALL(모두 어려워요 DECLINED · 마감 EXPIRED)에서 한 번 — 모임장에게 "민지님이 12월 12일(토) 오픈을 대신할 사람을 찾지 못했어요."(event owner-alert). 응답의 ownerAlertedAt이 채워진다. 그 밖의 상태·종류·두 번째·요청한 사람이 모임장이면 409 ROSTER_SWAP_NOT_ALLOWED. 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (알린 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## POST /v1/roster-swaps/{swapId}/reject
근무 바꾸기 거절(모임장)
인증: 필요 (Bearer)

진행 중인 모임의 모임장만, PENDING_APPROVAL에서 → REJECTED. 근무는 그대로다. 409의 details는 [{status}](지금 요청 상태). ROSTER_SWAP_NOT_ALLOWED는 이 사람이 이 단계에서 할 수 없는 일(이미 답했거나 닫혔다), ROSTER_SWAP_EXPIRED는 마감이 지나 닫았다, ROSTER_SWAP_STALE은 근무표가 바뀌어 닫았다(닫힘은 남는다).

파라미터:
- `swapId` (path, 필수): string(uuid)

응답 200 (거절한 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_SWAP_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_NOT_ALLOWED):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## GET /v1/rosters/{rosterId}
근무표 전체
인증: 필요 (Bearer)

복사해 든 규칙, 근무할 멤버, 특정 날 인원, 다듬기 revision(draftRevision = publishedRevision + 1)의 배정. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (없거나 지운 근무표 (code ROSTER_NOT_FOUND)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## PATCH /v1/rosters/{rosterId}
근무표 고치기(이름·장소·메모·미리 알림)
인증: 필요 (Bearer)

지우지 않은 근무표면 어느 상태든. 비운 칸은 그대로 둔다 — 장소·메모를 지우려면 빈 글, 미리 알림을 끄려면 빈 목록.
title 1~50자, location 100자까지, notes는 일정 메모와 같은 한도(모임장의 요금제), reminderMinutesBefore는 일정 미리
알림과 같은 범위(분, 음수는 시작 뒤 — 하루까지). 이미 만든 근무 일정에는 다음 게시가 앞으로 근무에 옮긴다(이름·장소·메모는
늘, 미리 알림은 근무표의 미리 알림이 지난 게시와 달라졌을 때만 — 멤버가 자기 근무에서 바꾼 알림을 지킨다).
requestDeadline은 신청 받기 근무표가 만드는 중이거나 받는 중(마감 전)일 때만, 만들 때와 같은 검사(받는 중에도 지금보다
뒤면 앞당기거나 늦출 수 있다). 지금 모임장만 바꾼다 — 근무하는 멤버·넘긴 뒤의 옛 모임장은 403 TEAM_OWNER_ONLY, 모임 밖은
404 TEAM_NOT_FOUND. 상태·마감은 근무표를 잠근 뒤 다시 읽어 본다(마감에 닫는 정기 작업과 엇갈리지 않는다). 받는 중에
다른 값으로 옮기면 근무할 멤버(떠나지 않은, 바꾼 사람 빼고 — 이미 낸 사람도) 모두에게 커밋 뒤 한 통: "{모임} {근무표} 신청
마감이 11월 27일(금) 18:00로 바뀌었어요."(근무표 시간대), data {type: roster_requests, rosterId, teamId} — 누르면 내
신청. 열쇠 team:roster:{id}:requests-deadline:{새 마감 UTC 초}:{바꾼 시각 UTC 마이크로초}:{user} — 바꾸기 하나는 한
사람에게 한 번(다시 시도·두 번 커밋을 막는다). 앞서 알린 마감으로 되돌린 것은 다른 바꾸기라 다시 간다(A→B→C→B는 세 통).
근무표 알림이라 차단 관계를 보지 않는다. 만드는 중에 옮기거나 같은 값이면 보내지 않는다.
마감을 옮기면 "{모임} {근무표} 신청이 내일 마감돼요."는 새 마감 하루 전에 한 번 다시 간다(열쇠
team:roster:{id}:requests-due:{마감 UTC}:{user} — 같은 마감으로는 두 번 가지 않는다). 새 마감까지 하루가 안 남았으면
보내지 않는다 — 마감 바뀜 알림이 대신 알린다.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "location": "string",
  "notes": "string",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "title": "string"
}
```

응답 200 (고친 근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (ROSTER_TITLE_BLANK · ROSTER_TITLE_TOO_LONG · ROSTER_LOCATION_TOO_LONG · ROSTER_NOTES_TOO_LONG · ROSTER_INVALID_REMINDER · ROSTER_INVALID_DEADLINE · ROSTER_REQUEST_DEADLINE_NOT_ALLOWED):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (없거나 지운 근무표 (code ROSTER_NOT_FOUND)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (신청 마감을 바꿀 수 없는 상태 (ROSTER_NOT_CHANGEABLE · 마감이 지났다 ROSTER_REQUESTS_CLOSED)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## DELETE /v1/rosters/{rosterId}
근무표 지우기
인증: 필요 (Bearer)

지움 표시만 한다. 게시된 근무표면 그 근무표가 만든 근무 일정(멤버 캘린더의 근무)도 모두 함께 지움 표시한다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 204: 지웠다
응답 404: 없거나 이미 지운 근무표 (code ROSTER_NOT_FOUND)

## GET /v1/rosters/{rosterId}/asks
물어보기 목록(모임장)
인증: 필요 (Bearer)

최근 것부터. status PENDING·ACCEPTED·DECLINED·CANCELLED. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "askId": "string(uuid)",
    "createdAt": "string(date-time)",
    "date": "string(date)",
    "name": "string",
    "positionId": "string",
    "respondedAt": "string(date-time)",
    "shiftId": "string",
    "status": "PENDING | ACCEPTED | DECLINED | CANCELLED",
    "userId": "string(uuid)"
  }
]
```

## POST /v1/rosters/{rosterId}/asks
물어보기
인증: 필요 (Bearer)

다듬기·게시 뒤 편집·대안 고르기(CHOOSING — 부족한 칸의 "다시 묻기")에서, 근무할 멤버 한 사람에게 칸 하나(date·shiftId·positionId)를 맡아 줄 수 있는지 묻는다. 날은 기간
안, 근무·포지션은 근무표에 있고 그 사람이 할 수 있어야 한다. 그 사람에게 "{모임} {M월 d일(E)} {근무} {포지션}을 맡아 줄 수
있나요?"(data.type roster_ask {askId, rosterId, teamId}, 열쇠 team:roster:{id}:ask:{askId}). 같은 칸(사람·날·근무)에 대기 중인 물어보기가 있으면 그것을 돌려준다(알림 없음).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "date": "string(date)",
  "positionId": "string",
  "shiftId": "string",
  "userId": "string(uuid)"
}
```

응답 201 (물어보기(status PENDING)):
```json
{
  "askId": "string(uuid)",
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED"
}
```
응답 400 (ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION · ROSTER_POSITION_NOT_ALLOWED):
```json
{
  "askId": "string(uuid)",
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED"
}
```
응답 409 (다듬기·게시 뒤 편집·대안 고르기가 아니다 (ROSTER_NOT_EDITING) · 게시된 근무표의 지난날이다 (ROSTER_DAY_PASSED)):
```json
{
  "askId": "string(uuid)",
  "status": "PENDING | ACCEPTED | DECLINED | CANCELLED"
}
```

## PUT /v1/rosters/{rosterId}/assignments
칸 칠하기(직접 배정)
인증: 필요 (Bearer)

다듬기(EDITING)나 게시 뒤 편집(PUBLISHED)에서. days의 칸(사람 × 날)마다 그 사람의 그날을 통째로 바꾼다 — shifts가 비면
그날 쉰다. 여러 칸을 한 번에 받고, 칠한 뒤의 경고(GET /warnings와 같은 모양)를 돌려준다. 쓰는 곳은 다듬기 revision이고
출처는 MANUAL이다. 할 수 없는 포지션은 받지 않는다(400). 모임을 떠난(left) 줄에는 칠할 수 없다(400
ROSTER_NOT_ROSTER_MEMBER). 조건을 어기는 칸은 받고 경고로 보인다 — forced=true(조건 무시하고 추가)는 칸에 "조건 어김"
표시만 남기고 그 어김은 경고·게시 확인 수에 그대로 든다. 허용(waived)은 POST /assignments/waivers로만 정한다.
그 멤버가 그날 "안 돼요"를 냈으면 forced=true여도 넣지 않는다(400 ROSTER_MEMBER_UNAVAILABLE) — 그 칸은 물어보기
수락으로만 채운다. 휴무 희망·원해요는 막지 않는다(되도록 — 합계의 신청 반영으로 보인다).
게시된 적이 있는 근무표에서 지난날(근무표 시간대의 오늘보다 앞선 날)이 하나라도 든 요청은 통째로 409 ROSTER_DAY_PASSED다
— 오늘은 바꿀 수 있다. 이번만 허용(/assignments/waivers)은 지난날에도 된다.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "days": [
    {
      "date": "...",
      "shifts": "...",
      "userId": "..."
    }
  ]
}
```

응답 200 (칠한 뒤의 경고):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```
응답 400 (ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_POSITION_NOT_ALLOWED · ROSTER_TOO_MANY_CHANGES · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION · ROSTER_MEMBER_UNAVAILABLE):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```
응답 409 (다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_EDITING) · 지난날이 들었다 (code ROSTER_DAY_PASSED)):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```

## POST /v1/rosters/{rosterId}/assignments/waivers
이번만 허용
인증: 필요 (Bearer)

있는 칸(userId·date·shiftId)에 허용 표시를 붙이거나(waived=true) 뗀다. 없는 칸은 건너뛴다. 허용된 칸이 든 조건 어김은 회색 "허용됨"이고 openWarnings에서 빠진다. 부족 경고는 허용할 수 없다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "cells": [
    {
      "date": "...",
      "shiftId": "...",
      "userId": "..."
    }
  ],
  "waived": "boolean"
}
```

응답 200 (바꾼 뒤의 경고):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```
응답 409 (다듬기가 아님 (code ROSTER_NOT_EDITING)):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```

## GET /v1/rosters/{rosterId}/candidates
칸 후보(바꿔 줄 사람)
인증: 필요 (Bearer)

부족 경고 시트·칸 꾹 누르기. 그 칸(날 × 근무 × 포지션)에 넣을 수 있는 근무할 멤버를 넷으로 가른다 — CAN_ADD(그날 쉬고
포지션 가능, 넣어도 새 어김 없음, 근무 수 적은 차례) · SWAP(그날 다른 근무에서 옮겨 오면 새 어김이 없고, 비는 칸이
모자라게 되면 바로 채울 사람(fillers)이 있음) · IGNORE_CONDITIONS(넣으면 어기는 조건 breaks — 그날 휴무 희망을 냈으면
OFF_WISH) · CANNOT(reason POSITION_NOT_ALLOWED, 또는 그날 "안 돼요"면 reason UNAVAILABLE·askable true — 물어보기
POST /asks로 묻는다). 이미 그 근무에 든 사람은 빠진다.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `date` (query, 필수): string(date)
- `shiftId` (query, 필수): string
- `positionId` (query, 선택): string

응답 200 (조회 성공):
```json
{
  "assigned": "integer(int32)",
  "candidates": [
    {
      "askable": "...",
      "breaks": "...",
      "guest": "...",
      "kind": "...",
      "memberId": "...",
      "reason": "...",
      "shifts": "...",
      "swap": "...",
      "userId": "..."
    }
  ],
  "date": "string(date)",
  "positionId": "string",
  "required": "integer(int32)",
  "shiftId": "string"
}
```
응답 400 (기간 밖 (ROSTER_DATE_OUTSIDE_PERIOD) · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION):
```json
{
  "assigned": "integer(int32)",
  "candidates": [
    {
      "askable": "...",
      "breaks": "...",
      "guest": "...",
      "kind": "...",
      "memberId": "...",
      "reason": "...",
      "shifts": "...",
      "swap": "...",
      "userId": "..."
    }
  ],
  "date": "string(date)",
  "positionId": "string",
  "required": "integer(int32)",
  "shiftId": "string"
}
```

## GET /v1/rosters/{rosterId}/candidates/{candidateId}
대안 미리 보기
인증: 필요 (Bearer)

칸 전부, 사람마다 근무 일수·신청 반영·못 들어준 수(offWishMissed·shiftWishMissed)·미신청, 다른 칸(differsFrom — 대안 다섯이면 같은 계산의 1번과, 빈 칸만 채우기면 지금 다듬기와), 빈 칸만 채우기는 사람마다 바뀌는 칸 수(changes [{userId, changedCells}]). summary.relaxed는 그 계산이 푼 조건. 게시하면 고르지 않은 대안은 지워진다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `candidateId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "name": "string",
  "photoUrl": "string",
  "userId": "string(uuid)"
}
```
응답 404 (그 근무표의 대안이 아니거나 지웠다 (ROSTER_CANDIDATE_NOT_FOUND)):
```json
{
  "name": "string",
  "photoUrl": "string",
  "userId": "string(uuid)"
}
```

## POST /v1/rosters/{rosterId}/candidates/{candidateId}/apply-fill
빈 칸만 채우기 적용
인증: 필요 (Bearer)

빈 칸만 채우기(FILL)의 대안을 다듬기에 적용한다 — 정한 칸은 표시(출처·이번만 허용·조건 무시)를 그대로 두고 새 칸은 SOLVER. 계산한 뒤 다듬기가 바뀌었으면 409 ROSTER_DRAFT_CHANGED(다시 계산). 한 번만. 응답은 근무표 전체(GET /v1/rosters/{id}와 같다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `candidateId` (path, 필수): string(uuid)

응답 200 (적용한 뒤의 근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (ROSTER_CANDIDATE_NOT_FOUND):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (ROSTER_NOT_EDITING · ROSTER_CANDIDATE_NOT_CHOOSABLE(빈 칸만 채우기가 아니거나 이미 적용) · ROSTER_DRAFT_CHANGED):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/candidates/{candidateId}/choose
대안 고르기
인증: 필요 (Bearer)

대안 다섯(FULL)의 대안으로 다듬기를 통째로 바꾼다(출처 SOLVER) — 근무표는 EDITING(게시된 근무표는 PUBLISHED 그대로).
CHOOSING·EDITING·PUBLISHED에서. 다듬기에서 직접 고친 칸(MANUAL)이 사라지게 되면 discardEdits: true가
있어야 한다(409 ROSTER_DRAFT_HAS_EDITS, details [{manualCells}]) — 대안이 그 칸을 그대로 담고 있으면(직접 고친 칸 남기기)
묻지 않고 그 칸은 MANUAL로 남는다. 그사이 빠진 멤버·할 수 없게 된 포지션·"안 돼요"가 된 날의 칸은 넣지 않는다.
게시된 적이 있는 근무표는 오늘(근무표 시간대)부터만 바꾼다 — 지난날의 칸은 다듬기 그대로다(빈 칸만 채우기 적용·되돌리기도).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `candidateId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "discardEdits": "boolean"
}
```

응답 200 (근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (ROSTER_CANDIDATE_NOT_FOUND):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (ROSTER_CANDIDATE_NOT_CHOOSABLE(대안 다섯의 대안이 아니거나 고를 수 없는 상태) · ROSTER_DRAFT_HAS_EDITS):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/candidates/{candidateId}/undo-fill
빈 칸만 채우기 되돌리기
인증: 필요 (Bearer)

적용하기 전의 다듬기로 되돌린다 — 한 번, 적용한 직후의 다듬기 그대로일 때만(아니면 409 ROSTER_FILL_NOT_UNDOABLE). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `candidateId` (path, 필수): string(uuid)

응답 200 (되돌린 뒤의 근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (ROSTER_NOT_EDITING · ROSTER_FILL_NOT_UNDOABLE):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/close-requests
지금 근무표 만들기(신청 닫기)
인증: 필요 (Bearer)

받는 중(REQUESTING)을 마감 전에 닫고 대안 고르기(CHOOSING)로. 보내지 않은 사람은 모든 날이 괜찮은 것으로 본다. 닫으면 계산(대안 다섯, FULL)이 저절로 실린다(Q4) — 신청 때문에 그날 칸을 채울 사람이 모자라면 계산하지 않고 outcome SHORTAGE인 계산을 적는다(화면 4-1 ②). 계산 중·실패는 근무표 상태가 아니라 GET /solve-runs/latest가 말한다. 이미 닫았으면 그대로 돌려준다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (근무표 전체(status CHOOSING)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (ROSTER_NOT_REQUESTS_MODE · ROSTER_NOT_REQUESTING):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /v1/rosters/{rosterId}/day
게시된 근무표의 하루 근무
인증: 필요 (Bearer)

근무 시간대마다 그날 근무하는 사람. date를 비우면 근무하는 곳(근무표 시간대)의 오늘. 보는 사람은 게시된 근무표 전체와 같다. 사람 줄의 name·photoUrl은 근무할 멤버가 볼 때 차단 관계인 사람(어느 쪽이든)이면 비고 칸·사람 수는 그대로다 — 모임장에게는 늘 있다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `date` (query, 선택): string(date)

응답 200 (조회 성공):
```json
{
  "date": "string(date)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "headcount": "...",
      "name": "...",
      "people": "...",
      "shiftId": "..."
    }
  ]
}
```
응답 404 (없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND)):
```json
{
  "date": "string(date)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "headcount": "...",
      "name": "...",
      "people": "...",
      "shiftId": "..."
    }
  ]
}
```

## PUT /v1/rosters/{rosterId}/day-demands/{date}
특정 날 인원 바꾸기
인증: 필요 (Bearer)

만드는 중·대안 고르기(CHOOSING — 신청 때문에 부족한 날의 인원을 줄여 푼다)·다듬기·게시 뒤 편집(PUBLISHED)에서. 그날의 칸(shiftId × positionId, count 0~99)을 통째로 바꾼다. 비우면 그날은 근무 규칙 그대로다. 근무 규칙(틀)은 바뀌지 않는다. 게시된 적이 있는 근무표의 지난날(근무표 시간대의 오늘보다 앞선 날)은 바꾸지 않는다(409 ROSTER_DAY_PASSED) — 오늘은 바꿀 수 있다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

요청 본문:
```json
{
  "entries": [
    {
      "count": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ]
}
```

응답 200 (그날의 특정 날 인원):
```json
[
  {
    "count": "integer(int32)",
    "date": "string(date)",
    "positionId": "string",
    "shiftId": "string"
  }
]
```
응답 400 (ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION):
```json
[
  {
    "count": "integer(int32)",
    "date": "string(date)",
    "positionId": "string",
    "shiftId": "string"
  }
]
```
응답 409 (만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE) · 지난날 (code ROSTER_DAY_PASSED)):
```json
[
  {
    "count": "integer(int32)",
    "date": "string(date)",
    "positionId": "string",
    "shiftId": "string"
  }
]
```

## PUT /v1/rosters/{rosterId}/guest-pairs
임시 멤버가 든 근무 짝 바꾸기
인증: 필요 (Bearer)

임시 멤버가 든 짝 전부를 보낸 것으로 통째로 바꾼다 — 이 근무표에만 저장된다. 회원끼리 짝은 바뀌지 않는다(근무 규칙에서 정한다). 보낸 짝마다 하나 이상이 임시 멤버여야 하고, 사람은 userId(회원) 또는 memberId(근무 멤버 번호)로 지금 근무할 멤버만 가리킨다. 회원끼리 짝 뒤에 보낸 차례대로 붙고, 합쳐 20개까지. 같은 상태 규칙. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "pairs": [
    {
      "first": "...",
      "from": "...",
      "hard": "...",
      "kind": "...",
      "second": "...",
      "to": "..."
    }
  ]
}
```

응답 200 (바꾼 뒤의 근무표(rules.pairs)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (근무할 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 임시 멤버가 없는 짝·사람이 없거나 같음·기간 거꾸로 (ROSTER_RULES_INVALID_PAIR) · 20개 넘음(ROSTER_RULES_TOO_MANY_PAIRS)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/guests
임시 멤버 넣기
인증: 필요 (Bearer)

가입하지 않은 사람을 이 근무표에만 이름으로 넣는다(임시 멤버). 근무할 멤버 넣기와 같은 상태(만드는 중·대안 고르기·다듬기·게시 뒤 편집)에서, 상한(근무표 20명·멤버 × 일수)에 회원 멤버와 함께 든다 — 모임 멤버 한도에는 들지 않는다. 이름은 앞뒤 빈칸을 뗀 1~20자이고 이 근무표의 임시 멤버끼리 겹치지 않는다(회원 멤버와 같은 이름은 된다). 게시된 근무표에서 뺀 같은 이름의 임시 멤버가 빠진 줄로 남아 있으면 그 줄을 되살린다. 임시 멤버에게는 캘린더 일정·알림·근무 바꾸기·물어보기가 없다. 응답의 userId는 근무 멤버 번호(memberId와 같다)이고 guest=true. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "name": "string",
  "positionIds": [
    "string"
  ],
  "weeklyMaxDays": "integer(int32)"
}
```

응답 201 (넣은 임시 멤버):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 400 (ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG · ROSTER_DUPLICATE_GUEST_NAME · ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_INVALID_WEEKLY_MAX · ROSTER_UNKNOWN_POSITION):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 409 (만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```

## PUT /v1/rosters/{rosterId}/guests/{memberId}
임시 멤버 고치기
인증: 필요 (Bearer)

이름·가능한 포지션·주간 최대 근무일수를 통째로 바꾼다. 들어온 때(joined)는 그대로다. 같은 상태 규칙. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `memberId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "name": "string",
  "positionIds": [
    "string"
  ],
  "weeklyMaxDays": "integer(int32)"
}
```

응답 200 (고친 임시 멤버):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 400 (근무하는 이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST) · ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG · ROSTER_DUPLICATE_GUEST_NAME · ROSTER_INVALID_WEEKLY_MAX · ROSTER_UNKNOWN_POSITION):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 409 (만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```

## DELETE /v1/rosters/{rosterId}/guests/{memberId}
임시 멤버 빼기
인증: 필요 (Bearer)

근무할 멤버 빼기와 같은 길이다. 게시 전이면 줄·칸·신청·그 사람이 든 근무 짝이 사라진다. 게시된 적이 있으면 줄은 left=true·removed=true(이름 그대로)로 남아 지난날의 칸만 남고 오늘부터의 칸이 빈다. 캘린더 일정·알림은 없다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `memberId` (path, 필수): string(uuid)

응답 204: 뺐다
응답 400: 이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST — DELETE /members/{userId}로)
응답 409: 만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)

## GET /v1/rosters/{rosterId}/me
내 근무 요약
인증: 필요 (Bearer)

게시된 revision으로 센 내 근무 — 날 수·근무 시간(휴게 제외)·주말 날 수와 근무할 멤버 평균·야간 수, 신청 반영(requestsMet/requestsTotal — 휴무 희망·원해요)과 못 들어준 신청(unmet: date·kind·shiftId(원해요만)·reason — 서버가 만든 한 문장, 수만 말한다). 근무할 멤버만(모임장도 근무하지 않으면 404).

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "nightShifts": "integer(int32)",
  "requestsMet": "integer(int32)",
  "requestsTotal": "integer(int32)",
  "teamAverageWeekendDays": "number(double)",
  "unmet": [
    {
      "date": "...",
      "kind": "...",
      "reason": "...",
      "shiftId": "..."
    }
  ],
  "weekendDays": "integer(int32)",
  "workDays": "integer(int32)",
  "workedMinutes": "integer(int32)"
}
```
응답 404 (없거나 볼 수 없는 근무표, 근무할 멤버가 아니다 (ROSTER_NOT_FOUND)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "nightShifts": "integer(int32)",
  "requestsMet": "integer(int32)",
  "requestsTotal": "integer(int32)",
  "teamAverageWeekendDays": "number(double)",
  "unmet": [
    {
      "date": "...",
      "kind": "...",
      "reason": "...",
      "shiftId": "..."
    }
  ],
  "weekendDays": "integer(int32)",
  "workDays": "integer(int32)",
  "workedMinutes": "integer(int32)"
}
```

## GET /v1/rosters/{rosterId}/members/{memberId}/conversion
회원으로 전환해 보기
인증: 필요 (Bearer)

임시 멤버를 이 모임 멤버로 전환하면 어떻게 되는지 — 쓰지 않는다. 확인 창의 수: 오늘 이후 근무 수(upcomingShifts, 게시됐으면 캘린더에 추가하고 알림), 이전 근무 수(pastShifts, 기록으로 함께 옮김), 대상 회원의 게시된 앞뒤 근무표와 이어 세면 새로 생기는 조건 위반(violations). 전환은 violations 수를 seenViolations로 보낸다. 막는 규칙은 전환과 같다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `memberId` (path, 필수): string(uuid)
- `targetUserId` (query, 필수): string(uuid)

응답 200 (전환해 본 결과):
```json
{
  "pastShifts": "integer(int32)",
  "published": "boolean",
  "upcomingShifts": "integer(int32)",
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```
응답 400 (근무하는 임시 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER · ROSTER_NOT_GUEST) · 대상이 모임 멤버가 아님(ROSTER_NOT_TEAM_MEMBER) · 대상이 이미 이 근무표에 있음 — 빠진 줄 포함(ROSTER_ALREADY_ROSTER_MEMBER)):
```json
{
  "pastShifts": "integer(int32)",
  "published": "boolean",
  "upcomingShifts": "integer(int32)",
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```
응답 409 (근무표 기간이 끝남(ROSTER_ENDED) · 근무표를 계산하는 중(ROSTER_SOLVING)):
```json
{
  "pastShifts": "integer(int32)",
  "published": "boolean",
  "upcomingShifts": "integer(int32)",
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```

## POST /v1/rosters/{rosterId}/members/{memberId}/convert
회원으로 전환
인증: 필요 (Bearer)

임시 멤버를 이 근무표에 없는 모임 멤버로 전환한다(한 트랜잭션). 근무 멤버 번호(memberId)는 그대로이고 칸·신청·근무 짝은 고치지 않는다 — 임시 멤버 이름은 사라지고 그 회원의 칸이 된다. 근무표 마지막 날까지(신청 받는 중 포함) 된다. 게시된 근무표면 오늘(근무표 시간대) 이후 칸만 그 회원의 캘린더에 근무 일정을 만들고 알림을 한 번 보낸다(오늘 이후 근무가 없으면 알리지 않는다). 이전 칸은 기록만 옮긴다. 게시 전이면 일정·알림이 없다. 새로 생기는 조건 위반은 seenViolations와 같아야 하고, 그 칸에는 forced(조건 어김) 표시가 남는다. 근무 규칙에서 그 회원이 든 짝 중 상대도 지금 근무할 회원 멤버인 것을 다시 담는다. 같은 요청을 다시 보내면 아무것도 하지 않고 지금 근무표를 준다(알림도 다시 가지 않는다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `memberId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "seenViolations": "integer(int32)",
  "targetUserId": "string(uuid)"
}
```

응답 200 (전환한 뒤의 근무표):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (근무하는 임시 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER · ROSTER_NOT_GUEST) · 대상이 모임 멤버가 아님(ROSTER_NOT_TEAM_MEMBER) · 대상이 이미 이 근무표에 있음 — 빠진 줄 포함(ROSTER_ALREADY_ROSTER_MEMBER)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (근무표 기간이 끝남(ROSTER_ENDED) · 근무표를 계산하는 중(ROSTER_SOLVING) · 새로 생기는 조건 위반 수가 seenViolations와 다름(ROSTER_CONVERSION_UNCONFIRMED — details에 지금 위반, 다듬기 경고의 violations와 같은 모양)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## PUT /v1/rosters/{rosterId}/members/{userId}
근무할 멤버 넣기·바꾸기
인증: 필요 (Bearer)

만드는 중·대안 고르기(CHOOSING — 신청 때문에 부족한 칸을 멤버를 더해 푼다)·다듬기·게시 뒤 편집(PUBLISHED)에서. 없으면 넣고(다듬기에서 넣으면 joined ADDED_LATER), 있으면 포지션·한 주 최대만 바꾼다. 모임을 떠나 left로 남은 줄이면 되살린다(다음 게시에 "올라왔어요"). 상한(20명·멤버 × 일수 1,240)은 지금 근무하는 멤버로 근무표를 잠그고 센다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "positionIds": [
    "string"
  ],
  "weeklyMaxDays": "integer(int32)"
}
```

응답 200 (넣은 멤버):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 400 (ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_INVALID_WEEKLY_MAX · ROSTER_UNKNOWN_POSITION):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```
응답 409 (만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)):
```json
{
  "blocked": "boolean",
  "guest": "boolean",
  "joined": "START | ADDED_LATER",
  "left": "boolean",
  "memberId": "string(uuid)",
  "name": "string",
  "photoUrl": "string",
  "positionIds": [
    "string"
  ],
  "removed": "boolean",
  "userId": "string(uuid)",
  "weeklyMaxDays": "integer(int32)"
}
```

## DELETE /v1/rosters/{rosterId}/members/{userId}
근무할 멤버 빼기
인증: 필요 (Bearer)

만드는 중·대안 고르기·다듬기·게시 뒤 편집(PUBLISHED)에서. 그 사람의 다듬기 칸이 빈 칸이 된다(부족 경고로). 게시된 적이 있는 근무표면 지난날(근무표 시간대의 오늘보다 앞선 날)의 칸은 남는다 — 줄은 left=true·removed=true(이름은 그대로, "근무표에서 빠짐")로 남고 오늘부터의 칸만 빈다(이미 빠진 줄이면 그대로). 그 사람이 나중에 모임을 떠나면 removed=false("탈퇴한 멤버")가 된다. 다시 넣으면 둘 다 거짓. 그리고 그 사람의 앞으로 근무를 바로 지우고 "빠졌어요"를 알린다(열쇠 team:roster:{id}:rev:{n}:removed:{user} — 다시 넣어 같은 revision을 게시하면 "올라왔어요"가 간다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 204: 뺐다
응답 400: 근무할 멤버가 아님 (code ROSTER_NOT_ROSTER_MEMBER)
응답 409: 만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)

## POST /v1/rosters/{rosterId}/open-requests
신청 받기 시작
인증: 필요 (Bearer)

만드는 중(DRAFT)인 신청 받기 근무표를 받는 중(REQUESTING)으로. /start와 같은 사전 점검을 지나야 한다(409
ROSTER_PRECHECK_FAILED + details). 마감은 지금보다 뒤, 첫날 0시(근무표 시간대)보다 앞이어야 한다. 근무할 멤버(모임장
빼고)에게 "{모임} {근무표} 신청을 받고 있어요. {M월 d일(E) HH:mm}까지 신청해 주세요."(열쇠
team:roster:{id}:requests-open:{user}). 이미 받는 중이면 그대로 돌려준다(알림 없음).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (근무표 전체(status REQUESTING)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (ROSTER_INVALID_DEADLINE · ROSTER_TIMEZONE_REQUIRED):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (ROSTER_NOT_REQUESTS_MODE(직접 배정) · ROSTER_NOT_CHANGEABLE(만드는 중이 아니다) · ROSTER_PRECHECK_FAILED):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /v1/rosters/{rosterId}/precheck
사전 점검
인증: 필요 (Bearer)

배정하기 전에 숫자로 보이는 부족(화면 4-1 ①). 셋 다 필요조건만 본다 — 모자라면 어떻게 짜도 모자라지만 통과했다고 짤 수
있다는 뜻은 아니다. weeks: 주마다 필요한 근무 수 vs 멤버들의 한 주 최대 합(하루 한 근무가 꺼져 있으면 하루 근무 시간대
수만큼). positions: 포지션마다 가장 많이 필요한 날의 인원 vs 할 수 있는 사람, 가장 빠듯한 주의 필요 수 vs 할 수 있는 사람의
한 주 최대 합. nights: 달마다 필요한 야간 수 vs 야간을 할 수 있는 사람 × 한 달 최대 야간(기간 안 날 수까지).
days: 신청 때문에 생긴 부족(화면 4-1 ②) — 날마다 칸마다 필요 인원(needed) vs "안 돼요"가 아니고 그 포지션을 할 수 있는
근무할 멤버(available). days는 shortage에 들지 않는다(다음 단계를 막지 않는다).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "days": [
    {
      "available": "...",
      "date": "...",
      "needed": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "nights": [
    {
      "capacity": "...",
      "from": "...",
      "month": "...",
      "nightCapableMembers": "...",
      "nightsNeeded": "...",
      "perMemberMax": "...",
      "shortage": "...",
      "to": "..."
    }
  ],
  "positions": [
    {
      "capableMembers": "...",
      "peakCapacity": "...",
      "peakDate": "...",
      "peakDemand": "...",
      "positionId": "...",
      "shortage": "...",
      "weekCapacity": "...",
      "weekRequired": "...",
      "worstWeekStart": "..."
    }
  ],
  "shortage": "boolean",
  "weeks": [
    {
      "capacity": "...",
      "from": "...",
      "required": "...",
      "shortage": "...",
      "to": "...",
      "weekStart": "..."
    }
  ]
}
```

## POST /v1/rosters/{rosterId}/publish
근무표 게시
인증: 필요 (Bearer)

다듬기 revision(publishedRevision + 1)을 게시한다. 게시 뒤 편집도 같은 길이다 — 칸 바꾸기·멤버 넣고 빼기는 게시된
근무표(PUBLISHED)에서도 되고 다음 revision에 쓰이며, 다시 게시하면 두 revision의 차이만 멤버 캘린더에 반영된다.
**허용되지 않은 경고가 있으면 confirmedOpenWarnings에 확인 창이 보여 준 수를 실어야 한다** — 서버가 다시 센 수와
다르면(그사이 다듬기가 바뀌었다) 409이고 details[0].openWarnings가 지금 수다. 경고가 없으면 비워도 된다.
timezone(IANA)은 처음 게시에만 필요하고 그 뒤로는 바뀌지 않는다(근무 시각을 이 시간대로 읽는다).
칸 하나 = 그 멤버 한 사람만의 모임 일정(성격 PLAIN, 일정 응답의 team.shift에 근무 표시). 근무할 멤버(모임장 제외)에게
한 번씩 알림이 간다 — 처음 든 멤버 "올라왔어요", 근무가 바뀐 멤버 "바뀌었어요", 빠진 멤버 "빠졌어요". 알림은 일의
알림이라 차단 관계를 보지 않는다. 근무 일정에는 근무표의 장소·메모·미리 알림이 실린다. 그대로인 칸도 이어진 근무 일정이
지워졌으면(빠졌다 다시 든 멤버) 새로 만든다. removedShifts는 이 게시가 지운 것만 센다.
다시 게시할 때 지난날(근무표 시간대의 오늘보다 앞선 날)은 근무 일정을 만들지도 고치지도 지우지도 않고 "바뀌었어요"에도 들지
않는다 — 오늘이던 날에 고친 칸이 게시 전에 지난날이 되면 그날은 게시된 칸으로 돌아간다(확인 수는 모임장이 본 다듬기로 센다).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "confirmedOpenWarnings": "integer(int32)",
  "timezone": "string"
}
```

응답 200 (게시 결과):
```json
{
  "createdShifts": "integer(int32)",
  "draftRevision": "integer(int32)",
  "id": "string(uuid)",
  "notifiedMembers": "integer(int32)",
  "openWarnings": "integer(int32)",
  "publishedRevision": "integer(int32)",
  "removedShifts": "integer(int32)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "timezone": "string",
  "updatedShifts": "integer(int32)"
}
```
응답 400 (ROSTER_TIMEZONE_REQUIRED · ROSTER_INVALID_TIMEZONE):
```json
{
  "createdShifts": "integer(int32)",
  "draftRevision": "integer(int32)",
  "id": "string(uuid)",
  "notifiedMembers": "integer(int32)",
  "openWarnings": "integer(int32)",
  "publishedRevision": "integer(int32)",
  "removedShifts": "integer(int32)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "timezone": "string",
  "updatedShifts": "integer(int32)"
}
```
응답 409 (다듬기·게시 뒤 편집이 아니다 (ROSTER_NOT_PUBLISHABLE) · 경고 수 확인이 없거나 다르다 (ROSTER_WARNINGS_UNCONFIRMED) · 근무가 모임이 끝나는 때보다 뒤 (TEAM_SCHEDULE_AFTER_END)):
```json
{
  "createdShifts": "integer(int32)",
  "draftRevision": "integer(int32)",
  "id": "string(uuid)",
  "notifiedMembers": "integer(int32)",
  "openWarnings": "integer(int32)",
  "publishedRevision": "integer(int32)",
  "removedShifts": "integer(int32)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "timezone": "string",
  "updatedShifts": "integer(int32)"
}
```

## GET /v1/rosters/{rosterId}/published
게시된 근무표 전체
인증: 필요 (Bearer)

게시된 revision의 표. 모임장과 그 근무표의 근무할 멤버만 — 근무하지 않는 모임 멤버·빠진 멤버는 404. 다듬는 중인 다음 revision은 보이지 않는다. 모임을 떠난 멤버는 members[]에 left=true·removed=false(이름·사진 없음 — "탈퇴한 멤버"), 게시된 근무표에서 모임장이 뺀 멤버는 left=true·removed=true(이름·사진·blocked는 빠지지 않은 줄과 같은 규칙 — "근무표에서 빠짐")로 남고 떠나기(빠지기) 전 날의 칸만 남는다. rules는 모임장에게 전부, 근무할 멤버에게는 positions·shifts·demand만(conditions·pairs 빈 목록). 사람 줄의 name·photoUrl은 근무할 멤버가 볼 때 차단 관계인 사람(어느 쪽이든)이면 비고 칸·사람 수는 그대로다 — 모임장에게는 늘 있다. rules.swap(근무 바꾸기 묶음: enabled·ownerApproval·lockHours)은 모두에게 있다. assignments[]에는 근무 바꾸기가 달린다 — swap {id, kind, status, counterpartId, counterpartName?}는 그 칸에 진행 중인 바꾸기(그 요청의 요청한 사람·상대·모임장에게만, counterpartName은 차단 관계면 빈다), swappedBy {id, kind, requesterId, targetId, appliedAt}는 근무 바꾸기로 바뀐 칸("바뀐 칸" 테두리, 표를 보는 사람 모두에게).

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "swap": "...",
      "swappedBy": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND) · 모임이 보이지 않는다 (TEAM_NOT_FOUND)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "swap": "...",
      "swappedBy": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "timezone": "string",
  "title": "string"
}
```
응답 409 (모임장에게 아직 게시 전 (ROSTER_NOT_PUBLISHED)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "swap": "...",
      "swappedBy": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "timezone": "string",
  "title": "string"
}
```

## POST /v1/rosters/{rosterId}/published-cells
게시본의 칸 바꾸기
인증: 필요 (Bearer)

게시된 근무표에서 칸 바꾸기 카드의 [수정하기]로 연 다듬기의 [저장] — 그 칸만 게시본에 바로 반영하고 바뀐 사람에게만 알린다(카드를
누를 때와 같은 동작·같은 검사). 모임장이 다듬던 다른 칸은 초안에 남는다. 같은 사람 × 날을 초안에서 이미 다르게 고쳐 뒀으면 초안은
그대로 두고 draftKept가 참이다. removed는 지금 게시본에 있는 칸이어야 하고, added는 칠하기와 같은 검사(근무할 멤버·기간·
근무·포지션·‘안 돼요’·겹침)를 지난다. 지난날(근무표 시간대의 오늘보다 앞선 날)이 하나라도 들면 통째로 409 ROSTER_DAY_PASSED.
반드시 지킬 조건을 어기면 forced가 참일 때만 반영하고 어기는 칸에 "조건 어김" 표시가 남는다(어김은 경고 수에 그대로 든다).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "added": [
    {
      "date": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "..."
    }
  ],
  "forced": "boolean",
  "removed": [
    {
      "date": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "..."
    }
  ]
}
```

응답 200 (반영한 결과와 다듬기 경고):
```json
{
  "draftKept": "boolean",
  "published": "boolean",
  "publishedRevision": "integer(int32)",
  "warnings": {
    "openWarnings": "integer(int32)",
    "shortages": [
      "..."
    ],
    "tallies": [
      "..."
    ],
    "violations": [
      "..."
    ]
  }
}
```
응답 400 (ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_POSITION_NOT_ALLOWED · ROSTER_TOO_MANY_CHANGES · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION · ROSTER_MEMBER_UNAVAILABLE):
```json
{
  "draftKept": "boolean",
  "published": "boolean",
  "publishedRevision": "integer(int32)",
  "warnings": {
    "openWarnings": "integer(int32)",
    "shortages": [
      "..."
    ],
    "tallies": [
      "..."
    ],
    "violations": [
      "..."
    ]
  }
}
```
응답 409 (게시되지 않은 근무표 (code ROSTER_NOT_PUBLISHED) · 지난날이 들었다 (code ROSTER_DAY_PASSED) · 그사이 근무표가 바뀌었다 (code ROSTER_CELLS_CHANGED) · 조건을 어기는데 forced가 아니다 (code ROSTER_EDIT_BREAKS_CONDITIONS, details = 어김 줄)):
```json
{
  "draftKept": "boolean",
  "published": "boolean",
  "publishedRevision": "integer(int32)",
  "warnings": {
    "openWarnings": "integer(int32)",
    "shortages": [
      "..."
    ],
    "tallies": [
      "..."
    ],
    "violations": [
      "..."
    ]
  }
}
```

## GET /v1/rosters/{rosterId}/requests
신청 현황(모임장)
인증: 필요 (Bearer)

지금 근무할 멤버마다 보낸 때와 표시별 수·원하는 근무 수·하고 싶은 말. 모임장은 차단 관계여도 이름·사진을 본다. 임시 멤버도 줄에 든다(guest=true, userId = memberId, 이름은 근무표의 이름) — 모임장이 대신 입력하고 submittedCount·memberCount에 세지 않는다("아직" 수에 들지 않는다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "deadline": "string(date-time)",
  "memberCount": "integer(int32)",
  "members": [
    {
      "blocked": "...",
      "desiredShiftCount": "...",
      "guest": "...",
      "memberId": "...",
      "name": "...",
      "note": "...",
      "offWishCount": "...",
      "photoUrl": "...",
      "shiftWishCount": "...",
      "submittedAt": "...",
      "unavailableCount": "...",
      "userId": "..."
    }
  ],
  "open": "boolean",
  "submittedCount": "integer(int32)"
}
```
응답 409 (직접 배정 근무표 (ROSTER_NOT_REQUESTS_MODE)):
```json
{
  "deadline": "string(date-time)",
  "memberCount": "integer(int32)",
  "members": [
    {
      "blocked": "...",
      "desiredShiftCount": "...",
      "guest": "...",
      "memberId": "...",
      "name": "...",
      "note": "...",
      "offWishCount": "...",
      "photoUrl": "...",
      "shiftWishCount": "...",
      "submittedAt": "...",
      "unavailableCount": "...",
      "userId": "..."
    }
  ],
  "open": "boolean",
  "submittedCount": "integer(int32)"
}
```

## GET /v1/rosters/{rosterId}/requests/me
내 신청 보기
인증: 필요 (Bearer)

그 근무표의 근무할 멤버(모임장도 근무하면)만, 신청을 연 뒤(REQUESTING·EDITING·PUBLISHED)에만. open은 지금 보낼 수 있는지(받는 중이고 마감 전). limits는 근무 규칙의 신청 상한 — 휴무 희망 최대(조건이 꺼져 있으면 기간 일수), 안 돼요 최대(값이 비었으면 기간의 절반). 보내지 않았으면 request.days가 비고 submittedAt이 없다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND)):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```

## PUT /v1/rosters/{rosterId}/requests/me
내 신청 보내기·고치기
인증: 필요 (Bearer)

신청을 통째로 바꾼다 — 받는 중이고 마감 전에만. 서버가 다시 본다: 날짜는 기간 안·한 날에 하나, 원해요(SHIFT_WISH)는
근무표에 있는 shiftId가 있어야 하고 다른 표시는 shiftId가 없어야 한다, 휴무 희망·안 돼요 수는 상한 안(details
[{limit}]), desiredShiftCount 0~기간 일수, note 200자. 보낸 때(submittedAt)가 적힌다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string"
}
```

응답 200 (보낸 신청):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```
응답 400 (ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT · ROSTER_INVALID_REQUEST · ROSTER_TOO_MANY_OFF_WISHES · ROSTER_TOO_MANY_UNAVAILABLE · ROSTER_INVALID_DESIRED_SHIFT_COUNT · ROSTER_REQUEST_NOTE_TOO_LONG):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND)):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```
응답 409 (마감됐다 (ROSTER_REQUESTS_CLOSED)):
```json
{
  "deadline": "string(date-time)",
  "endDate": "string(date)",
  "limits": {
    "maxOffWishes": "integer(int32)",
    "maxUnavailable": "integer(int32)"
  },
  "open": "boolean",
  "request": {
    "days": [
      "..."
    ],
    "desiredShiftCount": "integer(int32)",
    "note": "string",
    "submittedAt": "string(date-time)"
  },
  "rosterId": "string(uuid)",
  "shifts": [
    {
      "code": "...",
      "color": "...",
      "end": "...",
      "id": "...",
      "name": "...",
      "start": "..."
    }
  ],
  "startDate": "string(date)",
  "teamName": "string",
  "timezone": "string",
  "title": "string"
}
```

## POST /v1/rosters/{rosterId}/requests/remind
아직 안 한 멤버에게 다시 알리기
인증: 필요 (Bearer)

받는 중이고 마감 전에만. 보내지 않은 근무할 회원 멤버(모임장·임시 멤버 빼고)에게 "{모임} {근무표} 신청을 기다리고 있어요. {마감}까지 신청해 주세요." — 한 사람에게 하루(근무표 시간대의 날) 한 번(열쇠 team:roster:{id}:requests-remind:{yyyy-MM-dd}:{user}). remindedCount는 이번에 알린 수다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (알린 수):
```json
{
  "remindedCount": "integer(int32)"
}
```
응답 409 (ROSTER_NOT_REQUESTS_MODE · ROSTER_NOT_REQUESTING · ROSTER_REQUESTS_CLOSED):
```json
{
  "remindedCount": "integer(int32)"
}
```

## PUT /v1/rosters/{rosterId}/requests/{memberId}
임시 멤버의 신청 대신 입력(모임장)
인증: 필요 (Bearer)

멤버의 신청 보내기(PUT /requests/me)와 같은 입력·검사로 임시 멤버의 신청을 통째로 바꾼다 — 모임장만, 임시 멤버만, 받는 중이고 마감 전에만. 대신 입력하지 않은 임시 멤버는 보내지 않은 멤버처럼 모든 날이 괜찮은 것으로 계산한다. 임시 멤버에게는 알림이 없다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `memberId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string"
}
```

응답 200 (바꾼 신청):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```
응답 400 (근무하는 이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST) · 신청 보내기와 같은 검사 (ROSTER_INVALID_REQUEST · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT · ROSTER_TOO_MANY_OFF_WISHES · ROSTER_TOO_MANY_UNAVAILABLE · ROSTER_INVALID_DESIRED_SHIFT_COUNT · ROSTER_REQUEST_NOTE_TOO_LONG)):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```
응답 409 (ROSTER_NOT_REQUESTS_MODE · 받는 중이 아니거나 마감됨(ROSTER_REQUESTS_CLOSED)):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```

## GET /v1/rosters/{rosterId}/requests/{userId}
한 멤버의 신청(모임장)
인증: 필요 (Bearer)

보내지 않았으면 빈 신청이다. 임시 멤버는 userId 자리에 근무 멤버 번호를 보낸다(대신 입력 화면이 지금 신청을 읽는다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```
응답 400 (근무할 멤버가 아니다 (ROSTER_NOT_ROSTER_MEMBER)):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```
응답 409 (직접 배정 근무표 (ROSTER_NOT_REQUESTS_MODE)):
```json
{
  "days": [
    {
      "date": "...",
      "kind": "...",
      "shiftId": "..."
    }
  ],
  "desiredShiftCount": "integer(int32)",
  "note": "string",
  "submittedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/solve-runs
계산 시작
인증: 필요 (Bearer)

kind FULL — 성격 다섯(BALANCED·MOST_REQUESTS·EVEN_COUNTS·EVEN_WEEKENDS·SHORT_RUNS)으로 다섯 번 푼다. 두 성격이 같은 답이면
다음 seed로 다르게 다시. 찾으면 근무표가 CHOOSING으로 간다(게시된 근무표는 PUBLISHED 그대로). keepManual(기본 참)은
다듬기의 직접 고친 칸(MANUAL)을 고정한다. "다른 대안 5개 더 보기"는 seedOffset + 1, "더 오래 찾아보기"는
timeLimitSeconds(대안 하나당, 1~60, 기본 10). allowShortCells는 신청 때문에 부족한 칸의 필요 인원을 이번 계산에서만 할 수
있는 사람 수로 낮춘다. kind FILL — 다듬기의 칸을 고정하고(허용되지 않은 어김이 든 칸은 빼고) 빈 칸만 채운 대안 하나.
다듬기·게시 뒤 편집에서만. kind WHAT_IF — relax {conditionType, value}(value가 비면 그 조건을 끈다; 반드시 지킬 조건만)로
되는지만 짧게 본다(feasible). 다른 계산을 덮지 않고, 한 근무표에 동시에 5개까지. "만들 수 있어요"를 보면 같은 relax로 FULL을
보낸다 — 그 계산에만 쓰고 근무표 규칙은 바꾸지 않는다(대안에 relaxed로 보인다). FILL은 relax를 받지 않는다.
서버가 다시 본다: 모임장 · 상태(만드는 중·신청 받는 중 → 409 ROSTER_NOT_SOLVABLE, CHOOSING의 FILL → ROSTER_NOT_SOLVABLE) ·
사전 점검(409 ROSTER_PRECHECK_FAILED + details, relax가 있으면 푼 규칙으로) · 계산 하나만 — FULL·FILL은 대기·실행 중인 계산을 CANCELLED로 덮는다. 같은 입력·같은 seed로 끝난 계산이 있으면
다시 풀지 않고 결과를 옮긴다. 게시된 적이 있는 근무표는 지난날(근무표 시간대의 오늘보다 앞선 날)을 풀지 않는다 — 다듬기의
그날 칸을 고정된 과거로 두고(연속·휴식·한 주 조건만 이어 센다, 그날의 부족·어김은 고치려 들지 않는다) 대안에 그대로
싣는다. 기간이 다 지난 게시된 근무표는 409 ROSTER_DAY_PASSED.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allowShortCells": "boolean",
  "keepManual": "boolean",
  "kind": "FULL | FILL | WHAT_IF",
  "relax": {
    "conditionType": "WEEKLY_MAX_DAYS | WEEKLY_MIN_DAYS | MAX_CONSECUTIVE_DAYS | MIN_REST_HOURS | WEEKLY_MAX_HOURS | MAX_CONSECUTIVE_NIGHTS | REST_AFTER_NIGHTS | MONTHLY_MAX_NIGHTS | NO_NIGHT_OFF_DAY | ONE_SHIFT_PER_DAY | NO_CLOSE_THEN_OPEN | EVEN_WEEKENDS | EVEN_COUNTS | CARRY_OVER_COUNTS | MAX_OFF_WISHES | MAX_UNAVAILABLE",
    "value": "integer(int32)"
  },
  "seedOffset": "integer(int32)",
  "timeLimitSeconds": "integer(int32)"
}
```

응답 202 (실렸다 — {runId, status: QUEUED}):
```json
{
  "runId": "string(uuid)",
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED"
}
```
응답 400 (ROSTER_INVALID_SOLVE_REQUEST(kind 없음 · 시간 상한 범위 밖 · WHAT_IF에 relax가 없다 · FILL에 relax가 있다) · ROSTER_INVALID_RELAX(반드시 지킬 조건으로 켜져 있지 않다) · ROSTER_RULES_CONDITION_VALUE_OUT_OF_RANGE):
```json
{
  "runId": "string(uuid)",
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED"
}
```
응답 409 (ROSTER_NOT_SOLVABLE · ROSTER_PRECHECK_FAILED · ROSTER_TOO_MANY_RUNS(WHAT_IF 5개가 이미 돈다) · ROSTER_DAY_PASSED(게시된 근무표의 기간이 다 지났다)):
```json
{
  "runId": "string(uuid)",
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED"
}
```

## GET /v1/rosters/{rosterId}/solve-runs/latest
가장 최근 계산
인증: 필요 (Bearer)

kind(기본 FULL, FILL도 된다)의 가장 최근 계산 — 카드와 대안 고르기가 읽는다(카드는 FULL만 본다). WHAT_IF는 묻지 않는다. 모양은 계산 하나와 같다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `kind` (query, 선택): FULL | FILL | WHAT_IF

응답 200 (조회 성공):
```json
{
  "candidates": [
    {
      "candidateId": "...",
      "character": "...",
      "countSpread": "...",
      "maxConsecutive": "...",
      "relaxed": "...",
      "requestsMetPercent": "...",
      "violations": "...",
      "weekendSpread": "..."
    }
  ],
  "conflict": {
    "conditions": [
      "..."
    ],
    "summary": "string"
  },
  "elapsedMs": "integer(int64)",
  "failure": "string",
  "feasible": "boolean",
  "kind": "FULL | FILL | WHAT_IF",
  "outcome": "FOUND | PROVEN_IMPOSSIBLE | TIMED_OUT | SHORTAGE",
  "relaxed": {
    "conditionType": "WEEKLY_MAX_DAYS | WEEKLY_MIN_DAYS | MAX_CONSECUTIVE_DAYS | MIN_REST_HOURS | WEEKLY_MAX_HOURS | MAX_CONSECUTIVE_NIGHTS | REST_AFTER_NIGHTS | MONTHLY_MAX_NIGHTS | NO_NIGHT_OFF_DAY | ONE_SHIFT_PER_DAY | NO_CLOSE_THEN_OPEN | EVEN_WEEKENDS | EVEN_COUNTS | CARRY_OVER_COUNTS | MAX_OFF_WISHES | MAX_UNAVAILABLE",
    "value": "integer(int32)"
  },
  "runId": "string(uuid)",
  "seedOffset": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED",
  "timeLimitSeconds": "integer(int32)"
}
```
응답 404 (계산이 없다 (ROSTER_RUN_NOT_FOUND)):
```json
{
  "candidates": [
    {
      "candidateId": "...",
      "character": "...",
      "countSpread": "...",
      "maxConsecutive": "...",
      "relaxed": "...",
      "requestsMetPercent": "...",
      "violations": "...",
      "weekendSpread": "..."
    }
  ],
  "conflict": {
    "conditions": [
      "..."
    ],
    "summary": "string"
  },
  "elapsedMs": "integer(int64)",
  "failure": "string",
  "feasible": "boolean",
  "kind": "FULL | FILL | WHAT_IF",
  "outcome": "FOUND | PROVEN_IMPOSSIBLE | TIMED_OUT | SHORTAGE",
  "relaxed": {
    "conditionType": "WEEKLY_MAX_DAYS | WEEKLY_MIN_DAYS | MAX_CONSECUTIVE_DAYS | MIN_REST_HOURS | WEEKLY_MAX_HOURS | MAX_CONSECUTIVE_NIGHTS | REST_AFTER_NIGHTS | MONTHLY_MAX_NIGHTS | NO_NIGHT_OFF_DAY | ONE_SHIFT_PER_DAY | NO_CLOSE_THEN_OPEN | EVEN_WEEKENDS | EVEN_COUNTS | CARRY_OVER_COUNTS | MAX_OFF_WISHES | MAX_UNAVAILABLE",
    "value": "integer(int32)"
  },
  "runId": "string(uuid)",
  "seedOffset": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED",
  "timeLimitSeconds": "integer(int32)"
}
```

## GET /v1/rosters/{rosterId}/solve-runs/{runId}
계산 하나
인증: 필요 (Bearer)

status QUEUED·RUNNING이면 "근무표를 만들고 있어요…". DONE이면 outcome — FOUND(candidates), PROVEN_IMPOSSIBLE(conflict
{conditions [{type, value, label, relaxable, suggestedValue}], summary}; relaxable이면 relax {conditionType: type,
value: suggestedValue}로 WHAT_IF를 보낸다 — 풀어 볼 값은 서버가 고른다; 부딪힌 조건을 증명했을 때만이라 conditions는 비지
않는다), TIMED_OUT(시간 안에 못 찾았거나 답 없음을 시간 안에 설명하지 못했다 — 조건에 가장 부합한 근무표 하나,
violations > 0 — 고르면 어긴 칸이 다듬기 경고로 남는다), SHORTAGE(shortages, 풀이기를 돌리지
않았다). WHAT_IF는 feasible만. FAILED면 failure("지금은 근무표를 만들지 못했어요. 잠시 후 다시 계산해 주세요.").
CANCELLED는 새 계산이 덮었다. seedOffset·timeLimitSeconds·relaxed는 요청한 값이다.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 404 ROSTER_NOT_FOUND는 근무표 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `runId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "candidates": [
    {
      "candidateId": "...",
      "character": "...",
      "countSpread": "...",
      "maxConsecutive": "...",
      "relaxed": "...",
      "requestsMetPercent": "...",
      "violations": "...",
      "weekendSpread": "..."
    }
  ],
  "conflict": {
    "conditions": [
      "..."
    ],
    "summary": "string"
  },
  "elapsedMs": "integer(int64)",
  "failure": "string",
  "feasible": "boolean",
  "kind": "FULL | FILL | WHAT_IF",
  "outcome": "FOUND | PROVEN_IMPOSSIBLE | TIMED_OUT | SHORTAGE",
  "relaxed": {
    "conditionType": "WEEKLY_MAX_DAYS | WEEKLY_MIN_DAYS | MAX_CONSECUTIVE_DAYS | MIN_REST_HOURS | WEEKLY_MAX_HOURS | MAX_CONSECUTIVE_NIGHTS | REST_AFTER_NIGHTS | MONTHLY_MAX_NIGHTS | NO_NIGHT_OFF_DAY | ONE_SHIFT_PER_DAY | NO_CLOSE_THEN_OPEN | EVEN_WEEKENDS | EVEN_COUNTS | CARRY_OVER_COUNTS | MAX_OFF_WISHES | MAX_UNAVAILABLE",
    "value": "integer(int32)"
  },
  "runId": "string(uuid)",
  "seedOffset": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED",
  "timeLimitSeconds": "integer(int32)"
}
```
응답 404 (그 근무표의 계산이 아니다 (ROSTER_RUN_NOT_FOUND)):
```json
{
  "candidates": [
    {
      "candidateId": "...",
      "character": "...",
      "countSpread": "...",
      "maxConsecutive": "...",
      "relaxed": "...",
      "requestsMetPercent": "...",
      "violations": "...",
      "weekendSpread": "..."
    }
  ],
  "conflict": {
    "conditions": [
      "..."
    ],
    "summary": "string"
  },
  "elapsedMs": "integer(int64)",
  "failure": "string",
  "feasible": "boolean",
  "kind": "FULL | FILL | WHAT_IF",
  "outcome": "FOUND | PROVEN_IMPOSSIBLE | TIMED_OUT | SHORTAGE",
  "relaxed": {
    "conditionType": "WEEKLY_MAX_DAYS | WEEKLY_MIN_DAYS | MAX_CONSECUTIVE_DAYS | MIN_REST_HOURS | WEEKLY_MAX_HOURS | MAX_CONSECUTIVE_NIGHTS | REST_AFTER_NIGHTS | MONTHLY_MAX_NIGHTS | NO_NIGHT_OFF_DAY | ONE_SHIFT_PER_DAY | NO_CLOSE_THEN_OPEN | EVEN_WEEKENDS | EVEN_COUNTS | CARRY_OVER_COUNTS | MAX_OFF_WISHES | MAX_UNAVAILABLE",
    "value": "integer(int32)"
  },
  "runId": "string(uuid)",
  "seedOffset": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "status": "QUEUED | RUNNING | DONE | FAILED | CANCELLED",
  "timeLimitSeconds": "integer(int32)"
}
```

## POST /v1/rosters/{rosterId}/start
다듬기 시작(직접 배정의 "다음")
인증: 필요 (Bearer)

만드는 중(DRAFT) → 다듬기(EDITING). 이미 다듬기면 그대로 돌려준다. **사전 점검에서 모자람이 하나라도 있으면 막는다**(서버가 같은 산수로 다시 센다 — 앱이 버튼을 꺼 두는 것을 믿지 않는다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 409 (신청 받기 근무표 — POST /open-requests를 쓴다 (code ROSTER_REQUESTS_NOT_AVAILABLE) · 이미 지난 상태 (ROSTER_NOT_CHANGEABLE) · 사전 점검 모자람 (ROSTER_PRECHECK_FAILED, details[0]는 GET /precheck와 같은 모양)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /v1/rosters/{rosterId}/swap-candidates
근무 바꾸기 후보
인증: 필요 (Bearer)

내 근무(date·shiftId — 게시된 내 칸) 하나를 바꿀 후보. kind=SWAP이면 같은 근무표의 다른 멤버 칸(to)마다, GIVE·OPEN_CALL이면
그날 쉬는 멤버마다. 고를 수 있는 것(selectable) 먼저 — 근무 수(load.workDays)가 적은 사람부터 — 그다음 고를 수 없는 것과
까닭(reason): POSITION_NOT_ALLOWED(받을 칸의 포지션을 할 수 없다, 맞교환이면 둘 중 하나라도) · UNAVAILABLE(받을 날
"안 돼요") · SHIFT_BUSY(상대 근무에 진행 중인 바꾸기) · BREAKS_CONDITIONS(violations — 누가·무엇을·얼마나).
load는 바꾼 뒤 상대의 그날 근무(근무 날 수·연속·그 주). 차단 관계인 사람은 아예 없다. 같은 날 같은 근무끼리·이미 받을
근무가 있는 칸·마감이 지난 칸은 빠진다. 게시된 근무표의 근무할 멤버(모임장도 근무하면)만. kind=OPEN_CALL이고 물을
사람이 없어 이 근무로 모임장에게 알렸으면 ownerAlertedAt("알렸어요")을 싣는다.

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `date` (query, 필수): string(date)
- `shiftId` (query, 필수): string
- `kind` (query, 필수): SWAP | GIVE | OPEN_CALL

응답 200 (후보):
```json
{
  "candidates": [
    {
      "load": "...",
      "name": "...",
      "photoUrl": "...",
      "reason": "...",
      "selectable": "...",
      "to": "...",
      "userId": "...",
      "violations": "..."
    }
  ],
  "deadline": "string(date-time)",
  "from": {
    "date": "string(date)",
    "endAt": "string(date-time)",
    "positionId": "string",
    "positionName": "string",
    "shiftCode": "string",
    "shiftId": "string",
    "shiftName": "string",
    "startAt": "string(date-time)",
    "userId": "string(uuid)"
  },
  "kind": "SWAP | GIVE | OPEN_CALL",
  "ownerAlertedAt": "string(date-time)"
}
```
응답 400 (ROSTER_SWAP_CELL_NOT_FOUND(내 근무가 아니다) · ROSTER_SWAP_INVALID_KIND):
```json
{
  "candidates": [
    {
      "load": "...",
      "name": "...",
      "photoUrl": "...",
      "reason": "...",
      "selectable": "...",
      "to": "...",
      "userId": "...",
      "violations": "..."
    }
  ],
  "deadline": "string(date-time)",
  "from": {
    "date": "string(date)",
    "endAt": "string(date-time)",
    "positionId": "string",
    "positionName": "string",
    "shiftCode": "string",
    "shiftId": "string",
    "shiftName": "string",
    "startAt": "string(date-time)",
    "userId": "string(uuid)"
  },
  "kind": "SWAP | GIVE | OPEN_CALL",
  "ownerAlertedAt": "string(date-time)"
}
```
응답 404 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND):
```json
{
  "candidates": [
    {
      "load": "...",
      "name": "...",
      "photoUrl": "...",
      "reason": "...",
      "selectable": "...",
      "to": "...",
      "userId": "...",
      "violations": "..."
    }
  ],
  "deadline": "string(date-time)",
  "from": {
    "date": "string(date)",
    "endAt": "string(date-time)",
    "positionId": "string",
    "positionName": "string",
    "shiftCode": "string",
    "shiftId": "string",
    "shiftName": "string",
    "startAt": "string(date-time)",
    "userId": "string(uuid)"
  },
  "kind": "SWAP | GIVE | OPEN_CALL",
  "ownerAlertedAt": "string(date-time)"
}
```
응답 409 (ROSTER_SWAP_DISABLED(근무 바꾸기를 꺼 둔 근무표) · ROSTER_SWAP_EXPIRED(마감이 지났다) · ROSTER_SWAP_SHIFT_BUSY(이 근무에 진행 중인 바꾸기)):
```json
{
  "candidates": [
    {
      "load": "...",
      "name": "...",
      "photoUrl": "...",
      "reason": "...",
      "selectable": "...",
      "to": "...",
      "userId": "...",
      "violations": "..."
    }
  ],
  "deadline": "string(date-time)",
  "from": {
    "date": "string(date)",
    "endAt": "string(date-time)",
    "positionId": "string",
    "positionName": "string",
    "shiftCode": "string",
    "shiftId": "string",
    "shiftName": "string",
    "startAt": "string(date-time)",
    "userId": "string(uuid)"
  },
  "kind": "SWAP | GIVE | OPEN_CALL",
  "ownerAlertedAt": "string(date-time)"
}
```

## POST /v1/rosters/{rosterId}/swap-owner-alerts
모임장에게 알리기(물을 사람이 없을 때)
인증: 필요 (Bearer)

{date, shiftId} — 게시된 내 근무 하나. 대신할 사람 찾기에 물을 사람이 0명이라 요청을 만들 수 없을 때(GET swap-candidates?kind=
OPEN_CALL에 selectable이 없음) 모임장에게 한 번 알린다 — "민지님이 12월 12일(토) 오픈을 대신할 사람을 찾고 있어요."(푸시
data.type roster_swap_no_candidates). 근무표를 잠근 뒤 서버가 다시 본다: 내 칸인지, 근무 바꾸기가 켜져 있는지, 마감
전인지, 이 근무에 열린 요청이 없는지, 지금도 맡을 수 있는 사람이 0명인지, 내가 모임장이 아닌지. 한 사람의 한 근무에 한
번이다 — 이미 알렸으면 200으로 처음 알린 때와 alreadyAlerted: true를 돌려주고 다시 보내지 않는다. 앱은 둘 다 "알렸어요"를
그린다. 알렸는지는 GET swap-candidates?kind=OPEN_CALL의 ownerAlertedAt으로도 본다. 게시된 근무표의 근무할 멤버만.

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "date": "string(date)",
  "shiftId": "string"
}
```

응답 200 ({alertedAt, alreadyAlerted}):
```json
{
  "alertedAt": "string(date-time)",
  "alreadyAlerted": "boolean"
}
```
응답 400 (ROSTER_SWAP_CELL_NOT_FOUND(내 근무가 아니다)):
```json
{
  "alertedAt": "string(date-time)",
  "alreadyAlerted": "boolean"
}
```
응답 404 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND):
```json
{
  "alertedAt": "string(date-time)",
  "alreadyAlerted": "boolean"
}
```
응답 409 (ROSTER_SWAP_DISABLED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_SHIFT_BUSY(이 근무에 진행 중인 바꾸기) · ROSTER_SWAP_HAS_CANDIDATES(맡을 수 있는 사람이 있다 — 대신할 사람 찾기로) · ROSTER_SWAP_OWNER_EDITS(모임장 자신의 근무 — 근무표 편집으로)):
```json
{
  "alertedAt": "string(date-time)",
  "alreadyAlerted": "boolean"
}
```

## GET /v1/rosters/{rosterId}/swaps
근무표의 근무 바꾸기(모임장)
인증: 필요 (Bearer)

모임장만. 최근 것부터. status로 거른다(여럿 가능) — 승인 대기 목록은 ?status=PENDING_APPROVAL. 비면 전부(닫힌 것 포함). 열린 요청은 check(지금 게시본으로 다시 센 바꾼 뒤 모양)를 싣는다 — violations가 비면 "조건 모두 지켜요".

파라미터:
- `rosterId` (path, 필수): string(uuid)
- `status` (query, 선택): ['PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE']

응답 200 (요청 목록):
```json
[
  {
    "acceptedAt": "string(date-time)",
    "appliedRevision": "integer(int32)",
    "cells": [
      "..."
    ],
    "check": {
      "requester": "...",
      "target": "...",
      "violations": "..."
    },
    "createdAt": "string(date-time)",
    "deadline": "string(date-time)",
    "decidedAt": "string(date-time)",
    "draftKept": "boolean",
    "forced": "boolean",
    "id": "string(uuid)",
    "invitees": [
      "..."
    ],
    "kind": "SWAP | GIVE | OPEN_CALL",
    "message": "string",
    "ownerAlertedAt": "string(date-time)",
    "ownerApproval": "boolean",
    "requester": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "rosterId": "string(uuid)",
    "rosterTitle": "string",
    "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
    "target": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "teamId": "string(uuid)"
  }
]
```
응답 403 (TEAM_OWNER_ONLY):
```json
[
  {
    "acceptedAt": "string(date-time)",
    "appliedRevision": "integer(int32)",
    "cells": [
      "..."
    ],
    "check": {
      "requester": "...",
      "target": "...",
      "violations": "..."
    },
    "createdAt": "string(date-time)",
    "deadline": "string(date-time)",
    "decidedAt": "string(date-time)",
    "draftKept": "boolean",
    "forced": "boolean",
    "id": "string(uuid)",
    "invitees": [
      "..."
    ],
    "kind": "SWAP | GIVE | OPEN_CALL",
    "message": "string",
    "ownerAlertedAt": "string(date-time)",
    "ownerApproval": "boolean",
    "requester": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "rosterId": "string(uuid)",
    "rosterTitle": "string",
    "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
    "target": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "teamId": "string(uuid)"
  }
]
```
응답 404 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND):
```json
[
  {
    "acceptedAt": "string(date-time)",
    "appliedRevision": "integer(int32)",
    "cells": [
      "..."
    ],
    "check": {
      "requester": "...",
      "target": "...",
      "violations": "..."
    },
    "createdAt": "string(date-time)",
    "deadline": "string(date-time)",
    "decidedAt": "string(date-time)",
    "draftKept": "boolean",
    "forced": "boolean",
    "id": "string(uuid)",
    "invitees": [
      "..."
    ],
    "kind": "SWAP | GIVE | OPEN_CALL",
    "message": "string",
    "ownerAlertedAt": "string(date-time)",
    "ownerApproval": "boolean",
    "requester": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "rosterId": "string(uuid)",
    "rosterTitle": "string",
    "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
    "target": {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    },
    "teamId": "string(uuid)"
  }
]
```

## POST /v1/rosters/{rosterId}/swaps
근무 바꾸기 요청
인증: 필요 (Bearer)

{kind: SWAP|GIVE|OPEN_CALL, from: {date, shiftId}, to: {date, shiftId}(SWAP만), targetUserId(SWAP·GIVE),
message?(200자)}. 칸의 근무와 포지션이 함께 옮겨 간다 — 서로 할 수 있으면 포지션이 다른 맞교환도 된다. 넘기기 상대는 그날
쉬어야 한다. 근무표를 잠근 뒤 게시본으로 모두 다시 본다. 바꾼 뒤 반드시 지킬 조건을 어기면 409
ROSTER_SWAP_BREAKS_CONDITIONS(details는 어김 목록 — GET /warnings의 violations와 같은 모양). 만들 때의
rules.swap.ownerApproval과 마감이 요청에 적힌다(근무 규칙을 고쳐도 열린 요청은 그대로). 상태 PENDING_ACCEPT.
OPEN_CALL(대신할 사람 찾기)은 targetUserId를 비운다 — 서버가 그 순간 고를 수 있는 넘기기 후보(GET swap-candidates?kind=
OPEN_CALL의 selectable) 모두를 물은 사람(invitees)으로 적는다. 빼거나 고를 수 없다(고르려면 GIVE). 물을 사람이 없으면
요청을 만들지 않고 409 ROSTER_SWAP_NO_CANDIDATES("맡을 수 있는 사람이 없어요.").

파라미터:
- `rosterId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "from": {
    "date": "string(date)",
    "shiftId": "string"
  },
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "targetUserId": "string(uuid)",
  "to": {
    "date": "string(date)",
    "shiftId": "string"
  }
}
```

응답 201 (만든 요청):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 400 (ROSTER_SWAP_INVALID_KIND(kind 없음) · ROSTER_SWAP_CELL_NOT_FOUND · ROSTER_SWAP_INVALID_TARGET(나, 근무할 멤버가 아님, 모임 밖, 차단 관계 — 까닭은 가르지 않는다. OPEN_CALL에 상대를 적었다) · ROSTER_SWAP_SAME_SHIFT · ROSTER_SWAP_TARGET_WORKS_THAT_DAY(넘기기 상대가 그날 근무) · ROSTER_SWAP_POSITION_NOT_ALLOWED · ROSTER_SWAP_MEMBER_UNAVAILABLE(받을 날 "안 돼요") · ROSTER_SWAP_MESSAGE_TOO_LONG):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 404 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```
응답 409 (ROSTER_SWAP_DISABLED · ROSTER_SWAP_EXPIRED · ROSTER_SWAP_SHIFT_BUSY(걸린 근무에 열린 요청) · ROSTER_SWAP_BREAKS_CONDITIONS · ROSTER_SWAP_NO_CANDIDATES(OPEN_CALL에 물을 사람이 없다)):
```json
{
  "acceptedAt": "string(date-time)",
  "appliedRevision": "integer(int32)",
  "cells": [
    {
      "cell": "...",
      "side": "..."
    }
  ],
  "check": {
    "requester": "...",
    "target": "...",
    "violations": [
      "..."
    ]
  },
  "createdAt": "string(date-time)",
  "deadline": "string(date-time)",
  "decidedAt": "string(date-time)",
  "draftKept": "boolean",
  "forced": "boolean",
  "id": "string(uuid)",
  "invitees": [
    {
      "answer": "...",
      "answeredAt": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "kind": "SWAP | GIVE | OPEN_CALL",
  "message": "string",
  "ownerAlertedAt": "string(date-time)",
  "ownerApproval": "boolean",
  "requester": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "rosterId": "string(uuid)",
  "rosterTitle": "string",
  "status": "PENDING_ACCEPT | PENDING_APPROVAL | APPLIED | DECLINED | REJECTED | CANCELLED | EXPIRED | STALE",
  "target": {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  },
  "teamId": "string(uuid)"
}
```

## GET /v1/rosters/{rosterId}/warnings
다듬기 경고
인증: 필요 (Bearer)

부족(shortages: 날·근무·포지션마다 필요 인원보다 적은 칸. 필요 인원은 특정 날 인원 → 근무 규칙의 평일·주말 숫자, 공휴일은
holidayMode)과 반드시 지킬 근무 조건의 어김(violations: kind, 누구·언제·어느 칸, limit·actual, waived). "되도록"은
경고하지 않고 사람마다 합계(tallies)로만 보인다. 근무표 경계: 같은 모임의 게시된 다른 근무표에서 같은 사람이 한 근무를 함께
센다 — 연속 근무·근무 사이 휴식·야간 뒤 휴식은 앞뒤 근무표로 잇고, 한 주(월~일)·한 달 야간은 근무표를 가로질러 센다.
어김은 이 근무표의 칸으로만 알린다. 다듬는 중인 다른 근무표는 세지 않는다. 한 주 최소는 온전한 주만 본다(다른 게시된
근무표가 나머지 날을 덮으면 온전하다). 개인 한 주 최대(weeklyMaxDays)는 늘 반드시다. 모임을 떠난(left) 멤버의 지난 칸은
필요 인원에만 센다. 신청: "안 돼요"를 낸 날에는 칸이 생기지 않는다(칠하기가 막는다). 휴무 희망·원해요는 경고가 아니라
tallies의 requestsMet·requestsTotal·unmet[{date, kind, shiftId — 원해요만}]으로 보인다.
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `rosterId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "openWarnings": "integer(int32)",
  "shortages": [
    {
      "assigned": "...",
      "date": "...",
      "positionId": "...",
      "required": "...",
      "shiftId": "..."
    }
  ],
  "tallies": [
    {
      "days": "...",
      "guest": "...",
      "holidayShifts": "...",
      "memberId": "...",
      "nightShifts": "...",
      "requestsMet": "...",
      "requestsTotal": "...",
      "shifts": "...",
      "unmet": "...",
      "userId": "...",
      "weekendShifts": "...",
      "workedMinutes": "..."
    }
  ],
  "violations": [
    {
      "actual": "...",
      "cells": "...",
      "dates": "...",
      "kind": "...",
      "limit": "...",
      "memberIds": "...",
      "userIds": "...",
      "waived": "..."
    }
  ]
}
```

## POST /v1/schedule-interpretations
일정 해석 접수
인증: 필요 (Bearer)

텍스트·이미지 객체 키·메모장 메모에서 일정 초안을 추출하도록 해석 잡을 만들어 대기열에 싣는다. 셋은 각각 선택이지만 적어도 하나는 있어야 한다.
응답은 즉시 돌아오고 해석은 워커가 뒤에서 처리한다. 결과는 GET /v1/interpretation-jobs/{id}로 조회한다.
이미지는 읽기 주소가 아니라 POST /v1/assets/upload-url이 돌려준 objectKey로 넘긴다 — 읽기 주소는 만료되므로 재시도 시점에 이미 죽어 있을 수 있다.

**memoIds**: 함께 보낼 메모장 메모(중복은 한 번으로, 최대 limits.maxMemos개). **보내면 메모장에서 빠진다** —
한도를 다 써서 402로 붙잡혀도 마찬가지이고, 그 글은 보관함(held)의 messages[].memos에 남는다. 하나라도 메모장에 없으면
(다른 기기에서 먼저 보냄·두 번 누름) 아무것도 빼지 않고 409 MEMO_ALREADY_SENT이며 한도도 깎지 않는다.
메모는 적은 때(writtenAt)를 기준으로 읽힌다 — 9월 20일에 적은 "내일"은 9월 21일이다.

**글자 수**: 적은 text와 고른 메모의 글을 합쳐(UTF-16 단위) limits.maxInterpretationTextLength를 넘으면
402 INTERPRETATION_TEXT_LIMIT다. 메모를 빼기 전에 잰다. source=voice면 받아쓴 text는 세지 않는다(앱이
limits.voiceCharacters로 막는다) — 함께 고른 메모는 센다.

**clientMessageId**(선택): 앱이 보내기 전에 만든 UUID. 응답을 못 받아 같은 말을 같은 id로 다시 보내면 새 요청을
만들지 않고 처음 요청을 그대로 돌려준다(202, 같은 jobId) — 한도를 다시 깎지 않고, 이미 빠진 메모 때문에 409가
나지도 않고, 글자 수도 다시 재지 않는다. 처음 요청이 보관함에 붙잡혔다면 다시 보낸 요청도 같은 402다.
동시에 두 번 보내도 요청은 하나다.

**AI가 앞의 요청을 읽는 중이면 줄을 선다**: 앱 안에서 보낸 말(source 없음·voice)은 한 사람씩 하나씩, 보낸 차례로
읽힌다. 앞의 요청이 아직 대기·실행 중이면 이 말은 곧바로 읽히지 않고 기다리는 묶음에 모인다 — 응답의 status가
WAITING이고 jobId는 그 묶음이다. 이미 기다리는 묶음이 있으면 거기 붙고(같은 jobId, 한도를 깎지 않는다), 없으면
새 묶음이 생기며 그때 한도 한 칸을 깎는다(없으면 402로 보관함에 붙잡는다). 붙이면 묶음의 글자 수가
limits.maxInterpretationTextLength를 넘거나 문(글·사진과 voice)이 다르면 새 묶음이 된다. 앞의 요청이 끝나면
가장 먼저 생긴 묶음이 PENDING이 되어 묶음째 한 번에 읽힌다(모델 호출 한 번). 한가하면 기다리지 않고 곧바로
PENDING이다. 공유하기(source=share)는 줄을 서지 않는다.

**mentions**(선택): AI 대화 입력창에서 @로 고른 모임(kind=TEAM)·#으로 고른 일정(kind=SCHEDULE). 글은 친 그대로
보내고 이름표가 text의 어느 자리인지(start·length, UTF-16)만 싣는다. 반복 일정의 한 회차면 occurrenceDate. 모임·일정은
종류마다 5개까지(한 일정을 여러 모임에, "#일정1 #일정2 날짜 바꿔 줘")이고, 글 밖을 가리키거나 서로 겹치거나 같은 것을
두 번 고르면 400이다. 고른 것이 지금도 있는지·내가
볼 수 있는지는 여기서 보지 않는다. 고른 말은 기다리는 묶음에 붙지 않고 제 묶음이 된다(묶음마다 한도 한 칸).
대화·보관함의 messages[].mentions로 그대로 돌려준다.
고른 일정은 변경·취소의 대상으로 못 박힌다(다른 일정을 찾아 대신하지 않는다 — 고칠 수 없으면 제안이 되지
않는다). 고른 모임이 있으면 새 일정은 모임마다 모임 제안 하나가 된다(team 꼬리표, 요청한 사람만 본다,
받아들이기는 POST /v1/teams/{teamId}/proposals/{id}/accept). 고른 모임 중 지금 모임 일정을 만들 수 있는 것이 없으면
새 일정은 개인 일정이 되지 않고 빠진다 — 남는 것이 없으면 failureReason TEAM_UNAVAILABLE.

**device**(선택): 기기 문맥 — 기기에만 있는 지금 값. Omni가 읽고(get_settings) 바꾸는 카드(kind=settings)를 낼 때
쓴다. 지금은 settings 한 몫: themeId(기본 테마는 standard, 64자까지)·textStep(0~6)·weekStart(MONDAY|SUNDAY|SATURDAY)·
coloredWeekends(SATURDAY·SUNDAY 중, 없으면 [])·holidaysVisible·timezoneFollowsDevice. settings를 보내면 여섯 칸이
모두 있어야 하고, 고를 수 없는 값은 400이다. 모르는 칸은 버린다. 말과 함께 남아 늦게 도는 턴·재시도도 그때의 값을
읽는다. 싣지 않으면 Omni는 기기 설정을 모른다고 답하고 기기 설정을 바꾸는 카드를 내지 않는다.

**continueFrom**(선택, 2026-11-02): [남은 일정 찾기] — 대화 턴의 `canContinue`가 참인 요청의 id(`requestId`). 사진에 일정이 한
응답의 상한(15)보다 많아 남은 것을 **앞 턴이 만든 데 이후만** 다시 찾는다. 있으면 text·objectKeys·memoIds·mentions는 비어야
한다(아니면 400). 서버가 앞 요청의 글·메모·고른 것과 사진을 다시 읽는다. 새 요청의 messages는 글 없이 사진 수만 있고, 대화 턴의
`continuesRequestId`가 앞 요청을 가리킨다. 보통 요청과 같이 한도 한 칸이고 다 썼으면 402로 붙잡힌다. clientMessageId 규칙도 같다.
받을 수 없으면 요청을 만들지 않고 한도도 깎지 않는다 — 내 요청이 아니거나 없음 404, 이어 찾을 기준이 없음(다 만들었거나 사진이
없었거나 정상으로 끝나지 않음) 409 CONTINUATION_NOT_AVAILABLE, 이미 이어 찾음(두 번 누름·두 기기, 붙잡힌 것도 한 번이다. 실패로
끝난 이어 찾기만 자리를 비운다) 409 ALREADY_CONTINUED, 앞 요청의 사진을 다시 볼 수 없음 409 PHOTO_UNAVAILABLE.

요청 본문:
```json
{
  "acceptsRenames": "boolean",
  "acceptsStepEdits": "boolean",
  "clientMessageId": "string(uuid)",
  "continueFrom": "string(uuid)",
  "device": {
    "settings": "..."
  },
  "memoIds": [
    "string(uuid)"
  ],
  "mentions": [
    {
      "id": "...",
      "kind": "...",
      "length": "...",
      "occurrenceDate": "...",
      "start": "..."
    }
  ],
  "objectKeys": [
    "string"
  ],
  "source": "string",
  "text": "string"
}
```

응답 202 (해석 접수됨(PENDING) 또는 기다리는 묶음에 모임(WAITING)):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 400 (텍스트·이미지·메모가 모두 비어 있거나, 메모를 요금제의 메모 수보다 많이 골랐거나, 이름표가 글 밖을 가리키거나 겹치거나 같은 것을 두 번·한 종류를 5개 넘게 골랐음, continueFrom을 글·사진·메모·이름표와 함께 보냄):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 402 (글자 수 초과(INTERPRETATION_TEXT_LIMIT) 또는 이번 달 한도를 다 써서 보관함에 붙잡음(MONTHLY_INTERPRETATION_LIMIT)):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (continueFrom이 내 요청이 아니거나 없음):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 409 (고른 메모 중 하나라도 메모장에 없음(MEMO_ALREADY_SENT). 아무것도 빼지 않았다. continueFrom을 이어 찾을 수 없음(CONTINUATION_NOT_AVAILABLE·ALREADY_CONTINUED·PHOTO_UNAVAILABLE) — 요청을 만들지 않았고 한도도 그대로다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## GET /v1/schedule-interpretations/held
보관함
인증: 필요 (Bearer)

무료 한도를 다 써서 붙잡아 둔 요청. 올린 사진과 쓴 문장을 그대로 들고 있다.
messages는 보낸 말이다 — 보낸 차례이고 말마다 text·imageCount·memos·sentAt·clientMessageId를 든다.
resetsAt은 사용자 시간대 기준 다음 달 1일이다 — 앱이 계산하면 어긋난다.

파라미터:
- `cursor` (query, 선택): string(uuid)
- `size` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "analysis": "...",
      "heldAt": "...",
      "jobId": "...",
      "messages": "...",
      "source": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "resetsAt": "string(date-time)",
  "totalElements": "integer(int64)"
}
```

## DELETE /v1/schedule-interpretations/held/{id}
보관함 요청 버리기
인증: 필요 (Bearer)

한도와 무관하게 언제나 지울 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 지웠거나 이미 없다

## POST /v1/schedule-interpretations/held/{id}/resume
보관함 요청 다시 보내기
인증: 필요 (Bearer)

붙잡아 둔 요청 하나를 다시 흘려보낸다. **한도가 있어야 한다** — 없는 동안 풀어 봐야
곧바로 다시 붙잡히므로 402로 막는다. 자동으로 풀리지는 않는다: 달이 바뀌어도
사용자가 눌러야 움직인다.
앱 안에서 보낸 요청을 AI가 앞의 요청을 읽는 동안 풀면 status가 WAITING이다 — 한도는 지금 깎고, 앞의 것이
끝나면 차례대로 읽힌다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 202 (다시 큐에 실렸다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 402 (이번 달 한도가 남아 있지 않다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (그런 보류 요청이 없다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## GET /v1/schedule-proposals
제안 목록 조회
인증: 필요 (Bearer)

해당 상태의 제안을 최신순으로 전부 반환한다. status를 주지 않으면 PENDING이다. 응답의 status에는 REVERTED가 실리지 않는다 — 되돌린 제안은 REJECTED로 나가고 revertedAt이 찬다(옛 앱이 모르는 상태를 대기로 읽기 때문이다). status=REVERTED로 물으면 되돌린 제안들이 그 모양으로 나간다. CORRECTED는 대기 중인 새 일정 제안을 AI 대화에서 고쳐 말해 고친 제안이 새로 생긴 옛 제안이다 — correctedById가 새 제안을 가리키고, 수락·무시할 수 없으며(409 PROPOSAL_ALREADY_RESOLVED) 기본 목록(PENDING)에 나오지 않는다. 대화(GET /v1/ai-conversation)에는 상태를 가리지 않고 나온다. 대기 중인 변경(UPDATE) 제안은 targetAfter에 대상·고를 후보마다 반영한 뒤의 시작·끝·종일을 싣는다 — 서버가 반영과 같은 계산(일정 자신의 시간대, 종일 건너기, 여정 접기, 회차 예외)으로 센 값이라 카드는 이것을 그대로 그린다. 반복 계열은 occurrenceScope ALL(모든 회차에 반영했을 때 가리킨 회차의 모습)과 THIS(이번 회차만) 두 원소이고 occurrenceDate(바뀌기 전 원래 날짜)가 그 회차의 키다. 반영할 수 없으면 시각 대신 issue(ALL_DAY_TIME_SHIFT·END_BEFORE_START·OCCURRENCE_GONE·NOT_APPLICABLE)가 찬다. reviewReason CHANGE_UNCLEAR는 변경이 대상의 모양 때문에 애매해 물은 제안이고 까닭은 changeUnclearReason(END_BEFORE_START·SERIES_DATE_FIXED·OCCURRENCE_COLLIDES·ANNIVERSARY_TIME·MULTI_DAY_ALL_DAY_TIME·NO_TIME_GIVEN)이다 — 옛 앱은 일반 확인으로 그린다.

파라미터:
- `status` (query, 선택): PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED

응답 200 (조회 성공):
```json
[
  {
    "acceptedEdited": "boolean",
    "categoryNotFound": "string",
    "changeUnclearReason": "END_BEFORE_START | SERIES_DATE_FIXED | OCCURRENCE_COLLIDES | ANNIVERSARY_TIME | MULTI_DAY_ALL_DAY_TIME | NO_TIME_GIVEN",
    "confidence": "number(double)",
    "correctedById": "string(uuid)",
    "courseEdits": {
      "added": "...",
      "changed": "...",
      "removed": "...",
      "unmatched": "..."
    },
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "inviteAnswer": "string",
    "invites": [
      "..."
    ],
    "occurrenceDate": "string(date)",
    "occurrenceScope": "THIS | ALL",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "courseStops": "...",
      "courseTruncated": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "kind": "...",
      "location": "...",
      "lunar": "...",
      "newCategoryId": "...",
      "newTitle": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "settings": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "timeShiftMinutes": "...",
      "title": "..."
    },
    "proposedSteps": [
      "string"
    ],
    "recommendedCategoryId": "string(uuid)",
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "revertedAt": "string(date-time)",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED | STEP_ROOM_SHORT | STEPS_UNMATCHED | COURSE_UNCLEAR | COURSE_UNMATCHED | CATEGORY_UNCLEAR | CHANGE_UNCLEAR",
    "scheduleId": "string(uuid)",
    "source": {
      "providerKey": "...",
      "roomName": "..."
    },
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED",
    "stepEdits": {
      "checks": "...",
      "removals": "...",
      "renames": "...",
      "unchecks": "..."
    },
    "stepRoom": "integer(int32)",
    "stepsMovedToNote": "integer(int32)",
    "targetAfter": [
      "..."
    ],
    "targetCandidates": [
      "..."
    ],
    "targetRecurring": "boolean",
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "team": {
      "color": "...",
      "id": "...",
      "name": "...",
      "settings": "..."
    },
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL | ADD_STEPS | EDIT_STEPS | EDIT_COURSE | ANSWER_INVITE",
    "undoableUntil": "string(date-time)",
    "userCorrection": "string"
  }
]
```

## POST /v1/schedule-proposals/{id}/accept
제안 수락
인증: 필요 (Bearer)

제안을 확정 일정에 반영하고 제안을 ACCEPTED로 바꾼다. 반영된 일정과, 반영하지 못한 대상을 함께 돌려준다. 본문은 선택이다 — 보내지 않거나 categoryId가 null이면 무카테고리 일정이 되고, 보내면 그 카테고리로 만든다. reminderMinutesBefore는 시작 몇 분 전에 알릴지를 담은 목록이고 0은 시작 시각이다. 비우거나 보내지 않으면 알림 없이 만든다. 변경·취소·하위 작업은 targetScheduleIds로 대상을 여러 개 고를 수 있고 고른 전부에 같은 명령이 적용된다(단수 targetScheduleId는 예전 클라이언트용이며 곧 지운다). 서버가 대상을 정하지 못한 제안이면 targetCandidates 밖이어도 사용자 본인의 쓰기 가능한 일정(가져온 일정 제외)을 고를 수 있다. 그 밖의 id(없는 일정·남의 일정·가져온 일정)가 하나라도 섞이면 409이고 아무것도 반영되지 않는다. 서버가 이미 대상을 정한 제안에 선택을 보내도 409(code TARGET_ALREADY_CHOSEN)다. 하위 작업 제안에 할 일(TODO) 종류가 아닌 일정을 고르면 422(code TARGET_NOT_A_TODO)이고 제안은 PENDING으로 남는다 — 그 일정의 종류를 할 일로 바꾼 뒤 다시 수락한다. 일부 대상만 실패하면 나머지는 반영되고 실패한 것만 failures에 담겨 200으로 나간다. 대상이 전부 실패하면 그 사유가 그대로 오류로 나간다. 카테고리가 그 사용자의 것이 아니면 404이고 제안은 PENDING으로 남는다. 음수 오프셋은 400이다. checkStale을 true로 보내면(새 앱) 대상의 지금 시각이 찾을 때와 다를 때 반영하지 않고 409(code TARGET_CHANGED, details에 [{scheduleId, before{startAt,endAt,allDay}, now{…}}])로 알린다 — 제안은 PENDING으로 남고, 확인 뒤 checkStale 없이(또는 false로) 다시 보낸다. 보내지 않으면 지금처럼 반영된다. 반복 대상의 변경·취소는 occurrenceScope로 범위를 고른다(새 앱 1.8.0~): THIS면 그 회차 하나에만 반영한다 — 취소는 그 회차만 지우고(이미 지운 회차면 성공), 변경은 그 회차만 옮기거나(기준은 그 회차의 지금 시각) 이 회차만의 이름·장소를 둔다. 종류는 회차마다 둘 수 없어 다른 칸과 함께 오면 빼고 반영하고 종류만 온 변경이면 그 대상은 실패다. 회차는 서버가 찾을 때 고정한 날짜(응답의 occurrenceDate)이고, 고정하지 못한 대상(후보·검색에서 고른 일정)은 occurrenceDates{대상 id: 원래 날짜}로 보낸다 — 고정한 날짜와 다르면 409 OCCURRENCE_MISMATCH. 날짜를 보내지 않으면 서버가 제안 조건의 기간 안 첫 회차, 없으면 지금 이후 다음 회차(회차 예외 반영)로 정한다. 보낸 날짜가 언제나 이긴다. occurrenceScope가 없으면(옛 앱) ALL, 즉 계열 전체다 — 단 reviewReason CHANGE_UNCLEAR·changeUnclearReason SERIES_DATE_FIXED(반복 계열에 날짜를 못 박은 변경)는 없으면 THIS다(계열 전체로 옮기면 앞 회차가 사라진다). 계열 전체로 옮기려면 ALL을 보낸다 — 매주 계열을 날짜째 옮기면 요일과 따로 바꾼 회차도 같은 날 수만큼 옮겨 간다. 이번 회차부터 뒤로만("여기부터") 바꾸는 범위는 없다. 반복이 아닌 대상에는 THIS가 와도 그 일정에 반영한다. THIS에 checkStale을 보내면 회차 단위로 견준다(details에 occurrenceDate, 그 회차가 지워졌으면 now 없이 occurrenceCancelled=true, 취소 제안이면 묻지 않고 성공). THIS로 지운 회차는 7일 되돌리기로 지우기 전 모습(없음·옮김·이름)으로 돌아간다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "categoryId": "string(uuid)",
  "checkStale": "boolean",
  "inviteAnswer": "string",
  "occurrenceDates": {},
  "occurrenceScope": "THIS | ALL",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "stepTitles": [
    "string"
  ],
  "targetScheduleId": "string(uuid)",
  "targetScheduleIds": [
    "string(uuid)"
  ]
}
```

응답 200 (수락 성공. 일부 대상은 실패했을 수 있다(회차 실패 사유: 어느 회차인지 알 수 없어요 / 이미 지워진 회차예요 / 종류는 회차마다 바꿀 수 없어요)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안·카테고리이거나 존재하지 않음. 대상 일정이 전부 사라진 경우도 포함):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED — 다시 할 일이 없다)이거나, 고를 수 없는 대상을 골랐거나, 서버가 이미 정한 대상에 선택을 보냈거나(code TARGET_ALREADY_CHOSEN), 대상을 정하지 못한 변경·취소. checkStale을 보냈고 그사이 대상이 바뀌었다(code TARGET_CHANGED, details). occurrenceDates가 서버가 고정한 회차와 다르다(code OCCURRENCE_MISMATCH)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 422 (하위 작업 제안에 할 일 종류가 아닌 일정을 골랐다(code TARGET_NOT_A_TODO). 이번 회차만(THIS) 수락에서 대상 전부가 회차에 반영되지 못했다(code OCCURRENCE_UNKNOWN·OCCURRENCE_GONE·OCCURRENCE_CATEGORY_ONLY). 제안은 PENDING 그대로다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/accept-edited
고쳐서 추가
인증: 필요 (Bearer)

새 일정 제안을 사용자가 고친 모양으로 수락한다(카드의 "고쳐서 추가"). 본문은 일정 만들기(POST /v1/schedules)와 같다 — 만들기 화면이 만든 그대로 보낸다(fromCalendarSync는 무시). 일정을 만들고 제안을 ACCEPTED로 바꾸는 것이 한 요청이다. 만든 일정은 제안의 원본으로 남는다(출처가 AI 요청으로 이어진다). courseStops가 있으면 여정과 코스를 한 트랜잭션으로 만들고, 코스가 여정 기간 밖이면 일정 만들기처럼 422다. 만들지 못하면 제안은 PENDING으로 남는다. 하위 작업은 일정 만들기처럼 만든 뒤 따로 붙인다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "courseStops": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

응답 200 (만든 일정(schedules 하나). failures는 늘 비어 있다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 402 (메모가 요금제 한도를 넘었다(code SCHEDULE_NOTES_LIMIT)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안·카테고리이거나 존재하지 않음):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 새 일정 제안이 아니다(code NOT_EDITABLE)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 422 (코스를 여정이 아닌 종류에 실었다(code NOT_ITINERARY), 코스가 기간 밖(code COURSE_STOP_OUT_OF_RANGE), 100곳을 넘김):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/accept-edited-change
고쳐서 반영
인증: 필요 (Bearer)

대상이 하나로 정해진 변경 제안을 사용자가 일정 수정 화면에서 고친 모양으로 수락한다(변경 카드의 "수정하기"). 본문과 적는 길은 일정 수정(PATCH /v1/schedules/{id})과 같다 — 함께 편집하는 일정은 소유자의 일정에, 종류·알림은 부른 사람의 것으로 적고, version이 있으면 그것으로 겹친 수정을 막는다. 제안이 말한 값은 쓰지 않는다(화면이 얹어 보낸다). 일정을 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 계열 전체를 고친다(이번 회차만은 받지 않는다).

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "clearCategory": "boolean",
  "clearExternalCalendar": "boolean",
  "clearRecurrenceEndAt": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "shiftTypeId": "string(uuid)",
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

응답 200 (고친 일정(schedules 하나). failures는 늘 비어 있다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 402 (메모가 소유자의 요금제 한도를 넘었다(code SCHEDULE_NOTES_LIMIT)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 403 (보기만 가능한 일정이다(code SCHEDULE_VIEW_ONLY), readOnly 일정·근무표의 근무(code SCHEDULE_READ_ONLY)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 변경 제안이 아니다(code NOT_EDITABLE), 그사이 다른 사람이 고쳤다(version)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/accept-edited-course
코스 고치기 제안 고쳐서 반영
인증: 필요 (Bearer)

대상이 하나로 정해진 코스 고치기 제안(EDIT_COURSE)을 사용자가 코스 편집 화면에서 고친 모양으로 수락한다(카드의 "수정하기"). 본문은 화면에서 더한 곳(added: 코스 한 줄 본문), 바꾼 곳(changed: {stopId, stop: 코스 한 줄 본문}, 통째로 바꾸며 메모도 보낸 값이 된다), 뺀 곳(removed: 줄 id)이다. 셋 다 비어도 된다. 한 트랜잭션에 쓰고 하나라도 어긋나면 아무것도 쓰지 않는다 — 규칙은 코스 입력과 같다: 더하는 곳과 날을 바꾸는 곳은 여정 기간 안, 글자 수 한도, 늘어날 때만 100곳 한도, 같은 줄을 두 번 바꾸면 400. 제안이 말한 고치기는 쓰지 않는다(화면이 얹어 보낸다). 코스를 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 닫힌 제안은 목록·대화에서 acceptedEdited=true로 읽힌다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "added": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "changed": [
    {
      "stop": "...",
      "stopId": "..."
    }
  ],
  "removed": [
    "string(uuid)"
  ]
}
```

응답 200 (고친 여정(schedules 하나, courseStops 포함). failures는 늘 비어 있다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 400 (이름이 비었거나 글자 수를 넘음, 시각 모양이 틀림, 같은 줄을 두 번 바꿈):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 403 (보기만·체크만 가능한 자리(code SCHEDULE_VIEW_ONLY·SCHEDULE_CHECK_ONLY), readOnly 일정(code SCHEDULE_READ_ONLY)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다, 바꾸거나 뺄 줄이 그 여정에 없다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 코스 고치기 제안이 아니다(code NOT_EDITABLE)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 422 (여정이 아님(code NOT_ITINERARY), 여정 기간 밖의 날(code COURSE_STOP_OUT_OF_RANGE), 100곳을 넘김(code TOO_MANY_COURSE_STOPS)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/accept-edited-steps
하위 작업 제안 고쳐서 반영
인증: 필요 (Bearer)

대상이 하나로 정해진 하위 작업 제안(ADD_STEPS·EDIT_STEPS)을 사용자가 하위 작업 편집 화면에서 고친 모양으로 수락한다(카드의 "수정하기"). 본문과 적는 길은 하위 작업 저장(PUT /v1/schedules/{id}/steps)과 같다 — titles가 화면의 차례대로 목록을 통째로 바꾸고, 체크와 줄 id는 제목을 따라 물려받는다. 함께 편집하는 일정은 소유자의 일정에 적고, 하위 작업을 가린 사람은 못 한다. 제안이 말한 줄은 쓰지 않는다(화면이 얹어 보낸다). 하위 작업을 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 닫힌 제안은 목록·대화에서 acceptedEdited=true로 읽힌다. 되돌리기(undo)는 없다 — 사람이 화면에서 직접 고친 것이다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "titles": [
    "string"
  ]
}
```

응답 200 (고친 일정(schedules 하나, steps 포함). failures는 늘 비어 있다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 400 (제목이 비었거나, 새로 쓴 제목이 글자 수를 넘음):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 403 (보기만·체크만 가능한 자리(code SCHEDULE_VIEW_ONLY·SCHEDULE_CHECK_ONLY), 하위 작업을 가린 사람(code SCHEDULE_FIELD_HIDDEN), readOnly 일정(code SCHEDULE_READ_ONLY)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 하위 작업 제안이 아니다(code NOT_EDITABLE)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 422 (요금제 한도를 넘게 늘리려 함(code TOO_MANY_SCHEDULE_STEPS)):
```json
{
  "failures": [
    {
      "reason": "...",
      "scheduleId": "..."
    }
  ],
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/reject
제안 거절
인증: 필요 (Bearer)

제안을 REJECTED로 바꾼다. 일정은 만들지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 거절 성공
응답 404: 다른 사용자의 제안이거나 존재하지 않음
응답 409: 이미 수락하거나 거절한 제안 (code PROPOSAL_ALREADY_RESOLVED)

## POST /v1/schedule-proposals/{id}/undo
제안으로 지운 일정·고친 하위 작업 되돌리기
인증: 필요 (Bearer)

하위 작업 더하기·고치기(ADD_STEPS·EDIT_STEPS, 수동 수락·자동 반영 모두)는 그 일정의 하위 작업을 고치기 직전 목록으로 돌려놓는다(반복 일정이면 고친 회차의 체크도) — 단, 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤으면(줄·순서·체크, 반복 일정이면 어느 회차의 체크든) 거절한다(409 STEPS_CHANGED). 응답은 그 일정 하나다. 반영된 취소 제안(수동 수락·자동 반영 모두)은 지운 일정을 같은 id로 되살리고(지움 표시를 지운다 — 공유·모임·수정 기록이 붙은 채 돌아온다. 이번 회차만 지운 것이면 그 계열의 그 회차를 지우기 전 모습으로 돌려놓는다), 제안을 되돌린 상태로 옮긴다(응답의 status는 REJECTED, revertedAt이 찬다 — 옛 앱이 모르는 상태를 싣지 않는다). 본문은 없다. 외부 캘린더 짝은 따라오지 않는다(앱 동기화가 다시 내보낸다). 기한은 제안의 undoableUntil(반영 시각 + undo-window, 기본 7일)이다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (되살린 일정들, 하위 작업이면 고친 일정 하나(schedules)):
```json
{
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 제안이거나 존재하지 않음, 하위 작업을 고친 일정이 사라졌다):
```json
{
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```
응답 409 (기한이 지났다(code UNDO_EXPIRED), 되돌릴 수 없는 제안이다 — 취소·하위 작업이 아니거나 반영하지 않았거나 되돌릴 기록을 남기기 전에 반영했다(code NOT_UNDOABLE), 하위 작업이 그 뒤에 바뀌었다(code STEPS_CHANGED, message: 하위 작업이 그 뒤에 바뀌어 되돌릴 수 없어요.), 이미 되돌렸다(code ALREADY_REVERTED), 지운 모임 일정인데 모임이 끝났거나 일정 주인이 모임을 나갔다(code TEAM_SCHEDULE_NOT_RESTORABLE)):
```json
{
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## GET /v1/schedules
일정 커서 페이지 조회
인증: 필요 (Bearer)

정렬은 startAt ASC, id ASC로 고정이다. cursor가 있으면 from은 무시한다.

파라미터:
- `from` (query, 선택): string(date-time)
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "courseStops": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "startAt": "...",
      "status": "...",
      "stepDone": "...",
      "stepTotal": "...",
      "team": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## POST /v1/schedules
일정 생성
인증: 필요 (Bearer)

확정 일정을 만든다.
recurrenceWeekdays는 매주 반복이 도는 요일이다(1=월 … 7=일).
**비워 두면 시작일의 요일**로 읽고, 매주가 아니면 저장하지 않는다.
외부 캘린더 짝(externalCalendarProvider·externalCalendarEventId 둘 다)을 실어 **새로 만들어지면**
그 일정은 외부 캘린더에서 가져온 사본으로 적히고 출처(source)는 CALENDAR다(GET /v1/calendar-sync/{providerKey}/pairs의
imported=true). 아이폰 캘린더는 양쪽으로 맞추므로 readOnly는 거짓이다. 짝을 풀어도 출처는 CALENDAR로 남는다.
같은 짝으로 이미 있는 일정이 있으면 새로 만들지 않고 그것을 돌려주며, 그때는 가져온 사본인지를 바꾸지 않는다.
수정(PATCH)으로 붙는 짝은 가져온 사본으로 적히지 않고, clearExternalCalendar=true로 짝을 비우면 함께 풀린다.

**메모(description) 글자 수는 소유자의 요금제로 막는다**(`/me/plan`의 `limits.maxNotesLength` — 무료 500·Plus 1,500,
Java 문자열 길이 즉 UTF-16 단위). 넘으면 402 `SCHEDULE_NOTES_LIMIT`다. 기기 캘린더 동기화가 보내는 요청은
`fromCalendarSync: true`를 싣는다 — 그때는 한도와 상관없이 받고, 20,000자를 넘는 부분만 잘라 저장한다.

**음력 일정**: `lunar`(`{"calendar":"KOREAN","month":9,"day":20,"leap":false}`)를 실으면 음력으로 고른 일정이다.
`startAt`은 첫 회차의 실제 양력 시각이고, 서버가 음력 달 자료(한국천문연구원, 앱과 같은 파일)로 `startAt`의 날(일정
시간대)이 정확히 그 음력 날인지 다시 셈한다. 매월·매년 반복이면 회차가 음력을 따라 돈다 — 매년은 해마다 같은 음력 달·날
(윤달로 골랐으면 그해에 윤달이 없을 때 평달), 매월은 윤달을 포함한 음력 달마다 같은 날, 그 달에 없는 30일은 그 달의
마지막 날, 자료 범위(음력 1900~2049년) 밖의 해에는 회차가 없다. 매일·매주·반복 없음은 양력 그대로다. 비우면 양력이다.

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "courseStops": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

응답 201 (생성 성공):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 400 (SHIFT_TYPE_REQUIRED — categoryId가 근무 종류임. 근무 일정은 POST /v1/categories/{id}/shift-schedules로 만든다 · LUNAR_CALENDAR_UNSUPPORTED(lunar.calendar가 KOREAN이 아님) · LUNAR_OUT_OF_RANGE(시작 날이 음력 자료 범위 밖) · LUNAR_DATE_MISMATCH(시작 날이 그 음력 날이 아님)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 402 (메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

## POST /v1/schedules/batch
일정 여러 개 생성
인증: 필요 (Bearer)

기기 캘린더 동기화가 일정을 묶음으로 만든다. schedules는 한 건 생성(POST /v1/schedules)의 본문과 같은 모양이고
**최대 200개**다(넘으면 400). 형식·메모·카테고리가 틀린 항목은 저장 전에 그 항목만 거절하고,
**남은 것은 한 번에 저장한다** — 하나가 거절돼도 나머지는 만든다.
results는 보낸 순서대로이고, 만들었으면 schedule이, 거절됐으면 rejection(영문 사유)이 찬다.
같은 외부 캘린더 짝으로 이미 있는 일정은 새로 만들지 않고 그것을 돌려준다 — 응답을 못 받고 다시 보내도 두 벌이 되지
않는다. 한 묶음에 같은 짝이 두 번 오면 둘 다 같은 일정을 받는다. 저장하는 사이 다른 기기가 같은 짝을 먼저 만들면
이 요청은 아무것도 저장하지 않고 409로 끝난다 — 다시 보내면 이미 있는 일정으로 잡힌다. 메모 규칙은 한 건 생성과
같다(fromCalendarSync). 근무 종류(categoryId)의 항목은 근무 시간대를 실을 수 없어 그 항목만 거절한다
(한 건 생성의 400 SHIFT_TYPE_REQUIRED와 같은 규칙).

요청 본문:
```json
{
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "fromCalendarSync": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "startAt": "...",
      "timezone": "...",
      "title": "..."
    }
  ]
}
```

응답 200 (처리함(항목별 결과는 results)):
```json
{
  "results": [
    {
      "rejection": "...",
      "schedule": "..."
    }
  ]
}
```

## POST /v1/schedules/external-calendar-pairs
외부 캘린더 짝 여러 개 적기
인증: 필요 (Bearer)

pairs(최대 200)의 일정마다 외부 캘린더 짝을 적는다. 한 건 수정(PATCH)으로 짝만 적는 것과 같다 — 읽기 전용 일정도 받고, 가져온 사본으로 적히지 않는다. 내 개인 일정은 한 번에 적고 모임·함께하는 일정은 하나씩 적는다. 다른 일정이 이미 가진 짝은 그 항목만 거절한다. results는 보낸 순서대로이고 거절된 것만 rejection이 찬다.

요청 본문:
```json
{
  "pairs": [
    {
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "scheduleId": "..."
    }
  ]
}
```

응답 200 (처리함(항목별 결과는 results)):
```json
{
  "results": [
    {
      "rejection": "...",
      "scheduleId": "..."
    }
  ]
}
```

## POST /v1/schedules/lookup
일정 여러 개 상세 조회
인증: 필요 (Bearer)

ids(최대 200)의 상세를 메모까지 담아 돌려준다. 상세(GET /v1/schedules/{id})와 같은 모양이다. 없거나 볼 수 없는 id는 빠진다. 아무것도 바꾸지 않는다.

요청 본문:
```json
{
  "ids": [
    "string(uuid)"
  ]
}
```

응답 200 (조회 성공):
```json
{
  "schedules": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "completedTotal": "...",
      "courseStops": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "lastEdit": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "steps": "...",
      "team": "...",
      "timezone": "...",
      "title": "...",
      "version": "..."
    }
  ]
}
```

## GET /v1/schedules/occurrences
기간 안의 회차 조회
인증: 필요 (Bearer)

from~to 기간 [from, to)에 실제로 있는 회차를 회차마다 한 줄씩, 회차 시작 순으로 돌려준다. 둘 다 필수이고 기간(to − from)은 고정 길이 92×24시간(2,208시간)까지다 — 달력 날이 아니라 순간의 차이로 재므로, 서머타임이 끝나는 날을 낀 92일치 자정~자정은 1시간 넘쳐 400이 될 수 있다(to = from + 2,208시간은 받는다). 반복 계열은 그 기간에 회차가 있을 때만 들고, 회차가 여럿이면 여러 줄이다. 여러 날에 걸친 회차는 기간과 겹치면 든다(기간보다 먼저 시작했어도). 며칠째 기념일은 그 회차의 날마다 든다. 날은 사용자 프로필의 시간대에서 세며 규칙은 앱 달력과 같다. 각 줄은 /range의 항목과 같은 칸(계열의 startAt·endAt 그대로)에 occurrenceStartAt·occurrenceEndAt(이 회차의 시작·끝, 계열과 같은 길이)과 occurrenceDate(회차가 시작하는 날, 사용자 시간대)를 더한다. 회차 예외를 따른다 — 지운 회차는 줄이 없고, 옮긴 회차는 새 시각이다(원래 날짜가 기간 밖이어도 든다). originalDate는 이 회차의 원래 날짜로 완료 기록·하위 작업 체크·'이 회차만' 편집의 키다. occurrenceTitle·occurrenceLocation·occurrenceAllDay는 이 회차의 이름·장소·종일(이 회차만 바꾼 값이 없으면 계열의 것), overridden은 이 회차에 예외가 있는지다. 계열의 occurrenceOverrides(회차 예외 전부)는 계열마다 이 응답의 첫 줄에만 싣고, 같은 계열의 다음 줄은 null이다 — null은 앞 줄의 것을 쓰라는 뜻이고 빈 배열(예외 없음)과 다르다. 계열 id(id)로 모아 쓴다.

파라미터:
- `from` (query, 필수): string(date-time)
- `to` (query, 필수): string(date-time)

응답 200 (조회 성공):
```json
[
  {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "string(date)"
    ],
    "courseStops": [
      "..."
    ],
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "lunar": {
      "calendar": "...",
      "day": "...",
      "leap": "...",
      "month": "..."
    },
    "milestoneDays": [
      "integer(int32)"
    ],
    "occurrenceAllDay": "boolean",
    "occurrenceDate": "string(date)",
    "occurrenceEndAt": "string(date-time)",
    "occurrenceLocation": "string",
    "occurrenceOverrides": [
      "..."
    ],
    "occurrenceStartAt": "string(date-time)",
    "occurrenceTitle": "string",
    "originalDate": "string(date)",
    "overridden": "boolean",
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "integer(int32)"
    ],
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "sharing": {
      "categoryType": "...",
      "hasLiveLink": "...",
      "liveLinkUntil": "...",
      "memberCount": "...",
      "role": "...",
      "together": "..."
    },
    "shift": {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "name": "...",
      "overtime": "...",
      "typeId": "..."
    },
    "startAt": "string(date-time)",
    "status": "string",
    "stepDone": "integer(int32)",
    "stepTotal": "integer(int32)",
    "team": {
      "categoryType": "...",
      "color": "...",
      "handedOver": "...",
      "id": "...",
      "myPlace": "...",
      "name": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "shift": "..."
    },
    "title": "string"
  }
]
```
응답 400 (to가 from보다 앞서거나 같음, 또는 to − from이 92×24시간을 넘음):
```json
[
  {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "string(date)"
    ],
    "courseStops": [
      "..."
    ],
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "lunar": {
      "calendar": "...",
      "day": "...",
      "leap": "...",
      "month": "..."
    },
    "milestoneDays": [
      "integer(int32)"
    ],
    "occurrenceAllDay": "boolean",
    "occurrenceDate": "string(date)",
    "occurrenceEndAt": "string(date-time)",
    "occurrenceLocation": "string",
    "occurrenceOverrides": [
      "..."
    ],
    "occurrenceStartAt": "string(date-time)",
    "occurrenceTitle": "string",
    "originalDate": "string(date)",
    "overridden": "boolean",
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "integer(int32)"
    ],
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "sharing": {
      "categoryType": "...",
      "hasLiveLink": "...",
      "liveLinkUntil": "...",
      "memberCount": "...",
      "role": "...",
      "together": "..."
    },
    "shift": {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "name": "...",
      "overtime": "...",
      "typeId": "..."
    },
    "startAt": "string(date-time)",
    "status": "string",
    "stepDone": "integer(int32)",
    "stepTotal": "integer(int32)",
    "team": {
      "categoryType": "...",
      "color": "...",
      "handedOver": "...",
      "id": "...",
      "myPlace": "...",
      "name": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "shift": "..."
    },
    "title": "string"
  }
]
```

## GET /v1/schedules/overdue
밀린 일 조회
인증: 필요 (Bearer)

마감이 asOf보다 앞인데 아직 체크하지 않은 일정. 예정 탭과 오늘 칸이 맨 위 한 묶음으로 그린다.
**asOf는 사용자 시간대의 오늘 0시**다 — 오늘 마감은 아직 밀린 것이 아니다.
성격이 할 일·단계인 종류만 센다. 챌린지의 놓친 회차는 오늘로 넘어오지 않는다.
반복하는 일정은 빼고 센다. **마감이 asOf 전 90일 안인 것만** 민다 — 그보다 오래된 것은 이 묶음에서만 빠지고 일정은 그대로다.
한 번에 100건까지 주고, 잘리기 전의 전체 수(90일 안)를 total로 함께 준다.

파라미터:
- `asOf` (query, 필수): string(date-time)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "courseStops": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "startAt": "...",
      "status": "...",
      "stepDone": "...",
      "stepTotal": "...",
      "team": "...",
      "title": "..."
    }
  ],
  "total": "integer(int64)"
}
```

## GET /v1/schedules/range
기간 내 일정 조회
인증: 필요 (Bearer)

월간 캘린더 그리드용. from~to 기간과 겹치는 일정을 페이지 메타 없이 전부 반환한다. 둘 다 필수다. 반복 일정은 계열이 아직 끝나지 않았으면 첫 회차가 기간보다 앞서도 포함하며, 회차로 펼치지 않고 계열 행을 한 번만 돌려준다 — 그 기간에 실제 회차가 없는 계열(월요일에만 도는 회의를 수요일 하루로 물은 경우)도 들어 있다. "이 기간에 실제로 무엇이 있나"에 답하려면 GET /v1/schedules/occurrences를 쓴다. 반복 계열 항목에는 occurrenceOverrides(회차 예외 전부 — 지움·옮김·이 회차만 이름/장소, 원래 날짜 순)가 기간과 상관없이 실린다. 반복이 아니거나 예외가 없으면 빈 배열이다. 옮긴 회차가 기간과 겹치는 계열은 계열 자체가 기간 밖이어도 든다. completedDates에는 기간 안으로 옮겨 온 회차의 원래 날짜 기록도 든다.

파라미터:
- `from` (query, 필수): string(date-time)
- `to` (query, 필수): string(date-time)

응답 200 (조회 성공):
```json
[
  {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "string(date)"
    ],
    "courseStops": [
      "..."
    ],
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "lunar": {
      "calendar": "...",
      "day": "...",
      "leap": "...",
      "month": "..."
    },
    "milestoneDays": [
      "integer(int32)"
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "integer(int32)"
    ],
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "sharing": {
      "categoryType": "...",
      "hasLiveLink": "...",
      "liveLinkUntil": "...",
      "memberCount": "...",
      "role": "...",
      "together": "..."
    },
    "shift": {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "name": "...",
      "overtime": "...",
      "typeId": "..."
    },
    "startAt": "string(date-time)",
    "status": "string",
    "stepDone": "integer(int32)",
    "stepTotal": "integer(int32)",
    "team": {
      "categoryType": "...",
      "color": "...",
      "handedOver": "...",
      "id": "...",
      "myPlace": "...",
      "name": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "shift": "..."
    },
    "title": "string"
  }
]
```
응답 400 (to가 from보다 앞서거나 기간이 허용 범위를 초과함):
```json
[
  {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "string(date)"
    ],
    "courseStops": [
      "..."
    ],
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "lunar": {
      "calendar": "...",
      "day": "...",
      "leap": "...",
      "month": "..."
    },
    "milestoneDays": [
      "integer(int32)"
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "integer(int32)"
    ],
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "sharing": {
      "categoryType": "...",
      "hasLiveLink": "...",
      "liveLinkUntil": "...",
      "memberCount": "...",
      "role": "...",
      "together": "..."
    },
    "shift": {
      "breakMinutes": "...",
      "code": "...",
      "color": "...",
      "name": "...",
      "overtime": "...",
      "typeId": "..."
    },
    "startAt": "string(date-time)",
    "status": "string",
    "stepDone": "integer(int32)",
    "stepTotal": "integer(int32)",
    "team": {
      "categoryType": "...",
      "color": "...",
      "handedOver": "...",
      "id": "...",
      "myPlace": "...",
      "name": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "shift": "..."
    },
    "title": "string"
  }
]
```

## GET /v1/schedules/search
일정 검색
인증: 필요 (Bearer)

제목·장소·설명 부분 일치(q), 카테고리(categoryId), 기간(period)을 AND로 묶어 검색한다. q는 대소문자를 가리지 않고 %·_ 도 그냥 문자로 다룬다. period는 ALL(기본)·UPCOMING·PAST이고, UPCOMING은 startAt 오름차순, ALL·PAST는 내림차순으로 정렬한다. 세 조건이 모두 비어 있으면 사용자의 일정 전체를 페이지로 돌려준다. 반복 일정은 계열이 끝났는지로 기간을 판정하며, 회차로 펼치지 않고 계열 행을 한 번만 돌려준다. 페이징은 GET /v1/schedules와 같은 커서 방식이고, 조건을 바꾸면 커서 없이 다시 시작한다. totalElements는 조건에 맞는 전체 개수로 첫 페이지(cursor 없음)에서만 채워지고 limit과 무관하다 — 이후 페이지와 GET /v1/schedules에서는 null이다. shared=true는 앱의 "공유" 종류로, 공유받은 일정만 찾는다(공유받은 일정에는 내 종류가 없어 categoryId와 함께 주면 비어 있다).

파라미터:
- `q` (query, 선택): string
- `categoryId` (query, 선택): string(uuid)
- `period` (query, 선택): ALL | UPCOMING | PAST
- `shared` (query, 선택): boolean
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "courseStops": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "startAt": "...",
      "status": "...",
      "stepDone": "...",
      "stepTotal": "...",
      "team": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400 (limit이 허용 범위를 벗어났거나 cursor·period 형식이 잘못됨):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "color": "...",
      "completedDates": "...",
      "courseStops": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "occurrenceOverrides": "...",
      "readOnly": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "reminderMinutesBeforeList": "...",
      "sharing": "...",
      "shift": "...",
      "startAt": "...",
      "status": "...",
      "stepDone": "...",
      "stepTotal": "...",
      "team": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /v1/schedules/{id}
일정 상세 조회
인증: 필요 (Bearer)

일정 하나를 id로 조회한다. 반복 계열이면 occurrenceOverrides(회차 예외 전부)가 목록(/range)과 같은 모양으로 실린다. 반복 계열의 steps[].done은 회차마다다 — occurrenceDate(회차의 원래 날짜)를 주면 그 회차, 없으면 '지금 회차'(사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫 회차, 지운 회차는 건너뜀)의 체크다. 함께 보는 일정이면 sharing(내 자리·함께하는 사람 수·소유자 닉네임)과 lastEdit(함께 보는 값의 마지막 수정)이 실린다. 함께하는 사람에게 categoryId·reminderMinutesBeforeList는 그 사람의 것이고, 외부 캘린더 짝과 근거는 비어 있다. 근무의 연장(개인 근무 shift.overtime · 모임 근무 team.shift.overtime)은 보는 사람 자신이 남긴 것만 실린다 — 함께하는 사람·모임장·다른 멤버에게는 빠진다. 목록(/range·/occurrences·검색)도 같다.

파라미터:
- `id` (path, 필수): string(uuid)
- `occurrenceDate` (query, 선택): string(date)

응답 200 (조회 성공):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

## PATCH /v1/schedules/{id}
일정 수정
인증: 필요 (Bearer)

준 필드만 바꾼다. readOnly 일정(외부 캘린더에서 가져온 것)은 외부 캘린더 짝(externalCalendar*)만 바꿀 수 있고, 그 밖의 칸을 주면 409다. 회차를 정하는 칸(시각·길이·종일·시간대·주기·요일·끝·처음 해)이 바뀌면 회차 예외를 정리한다 — 키 날짜가 새 규칙의 회차가 아닌 예외는 지우고, 반복을 끄면 전부 지운다. 같은 값을 다시 보내면(옛 앱) 예외는 그대로다. 응답의 occurrenceOverrides는 정리한 뒤의 것이다. 함께하는 사람의 categoryId·reminderMinutesBeforeList는 그 사람의 것으로 적고(보기만 가능해도 된다), 나머지 칸은 소유자의 일정에 적는다(편집 가능이어야 한다). 메모 길이 규칙은 생성과 같다 — 공유 일정도 소유자의 요금제로 재고, fromCalendarSync=true면 한도 없이 받는다. description을 싣지 않으면(null) 메모는 그대로이고 길이를 재지 않는다. 개인 근무: 시각만 바꾸면 시간대·약칭·이름·색은 그대로이고 근무 날만 새 시작으로 다시 센다. shiftTypeId를 실으면 시간대를 바꾸고 약칭·이름·색을 다시 복사하며, 함께 보낸 시각이 지금과 같으면 새 시간대의 시각으로 채운다. 근무 종류의 일정에는 반복을 붙일 수 없다. fromCalendarSync=true인 제목 끝의 " · {약칭}"은 떼고 적는다. 음력(lunar): 실으면 새 시작 날(일정 시간대)과 정확히 맞아야 한다(규칙·코드는 생성과 같다). startAt을 함께 보내며 lunar를 비우면(null) 양력으로 바꾼다(음력 줄을 지운다). startAt 없이 비운 수정과 fromCalendarSync=true인 수정은 음력을 그대로 둔다 — 그때 시작 날이 옮겨지면 새 날의 음력 날을 따른다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "clearCategory": "boolean",
  "clearExternalCalendar": "boolean",
  "clearRecurrenceEndAt": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "shiftTypeId": "string(uuid)",
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

응답 200 (수정 성공):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 400 (SHIFT_NO_RECURRENCE(근무 종류에 반복) · SHIFT_TYPE_NOT_FOUND(그 종류의 시간대가 아님) · SHIFT_TYPE_REQUIRED(고친 결과가 근무 종류인데 개인 근무(shift)가 없음 — 다른 종류에서 근무 종류로 옮기려면 shiftTypeId를 함께 보낸다) · LUNAR_CALENDAR_UNSUPPORTED · LUNAR_OUT_OF_RANGE · LUNAR_DATE_MISMATCH(생성과 같다)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 402 (메모가 소유자의 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 403 (readOnly 일정·근무표의 근무라 고칠 수 없음 (code SCHEDULE_READ_ONLY)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```
응답 409 (SHIFT_ALREADY_EXISTS — 그날 같은 시간대 근무가 이미 있음):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "color": "string",
  "completedDates": [
    "string(date)"
  ],
  "completedTotal": "integer(int64)",
  "courseStops": [
    {
      "day": "...",
      "id": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "lastEdit": {
    "at": "string(date-time)",
    "blocked": "boolean",
    "byMe": "boolean",
    "name": "string",
    "photoUrl": "string"
  },
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "occurrenceOverrides": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "readOnly": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "sharing": {
    "categoryType": "string",
    "hasLiveLink": "boolean",
    "liveLinkUntil": "string(date-time)",
    "memberCount": "integer(int32)",
    "ownerBlocked": "boolean",
    "ownerName": "string",
    "role": "string",
    "together": "..."
  },
  "shift": {
    "breakMinutes": "integer(int32)",
    "code": "string",
    "color": "string",
    "name": "string",
    "overtime": "...",
    "typeId": "string(uuid)"
  },
  "source": "string",
  "sourceAssets": [
    {
      "id": "...",
      "mimeType": "...",
      "sizeBytes": "...",
      "status": "...",
      "type": "..."
    }
  ],
  "sourceChannelName": "string",
  "sourceExternalMessageId": "string",
  "sourceMessage": "string",
  "sourcePlatform": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "steps": [
    {
      "done": "...",
      "id": "...",
      "sortOrder": "...",
      "title": "..."
    }
  ],
  "team": {
    "categoryType": "string",
    "color": "string",
    "handedOver": "boolean",
    "id": "string(uuid)",
    "myPlace": "string",
    "name": "string",
    "participantsCanEdit": "boolean",
    "pendingApplicationCount": "integer(int32)",
    "reconfirm": "...",
    "shift": "..."
  },
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

## DELETE /v1/schedules/{id}
일정 삭제
인증: 필요 (Bearer)

일정을 지운다. readOnly 일정은 지울 수 없다 — 원본에서 지우면 다음 동기화가 따라온다. 함께 보는 일정은 소유자가 지우면 모두에게서 사라지고, 함께하는 사람이 부르면 나가기다(그 사람 달력에서만 사라진다).

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 삭제 성공
응답 403: readOnly 일정·근무표의 근무라 지울 수 없음 (code SCHEDULE_READ_ONLY)
응답 404: 다른 사용자의 일정이거나 존재하지 않음

## POST /v1/schedules/{id}/analysis
일정 하나를 AI로 분석하기
인증: 필요 (Bearer)

일정의 제목·시각·종류·장소·하위 작업과 메모를 읽어 쓸 만한 것을 **제안으로** 내민다(✦ AI 분석).

- 메모 속 할 일 → 이 일정의 하위 작업 더하기(`ADD_STEPS`)
- 메모가 말하는 다른 일정("다음 미팅은 2주 뒤") → 새 일정(`CREATE`). 상대 날짜는 **이 일정의 날짜**로 푼다
- 메모와 어긋나는 제목·시각·장소·종류 → 이 일정 변경(`UPDATE`)

변경·하위 작업의 대상은 언제나 **이 일정 하나**다(찾지 않는다). 결과는 자동 모드여도 반영하지 않고 인박스의
확인 대기 제안으로 온다(`reviewReason: AUTOMATION_MODE`). 끝나면 SSE `interpretation.completed`가 나가고
기록의 `purpose`는 `ANALYZE`다. 내밀 것이 없었으면 `NO_SCHEDULE` + `failureReason: NOTHING_TO_CHANGE`다.

**고칠 수 있는 사람만 부른다** — 소유자이거나 함께 편집하는 사람(`EDITOR`). 한도는 **부른 사람** 것이고
제안도 부른 사람에게 간다. 함께 편집하는 사람은 그 제안을 수락할 수 있다(수락할 때 편집 자리를 다시 본다).

**메모가 비어 있어도 된다** — 제목만으로 분석한다. 메모가 **부른 사람의** 요금제 글자 수
(`limits.maxNotesLength`)보다 길면 막지 않고 앞에서부터 그만큼만 읽고, 읽은 글자 수를 `notesReadLength`에
싣는다(통째로 읽었으면 null). 그 사람에게 가린 메모·장소·하위 작업은 읽지 않는다.

같은 사람이 같은 일정을 이미 분석하고 있으면(대기·실행 중) 409 `ANALYSIS_IN_PROGRESS`이고 한도를 쓰지
않는다. 한도를 다 썼으면 요청은 보관함에 붙잡아 두고 402(`MONTHLY_INTERPRETATION_LIMIT`)다 — 글·사진 보내기와 같다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 202 (맡겼다. notesReadLength가 있으면 메모 앞부분만 읽었다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "notesReadLength": "integer(int32)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 402 (이번 달 AI 일정 변환을 다 썼다 — 요청은 보관함에 붙잡아 두었다 (code MONTHLY_INTERPRETATION_LIMIT)):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "notesReadLength": "integer(int32)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 403 (고칠 수 없는 자리 — 보기만(`SCHEDULE_VIEW_ONLY`)·체크만(`SCHEDULE_CHECK_ONLY`) 가능하거나, 외부 캘린더에서 가져온 일정(`SCHEDULE_READ_ONLY`)):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "notesReadLength": "integer(int32)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 404 (볼 수 없는 일정이거나 존재하지 않음):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "notesReadLength": "integer(int32)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```
응답 409 (이 일정을 이미 분석하고 있다 (code ANALYSIS_IN_PROGRESS). 한도를 쓰지 않았다):
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | NO_TODO_CATEGORY | STEPS_FULL | TEAM_UNAVAILABLE | PHOTO_UNAVAILABLE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "notesReadLength": "integer(int32)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD | WAITING"
}
```

## PUT /v1/schedules/{id}/completions/{date}
회차 완료 체크
인증: 필요 (Bearer)

그 날짜의 회차를 해냈다고 적는다. 하위 작업이 있으면 함께 체크한다 — 반복 일정은 그 회차의 체크만. **이미 적혀 있어도 204다** — 체크는 두 번 닿기 쉬운 자리라
두 번째를 실패로 만들지 않는다. 날짜는 앱이 정한다(사용자 시간대의 '그날'이다).
반복하지 않는 일정도 같은 길을 쓴다 — 회차가 하나뿐인 것으로 본다.
키는 회차의 **원래 날짜**다. 옮긴 회차를 옮긴 날짜로 보내면(옛 앱) 그 날짜가 규칙의 회차가 아니고 그날로
옮겨 온 회차가 하나뿐일 때 원래 날짜로 맞춰 적는다. 되돌리기도 같은 규칙이다.

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

응답 204: 적었거나, 이미 적혀 있었다
응답 404: 다른 사용자의 일정이거나 존재하지 않음

## DELETE /v1/schedules/{id}/completions/{date}
회차 완료 되돌리기
인증: 필요 (Bearer)

체크를 지운다. **없던 것을 지워도 204다.**

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

응답 204: 지웠거나, 없었다
응답 404: 다른 사용자의 일정이거나 존재하지 않음

## POST /v1/schedules/{id}/course-stops
여정 코스 더하기
인증: 필요 (Bearer)

여정 일정에 코스를 한 곳 이상 더한다(입력 줄 한 곳, 붙여넣은 여러 곳). **전부 넣거나 하나도 넣지 않는다.**
`day`는 여정의 날 중 하루, `time`은 `HH:mm` 벽시계 시각이고 비우면 그날의 "시간 미정"이다.
응답은 정렬된(날 → 시각, 없으면 뒤 → 적은 때) 전체 목록이다.

**한도: 여정 하나에 100곳, 이름 40자·장소 100자·메모 200자**(서버 설정). 늘리는 쪽만 막는다.
편집할 수 있는 사람(소유자·편집 가능)만 된다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "stops": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ]
}
```

응답 201 (더한 뒤의 전체 목록):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 400 (이름이 비었거나 글자 수를 넘음):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 403 (보기만·체크만 가능한 자리 — `code: SCHEDULE_VIEW_ONLY`·`SCHEDULE_CHECK_ONLY`):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 422 (여정이 아님(`NOT_ITINERARY`), 여정 기간 밖의 날(`COURSE_STOP_OUT_OF_RANGE`), 100곳을 넘김(`TOO_MANY_COURSE_STOPS`)):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```

## PUT /v1/schedules/{id}/course-stops/{stopId}
여정 코스 한 줄 고치기
인증: 필요 (Bearer)

한 줄을 **통째로** 바꾼다(날·시각·이름·장소·메모). 시각을 비우면 "시간 미정"으로 간다.
**날을 바꿀 때만** 여정 기간을 본다 — 기간을 줄여 밖에 남은 줄도 다른 칸은 고칠 수 있다.
응답은 정렬된 전체 목록이다.

파라미터:
- `id` (path, 필수): string(uuid)
- `stopId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "day": "string(date)",
  "location": "string",
  "memo": "string",
  "time": "string",
  "title": "string"
}
```

응답 200 (고친 뒤의 전체 목록):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 400 (이름이 비었거나 새로 늘린 글이 한도를 넘음):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 403 (보기만·체크만 가능한 자리):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 404 (일정이 없거나 그 일정에 그런 코스가 없음):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```
응답 422 (여정이 아님(`NOT_ITINERARY`), 기간 밖의 날로 옮김(`COURSE_STOP_OUT_OF_RANGE`)):
```json
[
  {
    "day": "string(date)",
    "id": "string(uuid)",
    "location": "string",
    "memo": "string",
    "time": "string",
    "title": "string"
  }
]
```

## DELETE /v1/schedules/{id}/course-stops/{stopId}
여정 코스 한 줄 지우기
인증: 필요 (Bearer)

되돌리기는 같은 값으로 코스 더하기를 다시 부른다 — 서버는 지운 줄을 들고 있지 않다.

파라미터:
- `id` (path, 필수): string(uuid)
- `stopId` (path, 필수): string(uuid)

응답 204: 지웠다
응답 403: 보기만·체크만 가능한 자리
응답 404: 일정이 없거나 그 일정에 그런 코스가 없음
응답 422: 여정이 아님(`NOT_ITINERARY`)

## GET /v1/schedules/{id}/edit-history
일정의 수정 기록
인증: 필요 (Bearer)

공유 일정·모임 일정에서 누가 언제 무엇을 무엇에서 무엇으로 바꿨는지, **새것부터**. 저장한 수정 하나가 한 줄이다.

**읽는 사람**: 일정에 함께하는 사람 — 소유자(모임 일정은 만든 사람)와 멤버(공유 일정은 자리와 상관없이, 모임 일정은
참여자 — "참여자도 수정할 수 있어요"가 꺼져 체크만 하는 참여자도). 모임 일정을 참여하지 않고 보는 자리(참여 요청에 답하지 않음·신청함·보기만 하는 모임장)는 403
`SCHEDULE_PARTICIPANT_ONLY`, 볼 수 없는 일정은 404다.

**남는 것**: 제목·날짜와 시각·장소·메모(바뀌었다는 것만, 글은 남기지 않는다)·반복·성격·코스(바뀌었다는 것만)·
하위 작업 목록·한 회차만 바꾸기·모임 일정의 "참여자도 수정할 수 있어요". 소유자의 수정도, AI 제안을 수락해 바뀐 것도 남는다. **남지 않는 것**: 완료 체크·
하위 작업 체크·각자의 알림·각자의 종류·색. 함께 보는 동안(모임 일정이거나 함께하는 사람이 있을 때)의 수정만 남고,
만든 줄(`CREATED`)은 이 기능이 나간 뒤 만든 일정에 하나 있다.

**가린 칸**: 소유자가 나에게 가린 메모·장소·하위 작업의 변경은 빠진다(그것만 바꾼 줄은 줄째로 빠진다).

**차단**: 고친 사람의 이름·사진은 다른 사람 줄과 같이 가린다 — 내가 차단한 사람은 `blocked: true`에 이름·사진이
null, 나를 차단한 사람은 이름·사진만 null.

**기록이 생기기 전의 일정**: 기록이 한 줄도 없고 "마지막 수정"이 있으면 그것을 `kind: LAST_EDIT` 한 줄(바뀐 칸 없음,
`id` null)로 준다. 상세의 `lastEdit`은 그대로다.

파라미터:
- `id` (path, 필수): string(uuid)
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (새것부터 한 페이지):
```json
{
  "content": [
    {
      "at": "...",
      "changes": "...",
      "editor": "...",
      "id": "...",
      "kind": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 400 (커서가 이 서버의 것이 아니거나 limit이 1~100 밖이다):
```json
{
  "content": [
    {
      "at": "...",
      "changes": "...",
      "editor": "...",
      "id": "...",
      "kind": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 403 (모임 일정을 참여하지 않고 보는 자리 (code SCHEDULE_PARTICIPANT_ONLY)):
```json
{
  "content": [
    {
      "at": "...",
      "changes": "...",
      "editor": "...",
      "id": "...",
      "kind": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 404 (볼 수 없는 일정이거나 존재하지 않음):
```json
{
  "content": [
    {
      "at": "...",
      "changes": "...",
      "editor": "...",
      "id": "...",
      "kind": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```

## DELETE /v1/schedules/{id}/members/me
함께 보는 일정에서 나가기
인증: 필요 (Bearer)

내 달력에서만 사라지고 다른 사람에게는 그대로 남는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 나갔다
응답 404: 다른 사용자의 일정이거나 존재하지 않음
응답 409: 소유자는 나갈 수 없음 (code SCHEDULE_OWNER_CANNOT_LEAVE)

## PATCH /v1/schedules/{id}/members/{userId}
함께하는 사람의 권한 바꾸기
인증: 필요 (Bearer)

소유자만. role은 공유 화면 limits.shareRoles 중 하나(EDITOR·CHECKER·VIEWER). 그 사람에게 가린 칸은 그대로다.

파라미터:
- `id` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "role": "EDITOR | CHECKER | VIEWER"
}
```

응답 204: 바꿨다
응답 402: 요금제가 허락하지 않는 권한 (code SHARE_OPTION_LIMIT)
응답 403: 소유자가 아님 (code SCHEDULE_OWNER_ONLY)
응답 404: 일정이 없거나, 그 사람이 함께하고 있지 않음 (code SCHEDULE_MEMBER_NOT_FOUND)

## DELETE /v1/schedules/{id}/members/{userId}
함께하는 사람 빼기
인증: 필요 (Bearer)

소유자만. 그 사람 캘린더에서 이 일정이 사라진다. 이미 빠졌어도 204. 켜진 링크가 있으면 다시 들어올 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 204: 뺐다
응답 403: 소유자가 아님 (code SCHEDULE_OWNER_ONLY)
응답 404: 일정이 없거나 소유자 자신을 빼려 함 (code SCHEDULE_MEMBER_NOT_FOUND)

## PUT /v1/schedules/{id}/occurrences/{date}
이 회차만 바꾸기
인증: 필요 (Bearer)

반복 계열의 회차 하나를 바꾼다(편집 화면의 "이 일정만"). {date}는 회차의 원래 날짜(사용자 프로필 시간대)다.
본문은 그 회차의 모습 전체이고, 계열에서 나오는 원래 회차와 **다른 칸만** 예외로 남는다 — 전부 같으면 예외가
없어진다(원래대로). 시각은 순간으로 견준다. 이미 지운 회차면 되살리며 고친다. 같은 요청을 두 번 보내도 같다.
종일로 옮기며 endAt을 비우면 계열 한 회차의 길이(없으면 하루)로 채운다. location이 빈 글이면 "이 회차는 장소 없음".
쓰면 계열의 version·updated_at이 오른다 — 그 사이 계열이 고쳐졌으면 409(다시 읽고 다시 시도).

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

요청 본문:
```json
{
  "allDay": "boolean",
  "endAt": "string(date-time)",
  "location": "string",
  "startAt": "string(date-time)",
  "title": "string"
}
```

응답 200 (바꿨다(예외가 없어졌으면 override가 null)):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```
응답 400 (끝이 시작보다 앞섬·종일이 아닌데 끝이 없음·제목이 비었거나 255자 초과):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```
응답 403 (가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```
응답 404 (일정이 없거나 남의 것, 또는 그 날짜가 지금 규칙의 회차가 아님 (code OCCURRENCE_NOT_FOUND)):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```
응답 409 (같은 계열을 다른 요청이 먼저 고침):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```
응답 422 (반복이 아님 (SCHEDULE_NOT_RECURRING) · 원래 날짜에서 366일 넘게 옮김 (OCCURRENCE_MOVE_TOO_FAR) · 계열 하나에 예외 500개 초과 (TOO_MANY_OCCURRENCE_OVERRIDES)):
```json
{
  "allDay": "boolean",
  "cancelled": "boolean",
  "location": "string",
  "occurrenceEndAt": "string(date-time)",
  "occurrenceStartAt": "string(date-time)",
  "originalDate": "string(date)",
  "overridden": "boolean",
  "override": {
    "allDay": "boolean",
    "cancelled": "boolean",
    "date": "string(date)",
    "endAt": "string(date-time)",
    "location": "string",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "scheduleId": "string(uuid)",
  "title": "string"
}
```

## DELETE /v1/schedules/{id}/occurrences/{date}
이 회차만 지우기
인증: 필요 (Bearer)

반복 계열의 회차 하나를 지운다. 옮김·이름은 버리고 지운 표시만 남는다. 두 번 불러도 204다.
완료 기록·하위 작업 체크는 지우지 않는다(원래대로 되돌리면 그대로 보인다). 남은 회차가 없어져도 막지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

응답 204: 지웠거나 이미 지워져 있었다
응답 403: 가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)
응답 404: 일정이 없거나 남의 것, 또는 그 날짜가 회차가 아님 (code OCCURRENCE_NOT_FOUND)
응답 409: 동시 수정
응답 422: 반복이 아님 (SCHEDULE_NOT_RECURRING) · 예외 500개 초과

## DELETE /v1/schedules/{id}/occurrences/{date}/override
회차를 원래대로
인증: 필요 (Bearer)

그 회차의 예외(지움·옮김·이름·장소)를 없앤다. 없으면 그대로 204다. 날짜가 지금 규칙의 회차가 아니어도 204다 — 지울 것이 없다. 기한이 없다.

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

응답 204: 원래대로다
응답 404: 일정이 없거나 남의 것

## POST /v1/schedules/{id}/occurrences/{date}/split
이 일정부터 앞으로 전부
인증: 필요 (Bearer)

그 회차부터 새 계열로 쪼갠다. 옛 계열은 전날에 끝나고(recurrenceEndAt = 그날 0시 − 1초, 사용자 시간대),
새 계열은 옛 계열의 칸을 복사한 위에 본문(PATCH /v1/schedules/{id}와 같은 모양)을 얹는다. 새 계열의 첫 회차는
그날의 원래 회차 시각이다(본문이 startAt을 주면 그것). interpretationId와 외부 캘린더 짝은 복사하지 않는다.
원래 날짜가 그날이거나 뒤인 회차 예외·완료 기록은 새 계열로 옮겨 가고, 하위 작업 목록은 같은 제목·순서로 새로 만든다.
그날이 계열의 첫 회차면 쪼개지 않고 계열을 고친다(previous는 null). 같은 요청을 두 번 보내면 두 번째는 404다.
챌린지·기념일 종류(또는 처음 해를 적은 매년 계열)는 쪼갤 수 없다 — 앱은 이 선택지를 숨긴다.

파라미터:
- `id` (path, 필수): string(uuid)
- `date` (path, 필수): string(date)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "clearCategory": "boolean",
  "clearExternalCalendar": "boolean",
  "clearRecurrenceEndAt": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "shiftTypeId": "string(uuid)",
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

응답 200 (쪼갰다(또는 첫 회차라 계열을 고쳤다)):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 400 (본문의 일정 칸이 잘못됨):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 402 (메모가 소유자의 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 403 (가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 404 (일정이 없거나 남의 것, 또는 그 날짜가 회차가 아님 (code OCCURRENCE_NOT_FOUND)):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 409 (동시 수정):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```
응답 422 (반복이 아님 (SCHEDULE_NOT_RECURRING) · 쪼갤 수 없는 계열 (SPLIT_NOT_SUPPORTED)):
```json
{
  "next": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  },
  "previous": {
    "allDay": "boolean",
    "anniversarySinceYear": "integer(int32)",
    "categoryId": "string(uuid)",
    "color": "string",
    "completedDates": [
      "..."
    ],
    "completedTotal": "integer(int64)",
    "courseStops": [
      "..."
    ],
    "description": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "interpretationId": "string(uuid)",
    "lastEdit": "...",
    "location": "string",
    "lunar": "...",
    "milestoneDays": [
      "..."
    ],
    "occurrenceOverrides": [
      "..."
    ],
    "readOnly": "boolean",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "recurrenceWeekdays": [
      "..."
    ],
    "reminderMinutesBeforeList": [
      "..."
    ],
    "sharing": "...",
    "shift": "...",
    "source": "string",
    "sourceAssets": [
      "..."
    ],
    "sourceChannelName": "string",
    "sourceExternalMessageId": "string",
    "sourceMessage": "string",
    "sourcePlatform": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "steps": [
      "..."
    ],
    "team": "...",
    "timezone": "string",
    "title": "string",
    "version": "integer(int64)"
  }
}
```

## POST /v1/schedules/{id}/series-edit-preview
모든 회차 수정 미리 보기
인증: 필요 (Bearer)

PATCH /v1/schedules/{id}로 보낼 본문을 그대로 받아, 저장하면 **원래대로 돌아가는(사라지는) 회차 예외**를 돌려준다.
저장하지 않는다. 새 앱이 저장 전에 "따로 바꾼 회차 N개가 원래대로 돌아가요"를 보여 줄 때 쓴다.
규칙은 실제 저장과 같다 — 요일·주기·첫날·끝·처음 해가 바뀌어 새 규칙에 없는 날짜의 예외, 반복을 끄면 전부.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryId": "string(uuid)",
  "clearCategory": "boolean",
  "clearExternalCalendar": "boolean",
  "clearRecurrenceEndAt": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "fromCalendarSync": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "shiftTypeId": "string(uuid)",
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string",
  "version": "integer(int64)"
}
```

응답 200 (사라질 예외 목록(없으면 droppedCount 0)):
```json
{
  "dropped": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "droppedCount": "integer(int32)"
}
```
응답 400 (본문의 일정 칸이 잘못됨):
```json
{
  "dropped": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "droppedCount": "integer(int32)"
}
```
응답 403 (가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)):
```json
{
  "dropped": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "droppedCount": "integer(int32)"
}
```
응답 404 (일정이 없거나 남의 것):
```json
{
  "dropped": [
    {
      "allDay": "...",
      "cancelled": "...",
      "date": "...",
      "endAt": "...",
      "location": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "droppedCount": "integer(int32)"
}
```

## POST /v1/schedules/{id}/share-links
초대 링크 만들기
인증: 필요 (Bearer)

소유자만. 비운 칸은 기본값 — 보기만 가능 · limits.shareDurations 첫 값 · 인원 없음(일정 한도까지) · 이름 없음 · 전부 보여 줌 — 이다. role은 limits.shareRoles 중 하나(비우면 VIEWER). duration은 limits.shareDurations 중 하나(비우면 첫 값), untilRevoked=true면 끄기 전까지(limits.untilRevoked일 때만, duration과 함께 보내면 400). seats는 1부터 남은 자리(limits.membersPerSchedule − 함께하는 사람 수)까지. label은 보낸 곳의 이름(앞뒤 공백을 떼고 30자까지). hiddenFields는 MEMO·LOCATION·STEPS 중에서(limits.hideFields일 때만). 한도는 소유자 기준이다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "duration": "string",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "label": "string",
  "role": "EDITOR | CHECKER | VIEWER",
  "seats": "integer(int32)",
  "untilRevoked": "boolean"
}
```

응답 201 (만들었다. url을 보낸다):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 400 (고를 수 없는 기간 (code SHARE_LINK_DURATION_NOT_ALLOWED) · 인원이 범위 밖 (code SHARE_LINK_SEATS_OUT_OF_RANGE) · 이름이 너무 김 (code SHARE_LINK_LABEL_TOO_LONG) · 기간과 무기한을 함께 보냄 (code SHARE_LINK_DURATION_WITH_UNTIL_REVOKED)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 402 (켜 둘 수 있는 링크 수를 넘음 (code SHARE_LINK_LIMIT) · 공유 중인 일정 수를 넘음 (code SHARED_SCHEDULE_LIMIT) · 요금제가 허락하지 않는 옵션 — 권한·가림·무기한 (code SHARE_OPTION_LIMIT)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 403 (외부 캘린더에서 가져온 일정·근무표의 근무 (code SCHEDULE_READ_ONLY)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 409 (모임 일정 (code TEAM_SCHEDULE_NOT_SHAREABLE)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```

## PATCH /v1/schedules/{id}/share-links/{linkId}
초대 링크 고치기
인증: 필요 (Bearer)

소유자만. 켜진 링크의 권한·이름·가릴 칸·인원·기간을 바꾼다 — 주소·QR은 그대로다. 보낸 칸만 바뀌고 비운 칸은 그대로다. 기간(duration·untilRevoked)은 지금부터 다시 센다. 인원(seats)은 이 링크로 들어와 함께하는 사람보다 적을 수 없고 그 수 + 일정의 남은 자리까지다. allSeats=true면 일정 한도까지 받는다. 자리·가린 칸은 이제부터 들어오는 사람에게만 적용되고 이미 들어온 사람의 자리와 가린 칸은 바뀌지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)
- `linkId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allSeats": "boolean",
  "duration": "string",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "label": "string",
  "role": "EDITOR | CHECKER | VIEWER",
  "seats": "integer(int32)",
  "untilRevoked": "boolean"
}
```

응답 200 (바꾼 링크):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 400 (이름이 너무 김 (code SHARE_LINK_LABEL_TOO_LONG) · 인원이 범위 밖 · 고를 수 없는 기간):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 402 (요금제가 허락하지 않는 권한·가림·끄기 전까지 (code SHARE_OPTION_LIMIT)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 403 (소유자가 아님 (code SCHEDULE_OWNER_ONLY)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 404 (일정이나 링크가 없음):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```
응답 410 (끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)):
```json
{
  "createdAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hiddenFields": [
    "MEMO | LOCATION | STEPS"
  ],
  "id": "string(uuid)",
  "joined": "integer(int32)",
  "label": "string",
  "role": "string",
  "seats": "integer(int32)",
  "url": "string"
}
```

## DELETE /v1/schedules/{id}/share-links/{linkId}
초대 링크 끄기
인증: 필요 (Bearer)

소유자만. 이미 꺼졌어도 204다. 그 링크로 이미 들어온 사람은 그대로 남는다.

파라미터:
- `id` (path, 필수): string(uuid)
- `linkId` (path, 필수): string(uuid)

응답 204: 껐다
응답 403: 소유자가 아님 (code SCHEDULE_OWNER_ONLY)
응답 404: 일정이나 링크가 없음

## GET /v1/schedules/{id}/sharing
공유 화면
인증: 필요 (Bearer)

소유자는 사람·켜진 링크(url 포함)·한도를, 함께하는 사람은 사람만 본다(links·limits가 null). 한도 숫자는 여기에만 있다 — 앱은 요금제를 모른다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "limits": {
    "activeSharePerSchedule": "integer(int32)",
    "hideFields": "boolean",
    "membersPerSchedule": "integer(int32)",
    "shareDurations": [
      "..."
    ],
    "shareRoles": [
      "..."
    ],
    "sharedSchedules": "integer(int32)",
    "untilRevoked": "boolean"
  },
  "links": [
    {
      "createdAt": "...",
      "expiresAt": "...",
      "hiddenFields": "...",
      "id": "...",
      "joined": "...",
      "label": "...",
      "role": "...",
      "seats": "...",
      "url": "..."
    }
  ],
  "myRole": "string",
  "people": [
    {
      "blocked": "...",
      "joinedAt": "...",
      "joinedViaLabel": "...",
      "me": "...",
      "name": "...",
      "photoUrl": "...",
      "role": "...",
      "userId": "..."
    }
  ]
}
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
{
  "limits": {
    "activeSharePerSchedule": "integer(int32)",
    "hideFields": "boolean",
    "membersPerSchedule": "integer(int32)",
    "shareDurations": [
      "..."
    ],
    "shareRoles": [
      "..."
    ],
    "sharedSchedules": "integer(int32)",
    "untilRevoked": "boolean"
  },
  "links": [
    {
      "createdAt": "...",
      "expiresAt": "...",
      "hiddenFields": "...",
      "id": "...",
      "joined": "...",
      "label": "...",
      "role": "...",
      "seats": "...",
      "url": "..."
    }
  ],
  "myRole": "string",
  "people": [
    {
      "blocked": "...",
      "joinedAt": "...",
      "joinedViaLabel": "...",
      "me": "...",
      "name": "...",
      "photoUrl": "...",
      "role": "...",
      "userId": "..."
    }
  ]
}
```

## DELETE /v1/schedules/{id}/sharing
공유 멈추기
인증: 필요 (Bearer)

소유자만. 이 일정의 링크를 전부 곧바로 지우고(이미 보낸 링크를 열면 404 SHARE_LINK_NOT_FOUND) 함께하는 사람을 전부 뺀다. 내 일정은 그대로 남고, 공유 중인 일정 수에서 빠진다. 이미 멈췄어도 204.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 멈췄다
응답 403: 소유자가 아님 (code SCHEDULE_OWNER_ONLY)
응답 404: 다른 사용자의 일정이거나 존재하지 않음
응답 409: 모임 일정 — 참여자가 모두 빠진다 (code TEAM_SCHEDULE_NOT_SHAREABLE)

## PUT /v1/schedules/{id}/steps
단계 목록 바꾸기
인증: 필요 (Bearer)

단계 목록을 **통째로** 바꾼다. 순서 바꾸기·지우기·더하기가 한 번에 일어나는 화면이라
낱개 연산으로 나누지 않는다. **순서는 보낸 차례다** — sortOrder를 받지 않는다.
빈 배열을 보내면 단계를 모두 지운다.

**한도: 개수는 요금제(`/me/plan`의 `limits.maxStepsPerSchedule`), 제목은 40자.** 늘리는 쪽만 막는다 — 이미 더
많이 가진 목록은 줄이거나 그대로 다시 보내도 통과하고, 이미 있던 긴 제목은 그대로 두면 통과한다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "titles": [
    "string"
  ]
}
```

응답 200 (바뀐 목록):
```json
[
  {
    "done": "boolean",
    "id": "string(uuid)",
    "sortOrder": "integer(int32)",
    "title": "string"
  }
]
```
응답 400 (제목이 비었거나, 새로 쓴 제목이 40자를 넘음):
```json
[
  {
    "done": "boolean",
    "id": "string(uuid)",
    "sortOrder": "integer(int32)",
    "title": "string"
  }
]
```
응답 404 (다른 사용자의 일정이거나 존재하지 않음):
```json
[
  {
    "done": "boolean",
    "id": "string(uuid)",
    "sortOrder": "integer(int32)",
    "title": "string"
  }
]
```
응답 422 (요금제 한도를 넘게 늘리려 함 — `code: TOO_MANY_SCHEDULE_STEPS`):
```json
[
  {
    "done": "boolean",
    "id": "string(uuid)",
    "sortOrder": "integer(int32)",
    "title": "string"
  }
]
```

## PATCH /v1/schedules/{id}/steps/{stepId}
단계 체크
인증: 필요 (Bearer)

단계 하나를 체크하거나 되돌린다. **단계를 다 해도 위 일정이 저절로 완료되지 않는다** —
마지막 판단은 사람이 한다.
반복 일정은 목록(제목·순서)을 계열이 함께 쓰고 체크는 **회차마다** 따로다. 본문의 occurrenceDate(회차의
원래 날짜)로 회차를 가리키고, 없으면(옛 앱) "지금 회차" — 사용자 시간대 오늘을 포함해 그 뒤로 시작하는 첫
회차(지운 회차는 건너뜀) — 에 적는다. 반복이 아니면 occurrenceDate를 보지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)
- `stepId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "done": "boolean",
  "occurrenceDate": "string(date)"
}
```

응답 204: 바꿨다
응답 404: 그 일정에 그런 단계가 없음, 또는 occurrenceDate가 회차가 아님 (code OCCURRENCE_NOT_FOUND)

## PUT /v1/schedules/{id}/team/answer
참여 요청에 답하기
인증: 필요 (Bearer)

answer=JOIN(참여할게요 — 편집 자리로 캘린더에 들어간다)·DECLINE(못 가요). 못 간다고 했거나 답 없이 닫힌 요청에도 JOIN할 수 있다(참여로 바꾸기). 같은 답을 다시 보내도 성공. 답한 뒤의 myPlace를 돌려준다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "answer": "JOIN | DECLINE"
}
```

응답 200 (답했다):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 403 (끝난 모임의 일정 (code SCHEDULE_READ_ONLY)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 409 (요청을 받은 자리가 아님 (code TEAM_SCHEDULE_ANSWER_NOT_ALLOWED)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```

## GET /v1/schedules/{id}/team/applications
기다리는 참여 신청
인증: 필요 (Bearer)

일정 주인만. 신청한 차례로 [{userId, name, at(신청한 때)}].

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "at": "string(date-time)",
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  }
]
```
응답 403 (주인이 아님 (code SCHEDULE_OWNER_ONLY)):
```json
[
  {
    "at": "string(date-time)",
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  }
]
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
[
  {
    "at": "string(date-time)",
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  }
]
```

## POST /v1/schedules/{id}/team/applications/{userId}/accept
참여 신청 받기
인증: 필요 (Bearer)

일정 주인만. 신청자가 편집 자리로 캘린더에 들어간다. 이미 받았으면 그대로 성공.

파라미터:
- `id` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 204: 받았다
응답 403: 주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)
응답 404: 모임 일정이 아니거나 보이지 않음 · 그 사람의 기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLICATION_NOT_FOUND)

## POST /v1/schedules/{id}/team/applications/{userId}/decline
참여 신청 거절
인증: 필요 (Bearer)

일정 주인만. 거절된 사람은 다시 신청하지 못한다. 이미 거절했으면 그대로 성공.

파라미터:
- `id` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 204: 거절했다
응답 403: 주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)
응답 404: 모임 일정이 아니거나 보이지 않음 · 그 사람의 기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLICATION_NOT_FOUND)

## POST /v1/schedules/{id}/team/apply
참여 신청
인증: 필요 (Bearer)

myPlace가 CAN_APPLY일 때만. 거절된 신청은 다시 낼 수 없고, 취소했거나 나갔거나 닫힌 신청은 다시 낸다. 지난 일정에는 신청하지 못한다. 이미 신청했으면 그대로 성공.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (신청했다(myPlace=APPLIED)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 403 (끝난 모임의 일정 (code SCHEDULE_READ_ONLY)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 409 (신청할 수 없음 — 거절된 적 있음·신청 안 받음·요청 받음·이미 참여·기념일·지난 일정 (code TEAM_SCHEDULE_APPLY_NOT_ALLOWED)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```

## DELETE /v1/schedules/{id}/team/apply
참여 신청 취소
인증: 필요 (Bearer)

기다리는 신청을 취소한다. 이미 취소했으면 그대로 성공. 취소한 뒤의 myPlace를 돌려준다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (취소했다):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 409 (기다리는 신청이 없음 (code TEAM_SCHEDULE_APPLY_NOT_ALLOWED)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```

## PUT /v1/schedules/{id}/team/category-type
모임 일정의 성격 바꾸기
인증: 필요 (Bearer)

일정 주인만. 정리 규칙은 개인 종류의 성격 바꾸기와 같다 — 할 일에서 나가면 하위 작업을 메모로 옮기고, 반복을 새 성격에 맞추고(할 일·여정은 반복 없음, recurrence를 주면 챌린지는 그 반복), 여정이면 하루 종일로 접는다. 완료·체크 기록은 지우지 않는다(챌린지로 오가면 체크 방식만 바뀐다). 기념일과 다른 성격 사이는 409.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "categoryType": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY"
}
```

응답 204: 바꿨다
응답 403: 주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)
응답 404: 모임 일정이 아니거나 보이지 않음
응답 409: 기념일과 다른 성격 사이 (code TEAM_SCHEDULE_TYPE_CHANGE_NOT_ALLOWED)

## PUT /v1/schedules/{id}/team/dismissal
관심 없음
인증: 필요 (Bearer)

myPlace가 CAN_APPLY인 일정을 내 "참여할 수 있는 일정" 칸에서 빼 "관심 없는 일정"으로 모은다(목록의 dismissed=true). 자리는 그대로 CAN_APPLY라 그대로 신청할 수 있고, 신청하면 풀린다. 모임을 떠나면 지워지고 일정 시간이 바뀌어도 그대로다. 만든 사람에게 알리지 않고 배지도 바뀌지 않는다. 이미 두었으면 그대로 성공.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 두었다
응답 404: 모임 일정이 아니거나 보이지 않음
응답 409: 신청할 수 있는 자리가 아님 — 요청 받음·신청함·참여 중·거절됨·만든 사람·기념일 (code TEAM_SCHEDULE_DISMISS_NOT_ALLOWED)

## DELETE /v1/schedules/{id}/team/dismissal
관심 없음 풀기
인증: 필요 (Bearer)

다시 보기·되돌리기. 내 관심 없음을 지운다. 두지 않았어도 204.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 풀었다

## PUT /v1/schedules/{id}/team/participants-can-edit
모임 일정의 참여자 편집 바꾸기
인증: 필요 (Bearer)

일정 주인만(만든 사람, 넘겨받았으면 넘겨받은 관리자). participantsCanEdit=true면 참여자(myPlace PARTICIPANT)도 내용(제목·시간·장소·메모·반복·코스·하위 작업 목록)을 고친다(role EDITOR). false면 참여자는 완료·하위 작업 체크와 자기 알림만 한다(role CHECKER — 내용을 고치면 403 SCHEDULE_CHECK_ONLY). 성격 바꾸기는 이 값과 상관없이 주인만이다. 일정 내용이 아니라 version은 오르지 않는다. 같은 값이면 아무 일도 없이 204.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "participantsCanEdit": "boolean"
}
```

응답 204: 바꿨다
응답 400: participantsCanEdit가 없음
응답 403: 주인이 아님 (code SCHEDULE_OWNER_ONLY) · 끝난 모임 (SCHEDULE_READ_ONLY)
응답 404: 모임 일정이 아니거나 보이지 않음

## PUT /v1/schedules/{id}/team/reconfirm
다시 묻기에 답하기
인증: 필요 (Bearer)

날짜·시간이 바뀌어 다시 물은 것(team.reconfirm)에 답한다. occurrenceDate를 비우면 계열 전체, 있으면 그 회차의 것이다. JOIN — 참여로 남는다. DECLINE — 계열이면 일정에서 빠지고(나가기와 같다. 남은 요청·신청·회차 다시 묻기는 취소되고 신청 받는 일정이면 다시 신청할 수 있다), 회차면 그 회차만 빠진다(그 회차는 나에게만 취소로 보이고 함께하는 챌린지의 그 회차 분모에서 빠진다). 답하지 않으면 그 시각이 지나 닫히고 참여로 남는다. 일정 주인에게는 다시 묻기가 없다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "answer": "JOIN | DECLINE",
  "occurrenceDate": "string(date)"
}
```

응답 200 (답했다 — 답한 뒤의 내 자리(빠져서 보이지 않게 됐으면 없음)와 남은 다시 묻기):
```json
{
  "myPlace": "string",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "scheduleId": "string(uuid)"
}
```
응답 403 (끝난 모임의 일정 (code SCHEDULE_READ_ONLY)):
```json
{
  "myPlace": "string",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "scheduleId": "string(uuid)"
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "myPlace": "string",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "scheduleId": "string(uuid)"
}
```
응답 409 (기다리는 그 다시 묻기가 없음 — 이미 답함·닫힘·주인 (code TEAM_SCHEDULE_RECONFIRM_NOT_PENDING)):
```json
{
  "myPlace": "string",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "scheduleId": "string(uuid)"
}
```

## POST /v1/schedules/{id}/team/rejoin
기념일을 내 캘린더에 다시 넣기
인증: 필요 (Bearer)

멤버 모두의 일정(ANNIVERSARY)을 스스로 뺀 멤버(myPlace=REMOVED)만. 편집 자리로 다시 들어간다. 이미 참여자면 그대로 성공. 뺀 사람은 모임에 다시 들어와도 저절로 넣지 않는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (넣었다(myPlace=PARTICIPANT)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 403 (끝난 모임의 일정 (code SCHEDULE_READ_ONLY)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```
응답 409 (기념일이 아니거나 뺀 자리가 아님 (code TEAM_SCHEDULE_REJOIN_NOT_ALLOWED)):
```json
{
  "myPlace": "string",
  "scheduleId": "string(uuid)"
}
```

## GET /v1/schedules/{id}/team/responses
답 현황
인증: 필요 (Bearer)

일정 주인만(끝난 모임도). participants(함께하는 사람, 주인 제외)·pending(요청에 답 기다림)·declined(못 가요)·noResponse(일정이 시작할 때까지 답이 없어 닫힘).

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "declined": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "noResponse": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participants": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "pending": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ]
}
```
응답 403 (주인이 아님 (code SCHEDULE_OWNER_ONLY)):
```json
{
  "declined": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "noResponse": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participants": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "pending": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ]
}
```
응답 404 (모임 일정이 아니거나 보이지 않음):
```json
{
  "declined": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "noResponse": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participants": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "pending": [
    {
      "at": "...",
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ]
}
```

## PUT /v1/schedules/{scheduleId}/overtime
연장 남기기·고치기
인증: 필요 (Bearer)

근무 일정 하나에 내 연장을 남긴다. 이미 있으면 덮는다(근무 하나 × 사람 하나에 연장 하나). 남긴 사람만 본다 — 일정 응답의
shift.overtime(개인 근무)·team.shift.overtime(모임 근무)에 보는 사람 자신의 것만 실린다.
언제든 남긴다. 근무가 끝나기 전(지금 < 일정 endAt)에 남긴 것은 "연장 예정"이고 끝난 뒤에는 그냥 "연장"이다 — 따로 칸이
없고 앱이 일정 endAt과 지금으로 가른다. 연장 예정(근무 종료 후)이 있으면 근무 종료 알림은 예정이 끝나는 시각에
"연장 예정 {길이}대로 근무했나요?"로 간다. 근무가 끝난 뒤에 남기거나 고치면 그 근무에는 근무 종료 알림이 가지 않는다.
누가: 개인 근무(응답에 shift가 있는 일정)는 그 일정 주인만, 모임 근무(team.shift가 있는 일정)는 그 근무에 배정된 멤버 본인만. 모임장·다른 멤버·남의 일정·지운 일정은 404(없는 일정과 같다), 근무가 아닌 일정은 400 NOT_A_SHIFT.

파라미터:
- `scheduleId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "minutes": "integer(int32)",
  "note": "string",
  "side": "BEFORE | AFTER"
}
```

응답 200 (남긴 연장 {minutes, side, note?}):
```json
{
  "minutes": "integer(int32)",
  "note": "string",
  "side": "string"
}
```
응답 400 (SHIFT_OVERTIME_INVALID(minutes 1~720 밖·side 없음·note 200자 초과) · NOT_A_SHIFT · 형식 오류(side가 BEFORE|AFTER 밖)):
```json
{
  "minutes": "integer(int32)",
  "note": "string",
  "side": "string"
}
```
응답 404 (없거나 지웠거나 내가 남길 수 없는 근무):
```json
{
  "minutes": "integer(int32)",
  "note": "string",
  "side": "string"
}
```

## DELETE /v1/schedules/{scheduleId}/overtime
연장 지우기
인증: 필요 (Bearer)

내 연장을 지운다. 없었어도 204다. 근무 종료 알림을 받기 전에 지우면 알림은 연장 없는 문구로 간다.누가: 개인 근무(응답에 shift가 있는 일정)는 그 일정 주인만, 모임 근무(team.shift가 있는 일정)는 그 근무에 배정된 멤버 본인만. 모임장·다른 멤버·남의 일정·지운 일정은 404(없는 일정과 같다), 근무가 아닌 일정은 400 NOT_A_SHIFT.

파라미터:
- `scheduleId` (path, 필수): string(uuid)

응답 204: 지웠음(없었어도)
응답 400: NOT_A_SHIFT
응답 404: 없거나 지웠거나 내가 남길 수 없는 근무

## POST /v1/schedules/{scheduleId}/overtime/answer
근무 종료 알림의 답
인증: 필요 (Bearer)

근무 종료 알림에서 앱을 열지 않고 누르는 두 버튼의 답. 그 뒤로 이 근무에는 다시 묻지 않는다. 같은 답을 다시 보내도 204다.
NONE([안 했어요]) — 연장을 건드리지 않는다(그사이 남긴 연장이 있으면 그대로).
AS_PLANNED([예정대로 기록]) — plannedMinutes(알림 data의 plannedMinutes)를 지금 예정과 맞춰 본다. 같으면 예정이
그대로 기록이다(연장 값은 바뀌지 않는다). 그사이 예정을 고쳤거나 지웠으면 409 SHIFT_OVERTIME_PLAN_CHANGED.
[했어요]·[시간 변경]은 이 끝점이 아니라 앱을 열어 연장 입력 창 → PUT /v1/schedules/{scheduleId}/overtime이다.
누가: 개인 근무(응답에 shift가 있는 일정)는 그 일정 주인만, 모임 근무(team.shift가 있는 일정)는 그 근무에 배정된 멤버 본인만. 모임장·다른 멤버·남의 일정·지운 일정은 404(없는 일정과 같다), 근무가 아닌 일정은 400 NOT_A_SHIFT.

파라미터:
- `scheduleId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "answer": "NONE | AS_PLANNED",
  "plannedMinutes": "integer(int32)"
}
```

응답 204: 답을 남겼음
응답 400: SHIFT_OVERTIME_INVALID(answer 없음·AS_PLANNED인데 plannedMinutes 없음) · NOT_A_SHIFT · 형식 오류
응답 404: 없거나 지웠거나 내가 남길 수 없는 근무
응답 409: SHIFT_OVERTIME_PLAN_CHANGED — 알림 뒤에 연장 예정이 바뀌었거나 지워졌음

## POST /v1/share-links/accept
초대 링크로 참여
인증: 필요 (Bearer)

동시에 들어와도 자리를 넘지 않는다(일정 행 잠금). 일정 한도와 링크 인원(seats) 둘 다 맞아야 들어온다. 이미 함께하던 사람과 소유자는 200 joined=false — 자리는 그대로다(링크가 권한을 올려 주지 않는다). 새 사람의 카테고리는 비어 있다(카테고리 없음). 링크의 가릴 칸은 이때 그 사람에게 옮겨 적는다.

요청 본문:
```json
{
  "token": "string"
}
```

응답 200 (참여했거나 이미 함께하고 있다):
```json
{
  "joined": "boolean",
  "role": "string",
  "scheduleId": "string(uuid)"
}
```
응답 404 (그런 링크가 없음 (code SHARE_LINK_NOT_FOUND)):
```json
{
  "joined": "boolean",
  "role": "string",
  "scheduleId": "string(uuid)"
}
```
응답 409 (일정의 자리나 링크의 인원이 다 참 (code SHARE_SEATS_FULL)):
```json
{
  "joined": "boolean",
  "role": "string",
  "scheduleId": "string(uuid)"
}
```
응답 410 (끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)):
```json
{
  "joined": "boolean",
  "role": "string",
  "scheduleId": "string(uuid)"
}
```

## POST /v1/share-links/resolve
초대 링크 열기(미리보기)
인증: 필요 (Bearer)

토큰은 본문으로 받는다(주소에 두면 접근 로그에 남는다). 아무것도 바꾸지 않는다. 메모는 싣지 않고 hasNotes만. 이 링크가 가리는 칸은 미리보기에서도 없다(location이 비고 hasNotes가 거짓). 자리가 다 찼어도 200이고 seats로 알린다 — seats.left는 일정의 남은 자리와 링크의 남은 자리 중 작은 것.

요청 본문:
```json
{
  "token": "string"
}
```

응답 200 (미리보기):
```json
{
  "allDay": "boolean",
  "alreadyMember": "boolean",
  "endAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hasNotes": "boolean",
  "isOwner": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "role": "string",
  "scheduleId": "string(uuid)",
  "seats": {
    "left": "integer(int32)",
    "limit": "integer(int32)",
    "used": "integer(int32)"
  },
  "sharedBy": {
    "name": "string",
    "photoUrl": "string"
  },
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (그런 링크가 없음 — 일정이 지워졌을 때도 (code SHARE_LINK_NOT_FOUND)):
```json
{
  "allDay": "boolean",
  "alreadyMember": "boolean",
  "endAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hasNotes": "boolean",
  "isOwner": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "role": "string",
  "scheduleId": "string(uuid)",
  "seats": {
    "left": "integer(int32)",
    "limit": "integer(int32)",
    "used": "integer(int32)"
  },
  "sharedBy": {
    "name": "string",
    "photoUrl": "string"
  },
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 410 (끝난 링크 (code SHARE_LINK_EXPIRED) · 꺼진 링크 (code SHARE_LINK_REVOKED)):
```json
{
  "allDay": "boolean",
  "alreadyMember": "boolean",
  "endAt": "string(date-time)",
  "expiresAt": "string(date-time)",
  "hasNotes": "boolean",
  "isOwner": "boolean",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "role": "string",
  "scheduleId": "string(uuid)",
  "seats": {
    "left": "integer(int32)",
    "limit": "integer(int32)",
    "used": "integer(int32)"
  },
  "sharedBy": {
    "name": "string",
    "photoUrl": "string"
  },
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

## POST /v1/team-invites/join
초대로 들어가기
인증: 필요 (Bearer)

token 또는 code 중 하나만. 모임이 AUTO면 바로 들어오고(JOINED), APPROVAL이면 가입 신청을 남긴다(REQUESTED, requestId). 이미 멤버이면 ALREADY_MEMBER, 신청 중이면 ALREADY_REQUESTED — 둘 다 200이고 아무것도 바뀌지 않는다. 마지막 자리에 여럿이 동시에 와도 한 명만 들어간다.

요청 본문:
```json
{
  "code": "string",
  "token": "string"
}
```

응답 200 (들어왔거나 신청했다):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 400 (token과 code를 둘 다 보냈거나 둘 다 비움):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 402 (내 모임 수가 한도 (code TEAM_LIMIT)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 403 (이 초대로는 들어갈 수 없음 (code TEAM_INVITE_DENIED)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 404 (그런 토큰·코드가 없음 (code TEAM_INVITE_NOT_FOUND)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 409 (멤버 자리가 다 참 (code TEAM_FULL)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 410 (초대가 꺼졌거나 기간 지남 (code TEAM_INVITE_GONE) · 끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```
응답 429 (코드를 너무 많이 틀림 (code TEAM_INVITE_CODE_ATTEMPTS)):
```json
{
  "outcome": "string",
  "requestId": "string(uuid)",
  "teamId": "string(uuid)"
}
```

## POST /v1/team-invites/resolve
초대 열기(미리보기)
인증: 필요 (Bearer)

token(링크·QR) 또는 code(6자리) 중 하나만 본문으로 보낸다. 아무것도 바꾸지 않는다. 들어갈 수 없어도 200이고 blockedReason으로 알린다 — INVITE_GONE(꺼졌거나 기간 지남) · TEAM_ENDED · DENIED(이 초대로는 못 들어옴) · TEAM_FULL · TEAM_LIMIT(내 모임 수). 이미 멤버이면 myState=MEMBER, 신청 중이면 PENDING. 틀린 코드는 사용자마다 10분에 10번까지 세고 넘으면 429(토큰은 세지 않는다).

요청 본문:
```json
{
  "code": "string",
  "token": "string"
}
```

응답 200 (미리보기):
```json
{
  "blockedReason": "string",
  "description": "string",
  "endsAt": "string(date-time)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myState": "string",
  "name": "string",
  "ownerId": "string(uuid)",
  "ownerName": "string",
  "ownerPhotoUrl": "string",
  "teamId": "string(uuid)",
  "upcomingCount": "integer(int32)"
}
```
응답 400 (token과 code를 둘 다 보냈거나 둘 다 비움):
```json
{
  "blockedReason": "string",
  "description": "string",
  "endsAt": "string(date-time)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myState": "string",
  "name": "string",
  "ownerId": "string(uuid)",
  "ownerName": "string",
  "ownerPhotoUrl": "string",
  "teamId": "string(uuid)",
  "upcomingCount": "integer(int32)"
}
```
응답 404 (그런 토큰·코드가 없음 — 새 초대로 바뀐 옛 토큰·코드도 (code TEAM_INVITE_NOT_FOUND)):
```json
{
  "blockedReason": "string",
  "description": "string",
  "endsAt": "string(date-time)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myState": "string",
  "name": "string",
  "ownerId": "string(uuid)",
  "ownerName": "string",
  "ownerPhotoUrl": "string",
  "teamId": "string(uuid)",
  "upcomingCount": "integer(int32)"
}
```
응답 429 (코드를 너무 많이 틀림 (code TEAM_INVITE_CODE_ATTEMPTS)):
```json
{
  "blockedReason": "string",
  "description": "string",
  "endsAt": "string(date-time)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myState": "string",
  "name": "string",
  "ownerId": "string(uuid)",
  "ownerName": "string",
  "ownerPhotoUrl": "string",
  "teamId": "string(uuid)",
  "upcomingCount": "integer(int32)"
}
```

## DELETE /v1/team-join-requests/{requestId}
가입 신청 취소
인증: 필요 (Bearer)

신청한 본인만. 다시 신청할 수 있다.

파라미터:
- `requestId` (path, 필수): string(uuid)

응답 204: 취소했다
응답 404: 내 신청이 아님 (code TEAM_JOIN_REQUEST_NOT_FOUND)
응답 409: 이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)

## GET /v1/teams
내 모임 목록
인증: 필요 (Bearer)

내가 모임장·멤버인 모임(들어온 차례) + 내가 남긴 기다리는 가입 신청 + {maxTeams, used}. 삭제 대기 중인 모임은 모임장에게만 보이고 그 줄에 purgeAt(완전 삭제 시각)이 있다. used는 진행·끝난 모임과 진행 중인 모임에 남긴 신청을 센다. 줄마다 nextSchedule은 내 캘린더(내가 만들었거나 멤버인 일정, 기념일 포함)에 든 그 모임 일정 중 아직 끝나지 않은 가장 이른 회차다 — 진행 중인 회차도 들고, 반복은 회차 예외(옮김·지움)와 내가 빠진 회차를 따르며, 숨긴·취소한 일정은 빠진다. 지금부터 92일 안에 없으면 null. pendingApplicationCount는 내가 관리하는 그 모임 일정에 기다리는 참여 신청 수다(없으면 0). 둘 다 읽을 때 센다.

응답 200 (조회 성공):
```json
{
  "limits": {
    "maxTeams": "integer(int32)",
    "used": "integer(int32)"
  },
  "requests": [
    {
      "color": "...",
      "createdAt": "...",
      "description": "...",
      "endsAt": "...",
      "imageUrl": "...",
      "imageUrlExpiresAt": "...",
      "memberCount": "...",
      "name": "...",
      "ownerName": "...",
      "ownerPhotoUrl": "...",
      "requestId": "...",
      "teamId": "...",
      "upcomingCount": "..."
    }
  ],
  "teams": [
    {
      "color": "...",
      "endsAt": "...",
      "id": "...",
      "imageUrl": "...",
      "imageUrlExpiresAt": "...",
      "memberCount": "...",
      "myRole": "...",
      "name": "...",
      "nextSchedule": "...",
      "pendingApplicationCount": "...",
      "pendingRequestCount": "...",
      "purgeAt": "...",
      "status": "..."
    }
  ]
}
```

## POST /v1/teams
모임 만들기
인증: 필요 (Bearer)

만든 사람이 모임장이 되고 초대 하나(7일)를 바로 만든다. 이름은 앞뒤 공백을 떼고 20자, 설명은 100자까지(화면에 보이는 글자로 센다 — 👨‍👩‍👧·🇰🇷도 한 글자). 공백·보이지 않는 글자만인 이름은 빈 이름. color는 필수, #RRGGBB(대문자로 저장). visibility는 비우면 PRIVATE(지금은 저장만 한다), joinPolicy는 비우면 APPROVAL. endsAt·endPolicy는 함께 보내거나 함께 비운다. imageObjectKey는 POST /v1/assets/upload-url이 준 objectKey(내 사진만). 내 모임 수(신청 중 포함)가 한도면 402.

요청 본문:
```json
{
  "color": "string",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "imageObjectKey": "string",
  "joinPolicy": "AUTO | APPROVAL",
  "name": "string",
  "visibility": "PRIVATE | PUBLIC"
}
```

응답 201 (만들었다. 모임 상세와 초대(url·code)):
```json
{
  "invite": {
    "code": "string",
    "expiresAt": "string(date-time)",
    "issuedAt": "string(date-time)",
    "joinedCount": "integer(int32)",
    "live": "boolean",
    "seatsLeft": "integer(int32)",
    "url": "string"
  },
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 400 (칸이 규칙에 맞지 않음 (code TEAM_NAME_BLANK · TEAM_NAME_TOO_LONG · TEAM_DESCRIPTION_TOO_LONG · TEAM_COLOR_INVALID · TEAM_END_INCOMPLETE · TEAM_ENDS_IN_PAST)):
```json
{
  "invite": {
    "code": "string",
    "expiresAt": "string(date-time)",
    "issuedAt": "string(date-time)",
    "joinedCount": "integer(int32)",
    "live": "boolean",
    "seatsLeft": "integer(int32)",
    "url": "string"
  },
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 402 (내 모임 수가 한도 (code TEAM_LIMIT)):
```json
{
  "invite": {
    "code": "string",
    "expiresAt": "string(date-time)",
    "issuedAt": "string(date-time)",
    "joinedCount": "integer(int32)",
    "live": "boolean",
    "seatsLeft": "integer(int32)",
    "url": "string"
  },
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 404 (내 사진이 아니거나 없는 objectKey):
```json
{
  "invite": {
    "code": "string",
    "expiresAt": "string(date-time)",
    "issuedAt": "string(date-time)",
    "joinedCount": "integer(int32)",
    "live": "boolean",
    "seatsLeft": "integer(int32)",
    "url": "string"
  },
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```

## GET /v1/teams/{id}
모임 상세
인증: 필요 (Bearer)

멤버이면 누구나. 삭제 대기 중인 모임은 모임장만. pendingRequestCount는 모임장에게만 있다. imageUrl은 서버가 만든 만료 주소다(imageUrlExpiresAt까지). nextSchedule·pendingApplicationCount는 목록 줄과 같은 규칙으로 센다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```

## PATCH /v1/teams/{id}
모임 고치기
인증: 필요 (Bearer)

모임장만. version 필수. 비운 칸은 그대로 — 설명은 빈 글로, 사진·끝나는 날은 clearImage·clearEnd로 지운다. 끝나는 날을 앞으로 일정보다 앞당길 수 없다. joinPolicy를 APPROVAL에서 AUTO로 바꾸며 acceptPendingRequests=true면 기다리던 신청을 신청한 차례로 자리가 되는 만큼 받는다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "acceptPendingRequests": "boolean",
  "clearEnd": "boolean",
  "clearImage": "boolean",
  "color": "string",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "imageObjectKey": "string",
  "joinPolicy": "AUTO | APPROVAL",
  "name": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```

응답 200 (고친 모임):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 400 (칸이 규칙에 맞지 않음 (code TEAM_* — 만들기와 같다)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 내 사진이 아님):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 409 (그 사이 바뀜 (code TEAM_CHANGED) · 끝나는 날이 앞으로 일정보다 앞 (code TEAM_ENDS_BEFORE_SCHEDULES, details[{latestScheduleEnd, endless}] — 끝없는 반복이면 latestScheduleEnd 없이 endless=true)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 410 (끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```

## DELETE /v1/teams/{id}
모임 삭제
인증: 필요 (Bearer)

모임장만. 바로 지우지 않고 삭제 대기(PENDING_DELETE)로 보낸다 — purgeAt(7일 뒤)까지 되살릴 수 있다. 기다리던 가입 신청은 거절로 닫힌다. 앞으로 일정이 있으면 409.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (삭제 대기가 된 모임(purgeAt 포함)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 409 (앞으로 일정이 있음 (code TEAM_HAS_UPCOMING_SCHEDULES, details[{scheduleId, title, startAt, creatorId, mine}])):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```
응답 410 (이미 삭제 대기 (code TEAM_ENDED)):
```json
{
  "color": "string",
  "createdAt": "string(date-time)",
  "description": "string",
  "endPolicy": "ARCHIVE | DELETE",
  "endsAt": "string(date-time)",
  "id": "string(uuid)",
  "imageUrl": "string",
  "imageUrlExpiresAt": "string(date-time)",
  "joinPolicy": "AUTO | APPROVAL",
  "maxMembers": "integer(int32)",
  "memberCount": "integer(int32)",
  "myRole": "string",
  "name": "string",
  "nextSchedule": {
    "allDay": "boolean",
    "categoryType": "string",
    "endAt": "string(date-time)",
    "scheduleId": "string(uuid)",
    "startAt": "string(date-time)",
    "title": "string"
  },
  "pendingApplicationCount": "integer(int32)",
  "pendingRequestCount": "integer(int32)",
  "purgeAt": "string(date-time)",
  "status": "string",
  "version": "integer(int64)",
  "visibility": "PRIVATE | PUBLIC"
}
```

## GET /v1/teams/{id}/invite
초대 보기
인증: 필요 (Bearer)

모임장만. 모임마다 초대는 하나, 기간은 7일 고정이다. 꺼졌거나 기간이 지났거나 진행 중인 모임이 아니면 live=false이고 url·code가 비어 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```

## POST /v1/teams/{id}/invite
새 초대 만들기
인증: 필요 (Bearer)

모임장만. 같은 자리에서 토큰·코드를 새로 뽑고 기간을 다시 7일로 둔다 — 이전 링크·QR·코드는 그 순간 쓸 수 없다(열면 404). 꺼져 있던 초대도 이것으로 다시 켠다. 지금 초대로 못 들어오던 사람(내보내짐·거절됨)도 새 초대로는 들어올 수 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (새 초대):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```
응답 410 (진행 중인 모임이 아님 (code TEAM_ENDED)):
```json
{
  "code": "string",
  "expiresAt": "string(date-time)",
  "issuedAt": "string(date-time)",
  "joinedCount": "integer(int32)",
  "live": "boolean",
  "seatsLeft": "integer(int32)",
  "url": "string"
}
```

## DELETE /v1/teams/{id}/invite
초대 끄기
인증: 필요 (Bearer)

모임장만. 이미 꺼졌어도 204다. 이미 들어온 사람은 그대로다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: 껐다
응답 403: 모임장이 아님 (code TEAM_OWNER_ONLY)
응답 404: 멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)

## GET /v1/teams/{id}/join-requests
가입 신청 목록
인증: 필요 (Bearer)

모임장만. 기다리는 신청, 신청한 차례.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "createdAt": "string(date-time)",
    "name": "string",
    "photoUrl": "string",
    "requestId": "string(uuid)",
    "userId": "string(uuid)"
  }
]
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
[
  {
    "createdAt": "string(date-time)",
    "name": "string",
    "photoUrl": "string",
    "requestId": "string(uuid)",
    "userId": "string(uuid)"
  }
]
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
[
  {
    "createdAt": "string(date-time)",
    "name": "string",
    "photoUrl": "string",
    "requestId": "string(uuid)",
    "userId": "string(uuid)"
  }
]
```

## POST /v1/teams/{id}/join-requests/{requestId}/accept
가입 신청 받기
인증: 필요 (Bearer)

모임장만. 신청한 사람이 멤버이 된다. 자리가 다 찼으면 409이고 신청은 기다리는 채로 남는다.

파라미터:
- `id` (path, 필수): string(uuid)
- `requestId` (path, 필수): string(uuid)

응답 204: 받았다
응답 403: 모임장이 아님 (code TEAM_OWNER_ONLY)
응답 404: 멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 이 모임에 그 신청이 없음 (code TEAM_JOIN_REQUEST_NOT_FOUND)
응답 409: 멤버 자리가 다 참 (code TEAM_FULL) · 이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)
응답 410: 진행 중인 모임이 아님 (code TEAM_ENDED)

## POST /v1/teams/{id}/join-requests/{requestId}/decline
가입 신청 거절
인증: 필요 (Bearer)

모임장만. 신청한 사람은 지금 초대로는 다시 들어올 수 없다(모임장이 새 초대를 만들면 그것으로는 들어올 수 있다).

파라미터:
- `id` (path, 필수): string(uuid)
- `requestId` (path, 필수): string(uuid)

응답 204: 거절했다
응답 403: 모임장이 아님 (code TEAM_OWNER_ONLY)
응답 404: 멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 이 모임에 그 신청이 없음 (code TEAM_JOIN_REQUEST_NOT_FOUND)
응답 409: 이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)

## POST /v1/teams/{id}/leave
모임 나가기
인증: 필요 (Bearer)

멤버은 내가 만든 앞으로 일정마다 새 관리자를 managers로 고른다(고를 일정이 없으면 본문 없이). 빠졌거나 후보가 아니면 409 + 고를 일정·후보. 후보는 그 일정의 참여자다 — 참여자가 없는 앞으로 일정은 고를 것이 없어 나가면 지워지고, 지난 일정은 가장 먼저 참여한 사람에게 넘어간다(없으면 지워진다). 고른 사람에게는 "관리자가 됐어요" 알림이 간다. 멤버이 남은 모임장은 나갈 수 없다(모임장을 넘기거나 삭제). 혼자 남은 모임장이 나가면 삭제와 같다 (teamDeleted=true, 7일 안에 되살릴 수 있다).

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "managers": [
    {
      "scheduleId": "...",
      "userId": "..."
    }
  ]
}
```

응답 200 (나갔다):
```json
{
  "teamDeleted": "boolean"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "teamDeleted": "boolean"
}
```
응답 409 (멤버이 남은 모임장 (code TEAM_OWNER_CANNOT_LEAVE) · 관리자를 골라야 함 (code TEAM_MANAGER_REQUIRED, details[{scheduleId, title, startAt, candidates}])):
```json
{
  "teamDeleted": "boolean"
}
```
응답 410 (이미 삭제 대기인 모임의 모임장 (code TEAM_ENDED)):
```json
{
  "teamDeleted": "boolean"
}
```

## GET /v1/teams/{id}/leave-preview
모임 나가기 미리 보기
인증: 필요 (Bearer)

나가기 전 화면(D7·D7c)이 쓴다. 바꾸지 않는다. 멤버이면 내 캘린더에서 사라질 이 모임 일정 수(지난 것 포함), 관리자를 골라야 하는 내 앞으로 일정과 후보(그 일정의 참여자, 이름 포함), 함께하는 사람이 없어 나가면 지워질 내 앞으로 일정, 가장 먼저 참여한 사람에게 저절로 넘어갈 내 지난 일정 수를 준다. 혼자 남은 모임장은 loneOwner=true(나가면 삭제와 같다). 보여 준 뒤 바뀐 것은 나가기의 409 TEAM_MANAGER_REQUIRED가 막는다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (나가면 생길 일):
```json
{
  "autoHandedOver": "integer(int32)",
  "deletedOnLeave": [
    {
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "loneOwner": "boolean",
  "needsManager": [
    {
      "candidates": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "schedulesLeavingCalendar": "integer(int32)"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "autoHandedOver": "integer(int32)",
  "deletedOnLeave": [
    {
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "loneOwner": "boolean",
  "needsManager": [
    {
      "candidates": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "schedulesLeavingCalendar": "integer(int32)"
}
```
응답 409 (멤버이 남은 모임장 (code TEAM_OWNER_CANNOT_LEAVE)):
```json
{
  "autoHandedOver": "integer(int32)",
  "deletedOnLeave": [
    {
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "loneOwner": "boolean",
  "needsManager": [
    {
      "candidates": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "schedulesLeavingCalendar": "integer(int32)"
}
```
응답 410 (이미 삭제 대기인 모임의 모임장 (code TEAM_ENDED)):
```json
{
  "autoHandedOver": "integer(int32)",
  "deletedOnLeave": [
    {
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "loneOwner": "boolean",
  "needsManager": [
    {
      "candidates": "...",
      "scheduleId": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "schedulesLeavingCalendar": "integer(int32)"
}
```

## GET /v1/teams/{id}/members
멤버 목록
인증: 필요 (Bearer)

멤버이면 누구나. 모임장 먼저, 그다음 들어온 차례. 탈퇴·익명화된 사람은 name이 비어 있다.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "blocked": "boolean",
    "isMe": "boolean",
    "joinedAt": "string(date-time)",
    "name": "string",
    "photoUrl": "string",
    "role": "string",
    "userId": "string(uuid)"
  }
]
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
[
  {
    "blocked": "boolean",
    "isMe": "boolean",
    "joinedAt": "string(date-time)",
    "name": "string",
    "photoUrl": "string",
    "role": "string",
    "userId": "string(uuid)"
  }
]
```

## DELETE /v1/teams/{id}/members/{userId}
멤버 내보내기
인증: 필요 (Bearer)

모임장만. 그 사람이 만든 일정은 일정마다 가장 먼저 참여한 사람에게 넘어가고, 그 사람은 지금 초대로는 다시 들어올 수 없다(모임장이 새 초대를 만들면 그것으로는 들어올 수 있다).

파라미터:
- `id` (path, 필수): string(uuid)
- `userId` (path, 필수): string(uuid)

응답 204: 내보냈다
응답 400: 모임장 자신을 고름 (code TEAM_TARGET_IS_OWNER)
응답 403: 모임장이 아님 (code TEAM_OWNER_ONLY)
응답 404: 멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 그 사람이 멤버이 아님 (code TEAM_MEMBER_NOT_FOUND)
응답 410: 삭제 대기인 모임 (code TEAM_ENDED)

## PUT /v1/teams/{id}/owner
모임장 넘기기
인증: 필요 (Bearer)

모임장만. 두 사람의 자리를 한 번에 바꾼다 — 나는 멤버이 된다.

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "userId": "string(uuid)"
}
```

응답 204: 넘겼다
응답 400: 나 자신에게 넘김 (code TEAM_TARGET_IS_OWNER)
응답 403: 모임장이 아님 (code TEAM_OWNER_ONLY)
응답 404: 멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 넘겨받을 사람이 멤버이 아님 (code TEAM_MEMBER_NOT_FOUND)
응답 410: 삭제 대기인 모임 (code TEAM_ENDED)

## POST /v1/teams/{id}/restore
모임 되살리기
인증: 필요 (Bearer)

모임장만. 삭제 대기에서 7일 안이면 직전 상태(진행 또는 끝남)로 되돌린다. 그 사이 모임 수가 한도가 된 멤버은 빼고 되살린다(excludedMembers) — 초대로 다시 들어올 수 있다. 모임장 본인이 한도면 402.

파라미터:
- `id` (path, 필수): string(uuid)

응답 200 (되살린 모임과 돌아오지 못한 멤버):
```json
{
  "excludedMembers": [
    {
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 402 (모임장의 모임 수가 한도 (code TEAM_LIMIT)):
```json
{
  "excludedMembers": [
    {
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "excludedMembers": [
    {
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "excludedMembers": [
    {
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```
응답 409 (삭제 대기가 아니거나 7일이 지남 (code TEAM_NOT_RESTORABLE)):
```json
{
  "excludedMembers": [
    {
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "createdAt": "string(date-time)",
    "description": "string",
    "endPolicy": "ARCHIVE | DELETE",
    "endsAt": "string(date-time)",
    "id": "string(uuid)",
    "imageUrl": "string",
    "imageUrlExpiresAt": "string(date-time)",
    "joinPolicy": "AUTO | APPROVAL",
    "maxMembers": "integer(int32)",
    "memberCount": "integer(int32)",
    "myRole": "string",
    "name": "string",
    "nextSchedule": "...",
    "pendingApplicationCount": "integer(int32)",
    "pendingRequestCount": "integer(int32)",
    "purgeAt": "string(date-time)",
    "status": "string",
    "version": "integer(int64)",
    "visibility": "PRIVATE | PUBLIC"
  }
}
```

## GET /v1/teams/{teamId}/integrations
이 모임의 연동
인증: 필요 (Bearer)

멤버 누구나 본다(무엇을 읽고 있는지 모임이 알아야 한다). 끝난 모임은 연동이 해제돼 빈 목록이다. 삭제 대기 모임은 모임장만 보고 paused=true다(대화를 읽지 않는다).

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "connections": [
    {
      "accountLabel": "...",
      "connectedAt": "...",
      "connectedBy": "...",
      "id": "...",
      "paused": "...",
      "providerKey": "...",
      "rooms": "...",
      "status": "..."
    }
  ],
  "ownerName": "string",
  "paused": "boolean"
}
```
응답 404 (보이지 않는 모임. code=TEAM_NOT_FOUND):
```json
{
  "connections": [
    {
      "accountLabel": "...",
      "connectedAt": "...",
      "connectedBy": "...",
      "id": "...",
      "paused": "...",
      "providerKey": "...",
      "rooms": "...",
      "status": "..."
    }
  ],
  "ownerName": "string",
  "paused": "boolean"
}
```

## DELETE /v1/teams/{teamId}/integrations/{id}
연동 해제
인증: 필요 (Bearer)

모임장만. 제공자 쪽 구독을 풀고 토큰을 폐기한 뒤 연동을 지운다(고른 방·받은 메시지 포함). 폐기가 실패해도 삭제는 진행한다. 이미 만들어진 모임 일정과 올라온 AI가 찾은 일정은 남는다. 해제하면 연동 수에서 빠진다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

응답 204: 해제 성공
응답 403: 모임장이 아니다. code=TEAM_OWNER_ONLY
응답 404: 보이지 않는 모임이거나 이 모임의 연동이 아니다

## POST /v1/teams/{teamId}/integrations/{id}/refresh
액세스 토큰 갱신
인증: 필요 (Bearer)

모임장만. 리프레시 토큰이 거절되면 NEEDS_RECONSENT로 남기고 409를 준다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

응답 200 (갱신 성공 또는 이미 신선함):
```json
{
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "connectedBy": {
    "name": "string",
    "userId": "string(uuid)"
  },
  "id": "string(uuid)",
  "paused": "boolean",
  "providerKey": "string",
  "rooms": [
    {
      "externalRoomId": "...",
      "name": "..."
    }
  ],
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 403 (모임장이 아니다. code=TEAM_OWNER_ONLY):
```json
{
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "connectedBy": {
    "name": "string",
    "userId": "string(uuid)"
  },
  "id": "string(uuid)",
  "paused": "boolean",
  "providerKey": "string",
  "rooms": [
    {
      "externalRoomId": "...",
      "name": "..."
    }
  ],
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 404 (보이지 않는 모임이거나 이 모임의 연동이 아니다):
```json
{
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "connectedBy": {
    "name": "string",
    "userId": "string(uuid)"
  },
  "id": "string(uuid)",
  "paused": "boolean",
  "providerKey": "string",
  "rooms": [
    {
      "externalRoomId": "...",
      "name": "..."
    }
  ],
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 409 (다시 연결해야 한다):
```json
{
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "connectedBy": {
    "name": "string",
    "userId": "string(uuid)"
  },
  "id": "string(uuid)",
  "paused": "boolean",
  "providerKey": "string",
  "rooms": [
    {
      "externalRoomId": "...",
      "name": "..."
    }
  ],
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 502 (제공자와 통신하지 못했다):
```json
{
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "connectedBy": {
    "name": "string",
    "userId": "string(uuid)"
  },
  "id": "string(uuid)",
  "paused": "boolean",
  "providerKey": "string",
  "rooms": [
    {
      "externalRoomId": "...",
      "name": "..."
    }
  ],
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```

## GET /v1/teams/{teamId}/integrations/{id}/rooms
고른 대화방
인증: 필요 (Bearer)

멤버 누구나. 우리 저장소만 읽는다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404 (보이지 않는 모임이거나 이 모임의 연동이 아니다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## PUT /v1/teams/{teamId}/integrations/{id}/rooms
대화방 선택 저장
인증: 필요 (Bearer)

모임장만. 고른 방 전체를 받아 통째로 갈아 끼운다. 빈 배열은 아무것도 고르지 않았다는 뜻이다(구독도 지운다). 이름은 제공자 목록에서 가져오고 제공자가 주지 않은 id는 무시한다. 연동 하나가 고를 수 있는 방 수는 연동한 사람의 요금제다(무료 2개). 넘으면 제공자에게 묻기 전에 402로 막는다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "externalRoomIds": [
    "string"
  ]
}
```

응답 200 (저장 성공):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 402 (고를 수 있는 방 수를 넘었다. code=INTEGRATION_ROOM_LIMIT):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 403 (모임장이 아니다. code=TEAM_OWNER_ONLY):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404 (보이지 않는 모임이거나 이 모임의 연동이 아니다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 409 (제공자가 토큰을 거절했다. 다시 연결해야 한다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 502 (제공자가 목록을 주지 못했다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## GET /v1/teams/{teamId}/integrations/{id}/rooms/available
연동 계정이 참여 중인 대화방 전체
인증: 필요 (Bearer)

모임장만. 제공자에게 물어 온다. 이미 고른 방은 selected로 표시된다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 403 (모임장이 아니다. code=TEAM_OWNER_ONLY):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404 (보이지 않는 모임이거나 이 모임의 연동이 아니다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 409 (제공자가 토큰을 거절했다. 다시 연결해야 한다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 502 (제공자와 통신하지 못했다):
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## POST /v1/teams/{teamId}/integrations/{providerKey}/authorization
모임에 붙일 연동의 OAuth 인증 시작
인증: 필요 (Bearer)

모임장만, 진행 중인 모임에만. 서버가 state를 만들어 사용자·모임과 함께 저장하고 authorize URL을 준다. 콜백은 GET /v1/integrations/{providerKey}/callback 그대로이고 성공하면 앱 복귀 주소에 connectionId·teamId가 실린다. 연동 수는 내가 모임장인 모임들을 합쳐 센다(무료 2개). 넘으면 인가 창을 열기 전에 402로 막는다. 이 모임에 이 제공자의 재동의가 필요한 연동이 있으면 재연결일 수 있어 통과시키고 판정을 콜백에 맡긴다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `providerKey` (path, 필수): string

응답 200 (시작 성공):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 400 (메신저가 아닌 provider):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 402 (연동 수를 채웠다. code=INTEGRATION_LIMIT):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 403 (모임장이 아니다. code=TEAM_OWNER_ONLY):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 404 (보이지 않는 모임(TEAM_NOT_FOUND) 또는 카탈로그에 없는 provider):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 409 (아직 연결할 수 없는 provider):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 410 (진행 중이 아닌 모임. code=TEAM_ENDED):
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```

## GET /v1/teams/{teamId}/proposals
AI가 찾은 일정
인증: 필요 (Bearer)

멤버 누구나 본다. 진행 중인 모임의 확인을 기다리는 모임 제안, 새것부터. 끝난 모임·삭제 대기 모임은 빈 목록이다. 줄은 AI 탭 제안과 같은 모양이고 team(모임 꼬리표)·source(메신저·방 이름)가 차 있다. 모임 제안은 새 일정(CREATE)만 있다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "acceptedEdited": "boolean",
    "categoryNotFound": "string",
    "changeUnclearReason": "END_BEFORE_START | SERIES_DATE_FIXED | OCCURRENCE_COLLIDES | ANNIVERSARY_TIME | MULTI_DAY_ALL_DAY_TIME | NO_TIME_GIVEN",
    "confidence": "number(double)",
    "correctedById": "string(uuid)",
    "courseEdits": {
      "added": "...",
      "changed": "...",
      "removed": "...",
      "unmatched": "..."
    },
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "inviteAnswer": "string",
    "invites": [
      "..."
    ],
    "occurrenceDate": "string(date)",
    "occurrenceScope": "THIS | ALL",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "courseStops": "...",
      "courseTruncated": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "kind": "...",
      "location": "...",
      "lunar": "...",
      "newCategoryId": "...",
      "newTitle": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "settings": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "timeShiftMinutes": "...",
      "title": "..."
    },
    "proposedSteps": [
      "string"
    ],
    "recommendedCategoryId": "string(uuid)",
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "revertedAt": "string(date-time)",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED | STEP_ROOM_SHORT | STEPS_UNMATCHED | COURSE_UNCLEAR | COURSE_UNMATCHED | CATEGORY_UNCLEAR | CHANGE_UNCLEAR",
    "scheduleId": "string(uuid)",
    "source": {
      "providerKey": "...",
      "roomName": "..."
    },
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED",
    "stepEdits": {
      "checks": "...",
      "removals": "...",
      "renames": "...",
      "unchecks": "..."
    },
    "stepRoom": "integer(int32)",
    "stepsMovedToNote": "integer(int32)",
    "targetAfter": [
      "..."
    ],
    "targetCandidates": [
      "..."
    ],
    "targetRecurring": "boolean",
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "team": {
      "color": "...",
      "id": "...",
      "name": "...",
      "settings": "..."
    },
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL | ADD_STEPS | EDIT_STEPS | EDIT_COURSE | ANSWER_INVITE",
    "undoableUntil": "string(date-time)",
    "userCorrection": "string"
  }
]
```
응답 404 (보이지 않는 모임. code=TEAM_NOT_FOUND):
```json
[
  {
    "acceptedEdited": "boolean",
    "categoryNotFound": "string",
    "changeUnclearReason": "END_BEFORE_START | SERIES_DATE_FIXED | OCCURRENCE_COLLIDES | ANNIVERSARY_TIME | MULTI_DAY_ALL_DAY_TIME | NO_TIME_GIVEN",
    "confidence": "number(double)",
    "correctedById": "string(uuid)",
    "courseEdits": {
      "added": "...",
      "changed": "...",
      "removed": "...",
      "unmatched": "..."
    },
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "inviteAnswer": "string",
    "invites": [
      "..."
    ],
    "occurrenceDate": "string(date)",
    "occurrenceScope": "THIS | ALL",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryId": "...",
      "courseStops": "...",
      "courseTruncated": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "kind": "...",
      "location": "...",
      "lunar": "...",
      "newCategoryId": "...",
      "newTitle": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "settings": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "timeShiftMinutes": "...",
      "title": "..."
    },
    "proposedSteps": [
      "string"
    ],
    "recommendedCategoryId": "string(uuid)",
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "revertedAt": "string(date-time)",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED | STEP_ROOM_SHORT | STEPS_UNMATCHED | COURSE_UNCLEAR | COURSE_UNMATCHED | CATEGORY_UNCLEAR | CHANGE_UNCLEAR",
    "scheduleId": "string(uuid)",
    "source": {
      "providerKey": "...",
      "roomName": "..."
    },
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED | REVERTED | CORRECTED",
    "stepEdits": {
      "checks": "...",
      "removals": "...",
      "renames": "...",
      "unchecks": "..."
    },
    "stepRoom": "integer(int32)",
    "stepsMovedToNote": "integer(int32)",
    "targetAfter": [
      "..."
    ],
    "targetCandidates": [
      "..."
    ],
    "targetRecurring": "boolean",
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "team": {
      "color": "...",
      "id": "...",
      "name": "...",
      "settings": "..."
    },
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL | ADD_STEPS | EDIT_STEPS | EDIT_COURSE | ANSWER_INVITE",
    "undoableUntil": "string(date-time)",
    "userCorrection": "string"
  }
]
```

## POST /v1/teams/{teamId}/proposals/{id}/accept
모임 일정으로
인증: 필요 (Bearer)

멤버가 채워진 폼을 고쳐 저장한다. 몸통과 응답은 모임 일정 만들기(POST /v1/teams/{teamId}/schedules)와 같다(participantsCanEdit도 같고 비우면 false). 만든 사람은 누른 멤버이고 일정에 출처(메신저·방)와 원본 제안이 남는다. 제안은 수락으로 바뀌어 모두에게서 사라진다. 다른 멤버가 먼저 처리했으면 409 PROPOSAL_ALREADY_HANDLED. 모임 일정을 만들 수 없으면(끝나는 날 뒤 등) 제안은 그대로 남는다. 여정이면 courseStops도 일정과 한 번에 적는다(코스가 기간 밖이면 일정도 만들지 않는다). AI 대화에서 이 모임을 골라 요청한 제안(개인 목록·대화에 team 꼬리표를 달고 나온다)도 같은 길이다 — 요청한 사람만 처리하고 다른 멤버에게는 404다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "ALL | SELECTED",
  "categoryType": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY",
  "courseStops": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "participantsCanEdit": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "targetUserIds": [
    "string(uuid)"
  ],
  "timezone": "string",
  "title": "string"
}
```

응답 201 (만든 모임 일정):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 400 (모임 일정 칸이 규칙에 맞지 않는다):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (보이지 않는 모임이거나(TEAM_NOT_FOUND) 이 모임의 제안이 아니다):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 409 (이미 처리됐다(PROPOSAL_ALREADY_HANDLED) 또는 끝나는 날 뒤다(TEAM_SCHEDULE_AFTER_END)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 410 (진행 중이 아닌 모임. code=TEAM_ENDED):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

## POST /v1/teams/{teamId}/proposals/{id}/dismiss
무시
인증: 필요 (Bearer)

멤버 누구나. 제안을 거절로 적어 모두에게서 사라진다. 다른 멤버가 먼저 처리했으면 409 PROPOSAL_ALREADY_HANDLED. AI 대화에서 이 모임을 골라 요청한 제안은 요청한 사람만 무시한다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `id` (path, 필수): string(uuid)

응답 204: 무시함
응답 404: 보이지 않는 모임이거나(TEAM_NOT_FOUND) 이 모임의 제안이 아니다
응답 409: 이미 처리됐다. code=PROPOSAL_ALREADY_HANDLED
응답 410: 진행 중이 아닌 모임. code=TEAM_ENDED

## GET /v1/teams/{teamId}/roster-cards
모임 상세의 근무표 카드
인증: 필요 (Bearer)

이 모임에서 보는 사람이 볼 근무표 카드. 서버가 보는 사람에 맞춰 고른다.
모임장: 지우지 않은 근무표 전부 — 만드는 중·다듬기는 openWarnings, 신청 받기는 memberCount·submittedCount·deadline
(requestDeadline과 같다),
게시됨은 오늘 근무(today)와 pendingSwapApprovals(승인을 기다리는 근무 바꾸기 수 — 0이면 "승인할 근무 바꾸기" 줄이 없다).
모임장도 근무하면 myNext·myWorkDays·myWeekendDays가 붙는다. 신청을 닫은 뒤에는 마지막 계산이
state를 정한다 — 대안 다섯(FULL) 계산이 대기·실행 중이면 SOLVING("근무표를 만들고 있어요…", 다듬기 중·게시 뒤의 다시 짜기도 —
게시된 근무표면 today 등 게시된 칸은 그대로 싣는다; 빈 칸만 채우기·WHAT_IF는 카드를 바꾸지 않는다),
대안을 찾았으면 CHOOSING·candidateCount, 못 찾았으면 SOLVE_FAILED·outcome(SHORTAGE·PROVEN_IMPOSSIBLE·TIMED_OUT, 계산이
터졌으면 없음).
근무할 멤버(떠나지 않은): 줄이 있는 근무표만 — 직접 배정은 게시 전에 보이지 않는다. 신청 받기는 마감 전이면
state REQUESTING·deadline(requestDeadline과 같다)·mySubmittedAt(보냈을 때만), 마감 뒤 게시 전이면 id·title·state(PREPARING)만. 게시됨은 myNext(지금 근무 중이면
ongoing, positionName 포함)·today·myWorkDays·myWeekendDays. 근무하지 않는 멤버: 빈 목록.
기간이 끝난 게시된 근무표는 목록에 없고 pastCount로만 센다. "오늘"은 근무표 시간대의 날이다.
today의 사람 줄은 근무할 멤버가 볼 때 차단 관계인 사람이면 name·photoUrl이 비고 headcount는 그대로다 — 모임장에게는 늘 있다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "cards": [
    {
      "candidateCount": "...",
      "deadline": "...",
      "endDate": "...",
      "id": "...",
      "memberCount": "...",
      "myNext": "...",
      "mySubmittedAt": "...",
      "myWeekendDays": "...",
      "myWorkDays": "...",
      "openWarnings": "...",
      "outcome": "...",
      "pendingSwapApprovals": "...",
      "requestDeadline": "...",
      "startDate": "...",
      "state": "...",
      "submittedCount": "...",
      "swapsToAnswer": "...",
      "title": "...",
      "today": "..."
    }
  ],
  "pastCount": "integer(int32)"
}
```
응답 404 (모임이 보이지 않는다 (TEAM_NOT_FOUND)):
```json
{
  "cards": [
    {
      "candidateCount": "...",
      "deadline": "...",
      "endDate": "...",
      "id": "...",
      "memberCount": "...",
      "myNext": "...",
      "mySubmittedAt": "...",
      "myWeekendDays": "...",
      "myWorkDays": "...",
      "openWarnings": "...",
      "outcome": "...",
      "pendingSwapApprovals": "...",
      "requestDeadline": "...",
      "startDate": "...",
      "state": "...",
      "submittedCount": "...",
      "swapsToAnswer": "...",
      "title": "...",
      "today": "..."
    }
  ],
  "pastCount": "integer(int32)"
}
```

## GET /v1/teams/{teamId}/roster-people
근무표에 넣을 수 있는 사람(모임장만)
인증: 필요 (Bearer)

그 모임의 지금 멤버(모임장 포함), 모임장 먼저 그다음 이름 차례. 모임 멤버 목록과 달리 차단 관계인 사람의 이름·사진도 싣는다 — 모임장은 근무를 짜야 한다. blocked는 모임장이 차단한 사람이다(그래도 넣을 수 있다). 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "blocked": "boolean",
    "name": "string",
    "photoUrl": "string",
    "userId": "string(uuid)"
  }
]
```

## GET /v1/teams/{teamId}/roster-swaps/mine
나에게 온 근무 바꾸기
인증: 필요 (Bearer)

이 모임에서 내가 근무할 멤버인 게시된 근무표의 열린 요청 둘 — toAnswer(내가 답할 것: 수락을 기다리는 요청의 상대, 또는 아직 아무도 맡지 않은 대신할 사람 찾기에서 물은 사람인데 답하지 않았다. 요청한 사람과 차단 관계가 된 물은 사람은 빠진다)와 sent(내가 보낸 열린 요청). 둘 다 마감이 이른 것부터. 줄은 GET /v1/roster-swaps/{swapId}와 같은 본문이고 같은 보는 범위다 — 물은 사람에게는 자기 초대 한 줄과 자기가 맡는다고 센 check, 이름은 차단 관계면 빠진다(모임장은 늘 본다). 닫힌 요청은 싣지 않는다. 근무표 카드(GET /v1/teams/{teamId}/roster-cards)의 swapsToAnswer가 toAnswer의 근무표별 수다. Omni의 "나한테 온 거 있어?"도 같은 자료로 답한다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 ({toAnswer, sent}):
```json
{
  "sent": [
    {
      "acceptedAt": "...",
      "appliedRevision": "...",
      "cells": "...",
      "check": "...",
      "createdAt": "...",
      "deadline": "...",
      "decidedAt": "...",
      "draftKept": "...",
      "forced": "...",
      "id": "...",
      "invitees": "...",
      "kind": "...",
      "message": "...",
      "ownerAlertedAt": "...",
      "ownerApproval": "...",
      "requester": "...",
      "rosterId": "...",
      "rosterTitle": "...",
      "status": "...",
      "target": "...",
      "teamId": "..."
    }
  ],
  "toAnswer": [
    {
      "acceptedAt": "...",
      "appliedRevision": "...",
      "cells": "...",
      "check": "...",
      "createdAt": "...",
      "deadline": "...",
      "decidedAt": "...",
      "draftKept": "...",
      "forced": "...",
      "id": "...",
      "invitees": "...",
      "kind": "...",
      "message": "...",
      "ownerAlertedAt": "...",
      "ownerApproval": "...",
      "requester": "...",
      "rosterId": "...",
      "rosterTitle": "...",
      "status": "...",
      "target": "...",
      "teamId": "..."
    }
  ]
}
```
응답 404 (TEAM_NOT_FOUND):
```json
{
  "sent": [
    {
      "acceptedAt": "...",
      "appliedRevision": "...",
      "cells": "...",
      "check": "...",
      "createdAt": "...",
      "deadline": "...",
      "decidedAt": "...",
      "draftKept": "...",
      "forced": "...",
      "id": "...",
      "invitees": "...",
      "kind": "...",
      "message": "...",
      "ownerAlertedAt": "...",
      "ownerApproval": "...",
      "requester": "...",
      "rosterId": "...",
      "rosterTitle": "...",
      "status": "...",
      "target": "...",
      "teamId": "..."
    }
  ],
  "toAnswer": [
    {
      "acceptedAt": "...",
      "appliedRevision": "...",
      "cells": "...",
      "check": "...",
      "createdAt": "...",
      "deadline": "...",
      "decidedAt": "...",
      "draftKept": "...",
      "forced": "...",
      "id": "...",
      "invitees": "...",
      "kind": "...",
      "message": "...",
      "ownerAlertedAt": "...",
      "ownerApproval": "...",
      "requester": "...",
      "rosterId": "...",
      "rosterTitle": "...",
      "status": "...",
      "target": "...",
      "teamId": "..."
    }
  ]
}
```

## GET /v1/teams/{teamId}/roster-templates
근무 규칙 목록
인증: 필요 (Bearer)

만든 차례. 지운 것은 빠진다. 한 줄에 요약 숫자(포지션·근무 시간대·하루 평일·주말 인원·조건 수).

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "conditionCount": "integer(int32)",
    "id": "string(uuid)",
    "name": "string",
    "positionCount": "integer(int32)",
    "shiftCount": "integer(int32)",
    "updatedAt": "string(date-time)",
    "weekdayDailyTotal": "integer(int32)",
    "weekendDailyTotal": "integer(int32)"
  }
]
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
[
  {
    "conditionCount": "integer(int32)",
    "id": "string(uuid)",
    "name": "string",
    "positionCount": "integer(int32)",
    "shiftCount": "integer(int32)",
    "updatedAt": "string(date-time)",
    "weekdayDailyTotal": "integer(int32)",
    "weekendDailyTotal": "integer(int32)"
  }
]
```
응답 404 (멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
[
  {
    "conditionCount": "integer(int32)",
    "id": "string(uuid)",
    "name": "string",
    "positionCount": "integer(int32)",
    "shiftCount": "integer(int32)",
    "updatedAt": "string(date-time)",
    "weekdayDailyTotal": "integer(int32)",
    "weekendDailyTotal": "integer(int32)"
  }
]
```

## POST /v1/teams/{teamId}/roster-templates
근무 규칙 만들기
인증: 필요 (Bearer)

이름 1~30자. 규칙 덩어리(rules) — 포지션(id·name·shortName, 10개까지, 비우면 포지션 없이 근무만 나눈다), 근무 시간대(id·name·code·start·end·
breakMinutes·night·color, 1~6개. end가 start보다 이르면 다음 날 끝난다. night를 비우면 22~06시와 3시간 이상 겹칠 때 야간),
필요 인원(shiftId × positionId마다 weekday·weekend 0~9, 없는 칸은 0명), 공휴일 인원(holidayMode WEEKEND 기본·WEEKDAY·NONE),
근무 조건(conditions {type, value, hard}. 비우면(null) 기본 조건을 모두 켠 채 시작하고 빈 목록이면 모두 끈다. 종류:
WEEKLY_MAX_DAYS 5 · WEEKLY_MIN_DAYS 2 · MAX_CONSECUTIVE_DAYS 5 · MIN_REST_HOURS 11 · WEEKLY_MAX_HOURS 52 ·
MAX_CONSECUTIVE_NIGHTS 3 · REST_AFTER_NIGHTS 48 · MONTHLY_MAX_NIGHTS 14 · NO_NIGHT_OFF_DAY · ONE_SHIFT_PER_DAY(반드시만) ·
NO_CLOSE_THEN_OPEN(반드시만) · EVEN_WEEKENDS · EVEN_COUNTS · CARRY_OVER_COUNTS(셋은 되도록만) · MAX_OFF_WISHES 4 ·
MAX_UNAVAILABLE(비우면 기간의 절반, 둘은 반드시만). 모르는 종류는 400), 짝(pairs {kind TOGETHER|APART, first, second,
from, to, hard}, 20개까지, 두 사람은 모임 멤버. TOGETHER는 first가 근무하는 날 second도 같은 근무에).
포지션·근무 시간대의 id는 앱이 정하는 열쇠다(영문·숫자·-·_ 1~40자, 겹치지 않음). 필요 인원·근무할 멤버·배정이 이 id로 가리킨다.

파라미터:
- `teamId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  }
}
```

응답 201 (만들었다):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 400 (이름이 비었거나 김 (ROSTER_NAME_BLANK · ROSTER_NAME_TOO_LONG) · 규칙 덩어리가 틀림 (ROSTER_RULES_<까닭>, 예: ROSTER_RULES_UNKNOWN_CONDITION · ROSTER_RULES_NO_SHIFTS) · 짝에 모임 밖 사람 (ROSTER_NOT_TEAM_MEMBER)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 410 (끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```

## GET /v1/teams/{teamId}/roster-templates/{templateId}
근무 규칙 하나
인증: 필요 (Bearer)

파라미터:
- `teamId` (path, 필수): string(uuid)
- `templateId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 403 (모임장이 아님 (code TEAM_OWNER_ONLY)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 404 (없거나 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND) · 없는 모임 (TEAM_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```

## PUT /v1/teams/{teamId}/roster-templates/{templateId}
근무 규칙 고치기
인증: 필요 (Bearer)

이름과 규칙 덩어리를 통째로 바꾼다. 이미 만든 근무표는 그대로다(만들 때 복사해 들었다). 규칙 덩어리(rules) — 포지션(id·name·shortName, 10개까지, 비우면 포지션 없이 근무만 나눈다), 근무 시간대(id·name·code·start·end·
breakMinutes·night·color, 1~6개. end가 start보다 이르면 다음 날 끝난다. night를 비우면 22~06시와 3시간 이상 겹칠 때 야간),
필요 인원(shiftId × positionId마다 weekday·weekend 0~9, 없는 칸은 0명), 공휴일 인원(holidayMode WEEKEND 기본·WEEKDAY·NONE),
근무 조건(conditions {type, value, hard}. 비우면(null) 기본 조건을 모두 켠 채 시작하고 빈 목록이면 모두 끈다. 종류:
WEEKLY_MAX_DAYS 5 · WEEKLY_MIN_DAYS 2 · MAX_CONSECUTIVE_DAYS 5 · MIN_REST_HOURS 11 · WEEKLY_MAX_HOURS 52 ·
MAX_CONSECUTIVE_NIGHTS 3 · REST_AFTER_NIGHTS 48 · MONTHLY_MAX_NIGHTS 14 · NO_NIGHT_OFF_DAY · ONE_SHIFT_PER_DAY(반드시만) ·
NO_CLOSE_THEN_OPEN(반드시만) · EVEN_WEEKENDS · EVEN_COUNTS · CARRY_OVER_COUNTS(셋은 되도록만) · MAX_OFF_WISHES 4 ·
MAX_UNAVAILABLE(비우면 기간의 절반, 둘은 반드시만). 모르는 종류는 400), 짝(pairs {kind TOGETHER|APART, first, second,
from, to, hard}, 20개까지, 두 사람은 모임 멤버. TOGETHER는 first가 근무하는 날 second도 같은 근무에).
포지션·근무 시간대의 id는 앱이 정하는 열쇠다(영문·숫자·-·_ 1~40자, 겹치지 않음). 필요 인원·근무할 멤버·배정이 이 id로 가리킨다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `templateId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  }
}
```

응답 200 (고친 근무 규칙):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 400 (만들기와 같다):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```
응답 404 (없거나 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)):
```json
{
  "createdAt": "string(date-time)",
  "id": "string(uuid)",
  "name": "string",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "teamId": "string(uuid)",
  "updatedAt": "string(date-time)"
}
```

## DELETE /v1/teams/{teamId}/roster-templates/{templateId}
근무 규칙 지우기
인증: 필요 (Bearer)

지움 표시만 한다. 이 규칙으로 만든 근무표는 그대로다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `templateId` (path, 필수): string(uuid)

응답 204: 지웠다
응답 404: 없거나 이미 지운 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)

## GET /v1/teams/{teamId}/rosters
모임의 근무표 목록
인증: 필요 (Bearer)

기간이 늦은 것부터. 지운 것은 빠진다. 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
[
  {
    "endDate": "string(date)",
    "id": "string(uuid)",
    "memberCount": "integer(int32)",
    "mode": "DIRECT | REQUESTS",
    "startDate": "string(date)",
    "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
    "title": "string",
    "updatedAt": "string(date-time)"
  }
]
```

## POST /v1/teams/{teamId}/rosters
근무표 만들기
인증: 필요 (Bearer)

고른 근무 규칙(templateId)을 복사해 든다 — 틀을 고쳐도 이 근무표는 그대로다. 만드는 중(DRAFT)에서 시작한다.
직접 배정(DIRECT)은 POST /start로 다듬기(EDITING)에 들어가고, 신청 받기(REQUESTS)는 POST /open-requests로 신청을 연다.
title 1~50자, 기간 최대 62일(endDate 포함). requestDeadline은 신청 받기에서만, 반드시 — 지금보다 뒤, 첫날 0시(근무표
시간대)보다 앞(400 ROSTER_INVALID_DEADLINE). timezone(IANA)은 신청 받기에 반드시(400 ROSTER_TIMEZONE_REQUIRED)이고
근무표의 고정 시간대가 된다 — 게시도 이것을 쓴다(직접 배정도 보내면 그때 정한다).
근무할 멤버(members)는 모임 멤버만, 포지션은 규칙에 있는 것만, weeklyMaxDays 0~7. **근무표당 20명, 멤버 × 기간 일수
1,240까지**(설정값 — 앱은 GET /v1/me/plan의 limits.maxRosterMembers·maxRosterPeriodDays·maxRosterMemberDays로 읽는다). 특정 날 인원(dayDemands)은 기간 안, 0~99(0이면 그날 그 칸은 근무 없음).
location(100자)·notes(일정 메모 한도)·reminderMinutesBefore(일정 미리 알림 범위)는 게시하면 근무 일정에 실린다.
임시 멤버(guests — 이름 1~20자, 서로 겹치지 않음)는 상한에 함께 든다. 근무 규칙의 근무 짝은 둘 다 근무할 멤버인 것만 담기고,
guestPairs(임시 멤버가 든 짝 — 사람은 userId 또는 같은 요청의 guestName, 하나 이상이 임시 멤버)가 그 뒤에 붙는다(합쳐 20개).
 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.

파라미터:
- `teamId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "endDate": "string(date)",
  "guestPairs": [
    {
      "first": "...",
      "from": "...",
      "hard": "...",
      "kind": "...",
      "second": "...",
      "to": "..."
    }
  ],
  "guests": [
    {
      "name": "...",
      "positionIds": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "location": "string",
  "members": [
    {
      "positionIds": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "startDate": "string(date)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string"
}
```

응답 201 (만든 근무표 전체):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 400 (ROSTER_TITLE_BLANK · ROSTER_TITLE_TOO_LONG · ROSTER_PERIOD_ORDER · ROSTER_PERIOD_TOO_LONG · ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_DUPLICATE_MEMBER · ROSTER_INVALID_WEEKLY_MAX · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL · ROSTER_REQUEST_DEADLINE_NOT_ALLOWED · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION · ROSTER_LOCATION_TOO_LONG · ROSTER_NOTES_TOO_LONG · ROSTER_INVALID_REMINDER · ROSTER_INVALID_DEADLINE · ROSTER_TIMEZONE_REQUIRED · ROSTER_INVALID_TIMEZONE · ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG · ROSTER_DUPLICATE_GUEST_NAME · ROSTER_NOT_ROSTER_MEMBER(짝의 사람) · ROSTER_RULES_INVALID_PAIR · ROSTER_RULES_TOO_MANY_PAIRS):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```
응답 404 (그 모임에 없는 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)):
```json
{
  "assignments": [
    {
      "date": "...",
      "forced": "...",
      "guest": "...",
      "memberId": "...",
      "origin": "...",
      "positionId": "...",
      "shiftId": "...",
      "userId": "...",
      "waived": "..."
    }
  ],
  "createdAt": "string(date-time)",
  "dayDemands": [
    {
      "count": "...",
      "date": "...",
      "positionId": "...",
      "shiftId": "..."
    }
  ],
  "draftRevision": "integer(int32)",
  "endDate": "string(date)",
  "id": "string(uuid)",
  "location": "string",
  "members": [
    {
      "blocked": "...",
      "guest": "...",
      "joined": "...",
      "left": "...",
      "memberId": "...",
      "name": "...",
      "photoUrl": "...",
      "positionIds": "...",
      "removed": "...",
      "userId": "...",
      "weeklyMaxDays": "..."
    }
  ],
  "mode": "DIRECT | REQUESTS",
  "notes": "string",
  "publishedRevision": "integer(int32)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "requestDeadline": "string(date-time)",
  "rules": {
    "conditions": [
      "..."
    ],
    "demand": [
      "..."
    ],
    "holidayMode": "WEEKEND | WEEKDAY | NONE",
    "pairs": [
      "..."
    ],
    "positions": [
      "..."
    ],
    "shifts": [
      "..."
    ],
    "swap": "...",
    "version": "integer(int32)"
  },
  "startDate": "string(date)",
  "status": "DRAFT | REQUESTING | CHOOSING | EDITING | PUBLISHED",
  "teamId": "string(uuid)",
  "templateId": "string(uuid)",
  "timezone": "string",
  "title": "string",
  "updatedAt": "string(date-time)"
}
```

## GET /v1/teams/{teamId}/schedules
모임 일정 목록
인증: 필요 (Bearer)

모임 화면 일정 칸. 내가 볼 수 있는 것만(myPlace가 정하는 자리), 줄마다 myPlace·participantCount(만든 사람 포함)·(일정 주인에게) pendingApplicationCount. scope=UPCOMING(기본, 시작 이른 차례)·PAST(시작 늦은 차례). 반복 계열은 반복 끝으로 판정한다. cursor는 앞 페이지의 nextCursor, limit 1~50(기본 20). 끝난 모임도 볼 수 있다. 내가 답하는 줄(myPlace INVITED·DECLINED·CAN_APPLY, 다시 묻기를 기다리는 PARTICIPANT)에는 conflicts{count, first{title,startAt,endAt,allDay}}(겹치는 내 일정, POST /v1/me/schedule-conflicts와 같은 규칙 — 다시 묻기는 바뀐 지금 시간, 회차 하나면 그 회차)가 실리고 다른 줄은 null이다. count 0은 확인했고 없다는 뜻이다. dismissed는 내가 관심 없음으로 둔 줄이면 참이다(myPlace는 그대로 CAN_APPLY) — 앱이 "참여할 수 있는 일정"과 "관심 없는 일정"을 가른다. participantPreview는 함께하는 사람 앞의 3명까지(일정 주인이 먼저, 그다음 들어온 차례) {userId, name, photoUrl} — 전체 수는 participantCount다. 페이지의 dismissedCount는 내가 관심 없음으로 둔 예정 일정(아직 끝나지 않았고 myPlace CAN_APPLY인 것) 수로, 페이지·scope와 상관없이 같다 — 지난 일정은 세지 않는다.

파라미터:
- `teamId` (path, 필수): string(uuid)
- `scope` (query, 선택): UPCOMING | PAST
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200 (조회 성공):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryType": "...",
      "conflicts": "...",
      "creatorBlocked": "...",
      "creatorId": "...",
      "creatorName": "...",
      "dismissed": "...",
      "endAt": "...",
      "handedOver": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "myPlace": "...",
      "participantCount": "...",
      "participantPreview": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "startAt": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "dismissedCount": "integer(int32)",
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 400 (limit·cursor가 틀림):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryType": "...",
      "conflicts": "...",
      "creatorBlocked": "...",
      "creatorId": "...",
      "creatorName": "...",
      "dismissed": "...",
      "endAt": "...",
      "handedOver": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "myPlace": "...",
      "participantCount": "...",
      "participantPreview": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "startAt": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "dismissedCount": "integer(int32)",
  "hasNext": "boolean",
  "nextCursor": "string"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "content": [
    {
      "allDay": "...",
      "anniversarySinceYear": "...",
      "categoryType": "...",
      "conflicts": "...",
      "creatorBlocked": "...",
      "creatorId": "...",
      "creatorName": "...",
      "dismissed": "...",
      "endAt": "...",
      "handedOver": "...",
      "id": "...",
      "location": "...",
      "lunar": "...",
      "milestoneDays": "...",
      "myPlace": "...",
      "participantCount": "...",
      "participantPreview": "...",
      "participantsCanEdit": "...",
      "pendingApplicationCount": "...",
      "reconfirm": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "recurrenceWeekdays": "...",
      "startAt": "...",
      "timezone": "...",
      "title": "..."
    }
  ],
  "dismissedCount": "integer(int32)",
  "hasNext": "boolean",
  "nextCursor": "string"
}
```

## POST /v1/teams/{teamId}/schedules
모임 일정 만들기
인증: 필요 (Bearer)

멤버만. 일정 칸은 POST /v1/schedules와 같고(종류·색·외부 캘린더 짝 없음 — 색은 모임 색) categoryType(성격)이 필수다. audience=ALL(기본)이면 지금 멤버 중 나를 뺀 모두에게 참여 요청을 남기고 신청은 늘 받는다. SELECTED면 targetUserIds에게만 남기고 applyOpen(기본 true)대로 신청을 받는다. ANNIVERSARY(기념일)는 요청·신청 없이 지금 멤버 모두를 참여자로 넣고, 뒤에 들어오는 멤버도 들어올 때 넣는다. ITINERARY는 하루 종일·반복 없음으로 접고, courseStops(POST /v1/schedules와 같은 모양·규칙)를 실으면 일정과 한 트랜잭션으로 코스를 저장한다. 모임이 끝나는 때보다 뒤에 시작하면 409. participantsCanEdit(참여자도 수정할 수 있어요)은 비우면 false다 — 만든 사람만 내용을 고치고 참여자는 완료·하위 작업 체크와 자기 알림만 한다(role CHECKER). lunar(음력 날)는 POST /v1/schedules와 같은 모양·규칙이다. 만든 일정의 모임 칸 한 줄을 돌려준다.

파라미터:
- `teamId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "ALL | SELECTED",
  "categoryType": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY",
  "courseStops": [
    {
      "day": "...",
      "location": "...",
      "memo": "...",
      "time": "...",
      "title": "..."
    }
  ],
  "description": "string",
  "endAt": "string(date-time)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "participantsCanEdit": "boolean",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "targetUserIds": [
    "string(uuid)"
  ],
  "timezone": "string",
  "title": "string"
}
```

응답 201 (만들었다):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 400 (칸이 틀림 · 성격 없음 (code TEAM_SCHEDULE_CATEGORY_TYPE_REQUIRED) · 고른 멤버 없음 (TEAM_SCHEDULE_TARGETS_EMPTY) · 멤버이 아닌 사람 (TEAM_SCHEDULE_TARGET_NOT_MEMBER) · 나 자신 (TEAM_SCHEDULE_TARGET_IS_CREATOR) · 음력 (LUNAR_CALENDAR_UNSUPPORTED · LUNAR_OUT_OF_RANGE · LUNAR_DATE_MISMATCH)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 402 (메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 404 (멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 409 (모임이 끝나는 때 뒤에 시작 (code TEAM_SCHEDULE_AFTER_END, details[{teamEndsAt}])):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 410 (끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```
응답 422 (여정이 아닌 성격에 코스를 실음 (code NOT_ITINERARY) · 코스가 기간 밖 (COURSE_STOP_OUT_OF_RANGE) · 코스가 너무 많음 (TOO_MANY_COURSE_STOPS) — 일정도 만들지 않는다):
```json
{
  "allDay": "boolean",
  "anniversarySinceYear": "integer(int32)",
  "categoryType": "string",
  "conflicts": {
    "count": "integer(int32)",
    "first": "..."
  },
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dismissed": "boolean",
  "endAt": "string(date-time)",
  "handedOver": "boolean",
  "id": "string(uuid)",
  "location": "string",
  "lunar": {
    "calendar": "string",
    "day": "integer(int32)",
    "leap": "boolean",
    "month": "integer(int32)"
  },
  "milestoneDays": [
    "integer(int32)"
  ],
  "myPlace": "string",
  "participantCount": "integer(int32)",
  "participantPreview": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "participantsCanEdit": "boolean",
  "pendingApplicationCount": "integer(int32)",
  "reconfirm": {
    "occurrenceDates": [
      "..."
    ],
    "series": "boolean"
  },
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "recurrenceWeekdays": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

## GET /v1/teams/{teamId}/time-polls
모임의 시간 투표 목록
인증: 필요 (Bearer)

모임 화면 "시간 모으는 중" 칸. 이 모임에서 내가 물어본 사람인 투표 중 모으는 중(OPEN)·마감(CLOSED)인 것과, 그만두었거나(CANCELED) 닫힌(EXPIRED) 지 하루가 안 된 것. 다시 물어 닫힌 조율(closeReason REPLACED)은 누구에게도 내지 않는다(상세는 열린다). 그리고 내가 물어본 사람이 아니어도 참여를 신청할 수 있는 투표(audience SELECTED·applyOpen·OPEN) — 그 줄은 myAnswer가 null이고 canApply가 true다(POST apply로 들어온다). 마감이 이른 차례. 줄마다 myAnswer(PENDING·AVAILABLE·NONE, 물어본 사람이 아니면 null)·canApply·answeredCount/memberCount(만든 사람 포함)·deadlineAt. 끝난 모임도 볼 수 있다.

파라미터:
- `teamId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "items": [
    {
      "answeredCount": "...",
      "canApply": "...",
      "categoryType": "...",
      "closeReason": "...",
      "creatorBlocked": "...",
      "creatorId": "...",
      "creatorName": "...",
      "dateMode": "...",
      "deadlineAt": "...",
      "durationDays": "...",
      "durationMinutes": "...",
      "firstDay": "...",
      "id": "...",
      "lastDay": "...",
      "memberCount": "...",
      "myAnswer": "...",
      "status": "...",
      "timezone": "...",
      "title": "...",
      "unit": "...",
      "windowEnd": "...",
      "windowStart": "..."
    }
  ]
}
```
응답 404 (멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "items": [
    {
      "answeredCount": "...",
      "canApply": "...",
      "categoryType": "...",
      "closeReason": "...",
      "creatorBlocked": "...",
      "creatorId": "...",
      "creatorName": "...",
      "dateMode": "...",
      "deadlineAt": "...",
      "durationDays": "...",
      "durationMinutes": "...",
      "firstDay": "...",
      "id": "...",
      "lastDay": "...",
      "memberCount": "...",
      "myAnswer": "...",
      "status": "...",
      "timezone": "...",
      "title": "...",
      "unit": "...",
      "windowEnd": "...",
      "windowStart": "..."
    }
  ]
}
```

## POST /v1/teams/{teamId}/time-polls
시간 투표 만들기
인증: 필요 (Bearer)

멤버만, 진행 중인 모임만. 모으는 동안에는 일정을 만들지 않는다(캘린더·겹침·목록 어디에도 없다). categoryType은 PLAIN·ITINERARY만. unit=TIME(가능한 시간 windowStart~windowEnd 안의 30분 칸, durationMinutes는 30분 단위·가능한 시간 이하, windowEnd "00:00"은 자정) · DAY(하루 칸, durationDays 1~28, 후보 안에 그만큼 이어진 날). dateMode=DATES(dates 1~28일) · RANGE(rangeStart~rangeEnd 28일 이하). 날짜는 투표 timezone의 오늘이거나 뒤다. deadlineAt을 비우면 첫 날짜 전날 오후 9시(투표 시간대)이고, 지금보다 뒤·첫 후보 시작(TIME은 첫날의 windowStart, DAY는 첫날 0시)보다 앞이어야 한다. audience=ALL(기본)이면 지금 멤버 모두, SELECTED면 targetUserIds와 나에게 묻는다. myAnswer(내 답, PUT answer와 같은 모양)는 필수다. 물어본 사람이 나뿐이면 만들자마자 마감(status CLOSED, closeReason ALL_ANSWERED)이다. 나를 뺀 물어본 사람에게 "민지 님이 ‘회식’의 되는 시간을 물어요" 알림이 간다. 만든 투표의 상세를 돌려준다. 다른 날짜로 다시 물을 때는 replacesPollId에 옛 조율 id를 싣는다 — 같은 모임·내가 만든·모으는 중(OPEN)이거나 마감(CLOSED)한 것이어야 하고, 새 조율을 만드는 같은 트랜잭션에서 알림 없이 닫힌다(status CANCELED, closeReason REPLACED). 닫힌 옛 조율에는 확정 요청·닫힘 정기 알림이 가지 않는다. 새 조율이 실패하면 옛 조율도 그대로다.

파라미터:
- `teamId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "applyOpen": "boolean",
  "audience": "ALL | SELECTED",
  "categoryType": "PLAIN | TODO | CHALLENGE | ANNIVERSARY | ITINERARY",
  "dateMode": "DATES | RANGE",
  "dates": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "location": "string",
  "myAnswer": {
    "days": [
      "..."
    ],
    "none": "boolean",
    "slotStarts": [
      "..."
    ]
  },
  "notes": "string",
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "replacesPollId": "string(uuid)",
  "targetUserIds": [
    "string(uuid)"
  ],
  "timezone": "string",
  "title": "string",
  "unit": "TIME | DAY",
  "windowEnd": "string",
  "windowStart": "string"
}
```

응답 201 (만들었다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 400 (칸이 틀림 · 성격이 일정·여정이 아님 (code TIME_POLL_CATEGORY) · 28일 넘음 (TIME_POLL_RANGE_TOO_LONG) · 날짜가 없거나 지났거나 거꾸로 (TIME_POLL_DATES_INVALID) · 가능한 시간·소요가 틀림 (TIME_POLL_INVALID_WINDOW) · 마감이 틀림 (TIME_POLL_DEADLINE_INVALID) · 내 답 없음 (TIME_POLL_CREATOR_ANSWER_REQUIRED) · 내 답이 칸도 없음도 아님 (TIME_POLL_ANSWER_INVALID) · 후보 밖 칸 (TIME_POLL_CELL_OUTSIDE) · 고른 멤버 없음·멤버 아님·나 자신 (TEAM_SCHEDULE_TARGETS_EMPTY · TEAM_SCHEDULE_TARGET_NOT_MEMBER · TEAM_SCHEDULE_TARGET_IS_CREATOR) · 시간대 이름이 틀림):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 402 (메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (후보 날짜가 모임이 끝나는 때를 넘음 (code TEAM_SCHEDULE_AFTER_END, details[{teamEndsAt}]) · replacesPollId가 없거나 다른 모임·남의 것이거나 이미 확정·취소·닫힘 (TIME_POLL_REPLACE_INVALID)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 410 (끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## GET /v1/themes
컬러 테마 목록
인증: 불필요 (공개)

앱의 기본 테마를 뺀 테마들을 보여 줄 순서대로 돌려준다. 글자 대비 기준을 넘지 못한 테마는 빠진다. 색은 모두 #RRGGBB. formatVersion이 앱이 아는 것보다 높으면 앱은 이 목록을 쓰지 않는다.

파라미터:
- `If-None-Match` (header, 선택): string

응답 200 (목록. ETag 헤더에 version이 실린다):
```json
{
  "formatVersion": "integer(int32)",
  "themes": [
    {
      "brightness": "...",
      "colors": "...",
      "id": "...",
      "name": "...",
      "tier": "..."
    }
  ],
  "version": "string"
}
```
응답 304 (If-None-Match의 version과 같아 바뀐 것이 없음):
```json
{
  "formatVersion": "integer(int32)",
  "themes": [
    {
      "brightness": "...",
      "colors": "...",
      "id": "...",
      "name": "...",
      "tier": "..."
    }
  ],
  "version": "string"
}
```

## GET /v1/time-polls/{pollId}
시간 투표 상세
인증: 필요 (Bearer)

물어본 사람만. 설정(days는 후보 날짜 전부), 내 답(myAnswer·mySlotStarts·myDays), 고른 수, myBusy(후보 기간 안 내 일정 구간 — 회차마다 한 줄과 그 이름 title, 할 일·취소 제외, 겹침과 같은 규칙. 하루 종일은 그날 0시~다음 날 0시). 만든 사람에게만 pending(아직 안 고른 사람)과 cellCounts(칸별 가능한 사람, 1명 이상인 칸만)·remindedAt·remindableAt(다시 알릴 수 있게 되는 때, 지금 되면 null)·targets(만들 때 고른 멤버 — 다시 묻기 폼을 채운다. audience ALL이면 빈 목록, 참여 신청한 사람과 지금 모임에 없는 사람은 빠진다)이 있고 다른 사람에게는 null이다. 마감한(CLOSED) 투표의 만든 사람에게는 recommendations(추천 시간 많아야 3개: 걸리는 시간 내내 가능한 사람이 많은 차례, 같으면 이른 시작. 가능한 사람이 없는 묶음은 빠진다. 줄마다 TIME은 startAt·endAt, DAY는 firstDay·lastDay, availableCount·available·partial(일부만 가능한 사람). 마감 뒤 안 고른 사람은 안 됨으로 센다)가 있다. 정했으면 scheduleId·decidedAt. 시각은 투표 시간대의 오프셋으로 낸다.

파라미터:
- `pollId` (path, 필수): string(uuid)

응답 200 (조회 성공):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## PATCH /v1/time-polls/{pollId}
마감 시각 바꾸기
인증: 필요 (Bearer)

만든 사람만, 모으는 중(OPEN)일 때만. deadlineAt은 지금보다 뒤, 첫 후보 시작보다 앞이어야 한다. 날짜·시간은 바꾸지 않는다(바꾸려면 취소하고 새로 묻는다). 알림은 없다. 바꾼 뒤의 상세를 돌려준다.

파라미터:
- `pollId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "deadlineAt": "string(date-time)"
}
```

응답 200 (바꿨다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 400 (마감이 틀림 (code TIME_POLL_DEADLINE_INVALID)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 403 (만든 사람이 아님 (code TIME_POLL_NOT_OWNER)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (모으는 중이 아님 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## DELETE /v1/time-polls/{pollId}
일정 조율 취소
인증: 필요 (Bearer)

만든 사람만, 모으는 중(OPEN)·마감(CLOSED)일 때만. status CANCELED가 되고 기록은 남는다 — 모임 목록에 하루 동안 보인다. 만든 사람을 뺀 물어본 사람에게 "민지 님이 ‘회식’ 일정 조율을 취소했어요." 알림이 간다.

파라미터:
- `pollId` (path, 필수): string(uuid)

응답 204: 취소했다
응답 403: 만든 사람이 아님 (code TIME_POLL_NOT_OWNER)
응답 404: 없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)
응답 409: 이미 취소했거나 닫힘 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)

## PUT /v1/time-polls/{pollId}/answer
되는 시간 고르기
인증: 필요 (Bearer)

물어본 사람만, 모으는 중일 때만. 답을 통째로 갈아 끼운다: TIME 투표는 slotStarts(30분 칸 시작 시각), DAY 투표는 days(날), 또는 none: true(되는 때가 없어요). 마감 전까지 몇 번이고 고칠 수 있다. 이 답으로 모두 골랐으면 그 자리에서 마감한다(status CLOSED, closeReason ALL_ANSWERED). 답한 뒤의 상세를 돌려준다.

파라미터:
- `pollId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "days": [
    "string(date)"
  ],
  "none": "boolean",
  "slotStarts": [
    "string(date-time)"
  ]
}
```

응답 200 (저장했다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 400 (칸도 none도 아니거나 둘 다 (code TIME_POLL_ANSWER_INVALID) · 후보 밖 칸 (TIME_POLL_CELL_OUTSIDE)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (모으는 중이 아님 (code TIME_POLL_CLOSED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## POST /v1/time-polls/{pollId}/apply
참여 신청
인증: 필요 (Bearer)

모임 멤버만. 고른 멤버(audience SELECTED)에게 묻고 신청을 받는(applyOpen) 모으는 중(OPEN) 투표에 승인 없이 바로 물어본 사람으로 들어간다(아직 고르지 않음). 목록 줄의 canApply가 true인 투표다. 이미 물어본 사람이면 아무것도 바꾸지 않고 상세를 그대로 돌려준다. 알림은 없다. 들어간 뒤의 상세를 돌려준다 — 이어서 PUT answer로 고른다.

파라미터:
- `pollId` (path, 필수): string(uuid)

응답 200 (들어갔다(이미 물어본 사람이었어도 200)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 그 모임 멤버가 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (모으는 중이 아님 (code TIME_POLL_CLOSED) · 멤버 모두에게 묻거나 신청을 받지 않는 투표 (TIME_POLL_APPLY_NOT_ALLOWED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## POST /v1/time-polls/{pollId}/close
지금 마감하기
인증: 필요 (Bearer)

만든 사람만, 모으는 중(OPEN)일 때만. status CLOSED, closeReason EARLY가 된다. 아직 고르지 않은 사람은 불참으로 세고 그 사람들에게 "‘회식’ 응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요." 알림이 간다. 마감한 뒤의 상세(추천 포함)를 돌려준다.

파라미터:
- `pollId` (path, 필수): string(uuid)

응답 200 (마감했다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 403 (만든 사람이 아님 (code TIME_POLL_NOT_OWNER)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (모으는 중이 아님 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## POST /v1/time-polls/{pollId}/decide
정하기
인증: 필요 (Bearer)

만든 사람만, 마감한(CLOSED) 투표만. TIME 투표는 startAt(30분 칸 시작, 그 날 가능한 시간 안에 소요 시간이 들어가야 한다), DAY 투표는 startDay(후보 안에서 소요 일수만큼 이어진 날의 첫날) 하나만 보낸다 — 추천 밖도 된다. 모임 일정을 만든다: 이름·장소·메모(description)·미리 알림·성격·누구에게·신청 받기는 투표에서 옮기고, TIME은 startAt부터 소요 시간만큼, DAY는 첫날부터 소요 일수만큼 하루 종일이다(투표 시간대). 그 묶음의 칸을 전부 칠한 사람은 바로 참여(myPlace PARTICIPANT), 나머지 물어본 사람은 불참(myPlace DECLINED — "참여로 바꾸기"가 열려 있다)이다. 참여 요청 알림은 없고, 만든 사람을 뺀 물어본 사람 모두(불참 포함)에게 "‘회식’이 10월 15일 오후 7시~9시로 확정됐어요." 알림이 간다(data.type team_schedule_changed, scheduleId). participantsCanEdit(참여자도 수정할 수 있어요)는 만들 일정의 설정이고 비우면 false다(모임 일정 만들기와 같다). 정한 뒤의 상세(status DECIDED, scheduleId)를 돌려준다.

파라미터:
- `pollId` (path, 필수): string(uuid)

요청 본문:
```json
{
  "participantsCanEdit": "boolean",
  "startAt": "string(date-time)",
  "startDay": "string(date)"
}
```

응답 200 (정했다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 400 (후보 밖이거나 startAt·startDay가 투표 단위와 맞지 않음 (code TIME_POLL_DECISION_OUTSIDE)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 403 (만든 사람이 아님 (code TIME_POLL_NOT_OWNER)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND) · 모임을 나감 (TEAM_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (아직 모으는 중 (code TIME_POLL_NOT_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED) · 취소했거나 닫힘 (TIME_POLL_CLOSED) · 모임이 끝나는 때보다 뒤 (TEAM_SCHEDULE_AFTER_END)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 410 (끝났거나 삭제 대기인 모임 (code TEAM_ENDED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

## POST /v1/time-polls/{pollId}/remind
다시 알리기
인증: 필요 (Bearer)

만든 사람만, 모으는 중(OPEN)일 때만, 하루(24시간)에 한 번. 아직 고르지 않은 사람(상세의 pending)에게 "‘회식’에 가능한 시간을 골라 주세요. 10월 14일 오후 9시에 마감해요." 알림이 간다(시각은 받는 사람 시간대). 알린 뒤의 상세(remindedAt·remindableAt)를 돌려준다.

파라미터:
- `pollId` (path, 필수): string(uuid)

응답 200 (알렸다):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 403 (만든 사람이 아님 (code TIME_POLL_NOT_OWNER)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 404 (없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```
응답 409 (하루가 안 지남 (code TIME_POLL_REMIND_TOO_SOON, details[{nextRemindAt}]) · 모으는 중이 아님 (TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)):
```json
{
  "answeredCount": "integer(int32)",
  "applyOpen": "boolean",
  "audience": "string",
  "categoryType": "string",
  "cellCounts": [
    {
      "count": "...",
      "day": "...",
      "people": "...",
      "slotStart": "..."
    }
  ],
  "closeReason": "string",
  "closedAt": "string(date-time)",
  "createdAt": "string(date-time)",
  "creatorBlocked": "boolean",
  "creatorId": "string(uuid)",
  "creatorName": "string",
  "dateMode": "string",
  "dates": [
    "string(date)"
  ],
  "days": [
    "string(date)"
  ],
  "deadlineAt": "string(date-time)",
  "decidedAt": "string(date-time)",
  "durationDays": "integer(int32)",
  "durationMinutes": "integer(int32)",
  "id": "string(uuid)",
  "location": "string",
  "memberCount": "integer(int32)",
  "myAnswer": "string",
  "myAnsweredAt": "string(date-time)",
  "myBusy": [
    {
      "allDay": "...",
      "endAt": "...",
      "startAt": "...",
      "title": "..."
    }
  ],
  "myDays": [
    "string(date)"
  ],
  "mySlotStarts": [
    "string(date-time)"
  ],
  "notes": "string",
  "pending": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "rangeEnd": "string(date)",
  "rangeStart": "string(date)",
  "recommendations": [
    {
      "available": "...",
      "availableCount": "...",
      "endAt": "...",
      "firstDay": "...",
      "lastDay": "...",
      "partial": "...",
      "startAt": "..."
    }
  ],
  "remindableAt": "string(date-time)",
  "remindedAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "scheduleId": "string(uuid)",
  "status": "string",
  "targets": [
    {
      "blocked": "...",
      "name": "...",
      "photoUrl": "...",
      "userId": "..."
    }
  ],
  "team": {
    "color": "string",
    "id": "string(uuid)",
    "name": "string"
  },
  "timezone": "string",
  "title": "string",
  "unit": "string",
  "windowEnd": "string",
  "windowStart": "string"
}
```

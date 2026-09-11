# Omnime API — 엔드포인트 요약

OpenAPI 3.1.0 · 버전 v1

**이 파일은 `scripts/export-openapi.sh`가 생성한다. 직접 고치지 말 것.**
전체 스펙은 `api/openapi.json`에 있다. 여기서 엔드포인트를 찾고, 세부는 그쪽에서 본다.

인증이 필요한 엔드포인트는 `Authorization: Bearer <accessToken>` 를 요구한다.

## GET /admin/v1/auth/session
현재 세션
인증: 불필요 (공개)

응답 200:
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 401:
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 403:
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

요청 본문:
```json
{
  "email": "string(email)",
  "password": "string"
}
```

응답 200:
```json
{
  "email": "string",
  "expiresAt": "string(date-time)",
  "role": "VIEWER | OPERATOR | OWNER"
}
```
응답 401:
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

응답 204: (본문 없음)

## GET /admin/v1/events/funnel
입력 퍼널
인증: 필요 (Bearer)

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200:
```json
{
  "breakdowns": [
    {
      "key": "...",
      "name": "...",
      "values": "..."
    }
  ],
  "steps": [
    {
      "events": "...",
      "name": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400:
```json
{
  "breakdowns": [
    {
      "key": "...",
      "name": "...",
      "values": "..."
    }
  ],
  "steps": [
    {
      "events": "...",
      "name": "...",
      "users": "..."
    }
  ],
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/inquiries
문의 목록
인증: 필요 (Bearer)

파라미터:
- `status` (query, 선택): RECEIVED | ANSWERED
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200:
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
응답 403:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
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
응답 403:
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
응답 404:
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

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "answer": "string"
}
```

응답 200:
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
응답 403:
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
응답 404:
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
응답 409:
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

## GET /admin/v1/interpretation/quality
해석 품질
인증: 필요 (Bearer)

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200:
```json
{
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
      "count": "...",
      "lowerBound": "..."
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
응답 400:
```json
{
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
      "count": "...",
      "lowerBound": "..."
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

## GET /admin/v1/notices
공지 목록
인증: 필요 (Bearer)

파라미터:
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200:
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
응답 400:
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
응답 403:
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

요청 본문:
```json
{
  "content": "string",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

응답 201:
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
응답 400:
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
응답 403:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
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
응답 403:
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
응답 404:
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

응답 200:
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
응답 400:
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
응답 403:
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
응답 404:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)
응답 403: (본문 없음)
응답 404: (본문 없음)

## GET /admin/v1/overview
운영 요약
인증: 필요 (Bearer)

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200:
```json
{
  "generatedAt": "string(date-time)",
  "jobsByHour": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "jobsByStatus": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "openInquiries": "integer(int64)",
  "schedulesCreated": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "signups": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "stuckPending": "integer(int64)",
  "stuckRunning": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```
응답 400:
```json
{
  "generatedAt": "string(date-time)",
  "jobsByHour": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "jobsByStatus": [
    {
      "count": "...",
      "label": "..."
    }
  ],
  "openInquiries": "integer(int64)",
  "schedulesCreated": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "signups": {
    "current": "integer(int64)",
    "previous": "integer(int64)"
  },
  "stuckPending": "integer(int64)",
  "stuckRunning": "integer(int64)",
  "window": {
    "from": "string(date-time)",
    "to": "string(date-time)"
  }
}
```

## GET /admin/v1/screening
메시지 선별
인증: 필요 (Bearer)

파라미터:
- `from` (query, 선택): string(date-time)
- `to` (query, 선택): string(date-time)

응답 200:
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
응답 400:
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

## GET /admin/v1/users
회원 목록
인증: 필요 (Bearer)

파라미터:
- `q` (query, 선택): string
- `cursor` (query, 선택): string
- `size` (query, 선택): integer(int32)

응답 200:
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "integrationCount": "...",
      "lastActiveAt": "...",
      "maskedEmail": "...",
      "nickname": "...",
      "providers": "...",
      "scheduleCount": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 403:
```json
{
  "content": [
    {
      "createdAt": "...",
      "id": "...",
      "integrationCount": "...",
      "lastActiveAt": "...",
      "maskedEmail": "...",
      "nickname": "...",
      "providers": "...",
      "scheduleCount": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```

## GET /admin/v1/users/{id}
회원 상세
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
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
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "timezone": "string",
  "usage": {
    "lastResetAt": "string(date-time)",
    "limit": "integer(int32)",
    "periodStartsAt": "string(date-time)",
    "resetsAt": "string(date-time)",
    "used": "integer(int64)"
  }
}
```
`usage`는 이번 달 AI 일정 변환 사용량이다. 탈퇴 유예 중인 회원이면 비어 있다(`null`).

응답 403:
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
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "timezone": "string"
}
```
응답 404:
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
  "nickname": "string",
  "providers": [
    "string"
  ],
  "pushEnabled": "boolean",
  "timezone": "string"
}
```

## POST /admin/v1/users/{id}/usage/reset
회원 이번 달 사용량 초기화
인증: 필요 (Bearer, OPERATOR 이상)

이번 달 AI 일정 변환 사용량을 0으로 되돌린다. 해석 잡 기록은 지우지 않고 한도를 세는 구간의 시작만 지금으로
당기므로, 상한 판정과 앱의 사용량 화면(`GET /v1/me/usage`)이 함께 바뀐다. 다음 자동 초기화 시각(`resetsAt`)은
그대로다. 감사 로그 `RESET_USER_USAGE`를 남긴다.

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
응답 403: 정지된 계정이거나 등급이 모자람(VIEWER)
응답 404: 그런 회원이 없거나 탈퇴한 회원

## POST /v1/assets/upload-url
업로드용 presigned URL 발급
인증: 필요 (Bearer)

요청 본문:
```json
{
  "mimeType": "string",
  "sizeBytes": "integer(int64)",
  "type": "IMAGE | DOCUMENT"
}
```

응답 201:
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "objectKey": "string",
  "uploadUrl": "string(uri)"
}
```
응답 400:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "assetId": "string(uuid)",
  "status": "PENDING | UPLOADED",
  "url": "string(uri)"
}
```
응답 404:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "assetId": "string(uuid)",
  "expiresAt": "string(date-time)",
  "url": "string(uri)"
}
```
응답 404:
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

요청 본문:
```json
{
  "refreshToken": "string"
}
```

응답 200:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```

## POST /v1/auth/restore
탈퇴 계정 복구 — 로그인이 돌려준 복구 토큰으로 탈퇴 후 30일 유예 중인 계정을 되살리고 토큰 쌍을 발급한다. 연동은 탈퇴 때 끊겼으므로 다시 연결해야 한다.
인증: 불필요 (공개)

요청 본문:
```json
{
  "restoreToken": "string"
}
```

응답 200:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401: 복구 토큰이 유효하지 않거나 유예 기간이 끝남

## POST /v1/auth/sign-in
소셜 로그인 — 기존 회원이면 토큰(SIGNED_IN)을, 계정이 없으면 가입 토큰(SIGNUP_REQUIRED)을, 탈퇴 후 30일 유예 중인 계정이면 복구 토큰과 복구 기한(RESTORE_AVAILABLE)을 돌려준다. 유예 중인 소셜 계정으로는 새로 가입할 수 없다.
인증: 불필요 (공개)

요청 본문:
```json
{
  "idToken": "string",
  "provider": "GOOGLE | APPLE | KAKAO"
}
```

응답 200:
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
응답 401:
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

요청 본문:
```json
{
  "refreshToken": "string"
}
```

응답 204: (본문 없음)

## POST /v1/auth/sign-up
회원가입
인증: 불필요 (공개)

요청 본문:
```json
{
  "signupToken": "string",
  "timezone": "string"
}
```

응답 201:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 401:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```
응답 409:
```json
{
  "accessToken": "string",
  "expiresIn": "integer(int64)",
  "refreshToken": "string",
  "tokenType": "string"
}
```

## GET /v1/calendar-sync/identity
캘린더 동기화 식별자
인증: 필요 (Bearer)

응답 200:
```json
{
  "secret": "string"
}
```

## GET /v1/calendar-sync/links
캘린더 동기화 링크 목록
인증: 필요 (Bearer)

파라미터:
- `providerKey` (query, 필수): string

응답 200:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```
응답 400:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```
응답 404:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```

## PUT /v1/calendar-sync/links
캘린더 동기화 링크 묶음 저장
인증: 필요 (Bearer)

요청 본문:
```json
{
  "links": [
    {
      "connectionId": "...",
      "externalCalendarId": "...",
      "externalEventId": "...",
      "remoteUpdatedAt": "...",
      "remoteVersion": "...",
      "scheduleId": "..."
    }
  ],
  "providerKey": "string"
}
```

응답 200:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```
응답 400:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```
응답 404:
```json
[
  {
    "connectionId": "string(uuid)",
    "externalCalendarId": "string",
    "externalEventId": "string",
    "id": "string(uuid)",
    "lastSyncedAt": "string(date-time)",
    "providerKey": "string",
    "remoteUpdatedAt": "string(date-time)",
    "remoteVersion": "string",
    "scheduleId": "string(uuid)"
  }
]
```

## DELETE /v1/calendar-sync/links
캘린더 동기화 링크 묶음 삭제
인증: 필요 (Bearer)

파라미터:
- `ids` (query, 필수): ['string(uuid)']

응답 204: (본문 없음)
응답 400: (본문 없음)

## GET /v1/categories
카테고리 목록 조회
인증: 필요 (Bearer)

응답 200:
```json
[
  {
    "color": "string",
    "id": "string(uuid)",
    "name": "string",
    "sortOrder": "integer(int32)"
  }
]
```

## POST /v1/categories
카테고리 생성
인증: 필요 (Bearer)

요청 본문:
```json
{
  "color": "string",
  "name": "string"
}
```

응답 201:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```
응답 400:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```
응답 409:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```

## PATCH /v1/categories/{id}
카테고리 수정
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "color": "string",
  "name": "string"
}
```

응답 200:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```
응답 400:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```
응답 404:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```
응답 409:
```json
{
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```

## DELETE /v1/categories/{id}
카테고리 삭제
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)
응답 404: (본문 없음)

## GET /v1/events
이벤트 스트림 구독
인증: 필요 (Bearer)

응답 200:
```json
"string"
```

## POST /v1/events
행동 이벤트 배치 수집
인증: 필요 (Bearer)

요청 본문:
```json
{
  "events": [
    {
      "anonymousId": "...",
      "appVersion": "...",
      "clientEventId": "...",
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

응답 202: (본문 없음)

## GET /v1/holidays
한 해의 공휴일 조회
인증: 필요 (Bearer)

파라미터:
- `year` (query, 필수): integer(int32)

응답 200:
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
응답 400:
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

## POST /v1/inquiries
문의 접수
인증: 필요 (Bearer)

요청 본문:
```json
{
  "category": "ACCOUNT | SCHEDULE | AI_RESULT | PAYMENT | BUG | ETC",
  "contactEmail": "string(email)",
  "content": "string",
  "title": "string"
}
```

응답 201:
```json
{
  "id": "string(uuid)",
  "status": "RECEIVED | ANSWERED"
}
```

## GET /v1/integrations
내 연동 목록
인증: 필요 (Bearer)

응답 200:
```json
[
  {
    "accessTokenExpiresAt": "string(date-time)",
    "accountLabel": "string",
    "connectedAt": "string(date-time)",
    "email": "string",
    "externalAccountId": "string",
    "id": "string(uuid)",
    "providerKey": "string",
    "refreshTokenExpiresAt": "string(date-time)",
    "status": "CONNECTED | NEEDS_RECONSENT"
  }
]
```

## GET /v1/integrations/providers
연동 가능한 서비스 목록
인증: 필요 (Bearer)

파라미터:
- `kind` (query, 선택): MESSENGER | CALENDAR

응답 200:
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
응답 400:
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

## DELETE /v1/integrations/{id}
연동 해제
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)
응답 404: (본문 없음)

## POST /v1/integrations/{id}/refresh
액세스 토큰 갱신
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "accessTokenExpiresAt": "string(date-time)",
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "email": "string",
  "externalAccountId": "string",
  "id": "string(uuid)",
  "providerKey": "string",
  "refreshTokenExpiresAt": "string(date-time)",
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 409:
```json
{
  "accessTokenExpiresAt": "string(date-time)",
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "email": "string",
  "externalAccountId": "string",
  "id": "string(uuid)",
  "providerKey": "string",
  "refreshTokenExpiresAt": "string(date-time)",
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```
응답 502:
```json
{
  "accessTokenExpiresAt": "string(date-time)",
  "accountLabel": "string",
  "connectedAt": "string(date-time)",
  "email": "string",
  "externalAccountId": "string",
  "id": "string(uuid)",
  "providerKey": "string",
  "refreshTokenExpiresAt": "string(date-time)",
  "status": "CONNECTED | NEEDS_RECONSENT"
}
```

## GET /v1/integrations/{id}/rooms
고른 대화방
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## PUT /v1/integrations/{id}/rooms
대화방 선택 저장
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "externalRoomIds": [
    "string"
  ]
}
```

응답 200:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 409:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 502:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## GET /v1/integrations/{id}/rooms/available
연동 계정이 참여 중인 대화방 전체
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 404:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 409:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```
응답 502:
```json
[
  {
    "externalRoomId": "string",
    "name": "string",
    "selected": "boolean"
  }
]
```

## POST /v1/integrations/{providerKey}/authorization
OAuth 인증 시작
인증: 필요 (Bearer)

파라미터:
- `providerKey` (path, 필수): string

응답 200:
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 404:
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```
응답 409:
```json
{
  "authorizeUrl": "string",
  "state": "string"
}
```

## GET /v1/integrations/{providerKey}/callback
OAuth 콜백 처리
인증: 필요 (Bearer)

파라미터:
- `providerKey` (path, 필수): string
- `code` (query, 선택): string
- `state` (query, 선택): string
- `error` (query, 선택): string

응답 302: (본문 없음)

## POST /v1/integrations/{providerKey}/events
메신저 이벤트 수신
인증: 필요 (Bearer)

파라미터:
- `providerKey` (path, 필수): string

요청 본문:
```json
"string(byte)"
```

응답 200:
```json
"string"
```
응답 401:
```json
"string"
```
응답 404:
```json
"string"
```

## GET /v1/interpretation-jobs
AI 요청 기록 조회
인증: 필요 (Bearer)

파라미터:
- `cursor` (query, 선택): string

응답 200:
```json
{
  "content": [
    {
      "failureReason": "...",
      "hint": "...",
      "inputAssets": "...",
      "inputSource": "...",
      "inputText": "...",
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
응답 400:
```json
{
  "content": [
    {
      "failureReason": "...",
      "hint": "...",
      "inputAssets": "...",
      "inputSource": "...",
      "inputText": "...",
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 404:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```

## GET /v1/interpretation-jobs/{id}/proposals
요청이 낳은 제안 조회
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
[
  {
    "confidence": "number(double)",
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "categoryId": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "title": "..."
    },
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED",
    "scheduleId": "string(uuid)",
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED",
    "targetCandidates": [
      "..."
    ],
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL"
  }
]
```
응답 404:
```json
[
  {
    "confidence": "number(double)",
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "categoryId": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "title": "..."
    },
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED",
    "scheduleId": "string(uuid)",
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED",
    "targetCandidates": [
      "..."
    ],
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL"
  }
]
```

## POST /v1/interpretation-jobs/{id}/retry
실패한 요청 다시 보내기
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "additionalText": "string"
}
```

응답 200:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 404:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 409:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```

## GET /v1/me
내 프로필 조회
인증: 필요 (Bearer)

응답 200:
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## DELETE /v1/me
회원 탈퇴 — 계정에 탈퇴 표시를 남기고 세션·기기 토큰·연동을 끊는다. 30일 동안은 같은 소셜 계정으로 로그인하면 복구할 수 있고(`POST /v1/auth/restore`), 그동안 같은 소셜 계정으로 새로 가입할 수 없다. 30일이 지나면 계정 정보(소셜 신원·이메일·닉네임)와 연동 정보, 알림·자동화 설정이 지워진다. 일정·메시지 기록은 계정과 분리해 탈퇴 후 3년간 보관한 뒤 계정과 함께 모두 지운다.
인증: 필요 (Bearer)

응답 204: (본문 없음)

## GET /v1/me/automation-settings
자동화 설정 조회
인증: 필요 (Bearer)

응답 200:
```json
{
  "connectionOverrides": {},
  "defaultMode": "AUTOMATIC | SEMI_AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

## PATCH /v1/me/automation-settings
자동화 설정 변경
인증: 필요 (Bearer)

요청 본문:
```json
{
  "connectionOverrides": {},
  "defaultMode": "AUTOMATIC | SEMI_AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

응답 200:
```json
{
  "connectionOverrides": {},
  "defaultMode": "AUTOMATIC | SEMI_AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```
응답 404:
```json
{
  "connectionOverrides": {},
  "defaultMode": "AUTOMATIC | SEMI_AUTOMATIC | MANUAL",
  "minimumConfidence": "number(double)",
  "sourceOverrides": {}
}
```

## GET /v1/me/consents
동의 이력 조회
인증: 필요 (Bearer)

응답 200:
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

요청 본문:
```json
{
  "agreedToAge": "boolean",
  "agreedToMarketing": "boolean",
  "agreedToPrivacy": "boolean",
  "agreedToTerms": "boolean"
}
```

응답 200:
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
응답 400:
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

요청 본문:
```json
{
  "environment": "SANDBOX | PRODUCTION",
  "platform": "IOS | ANDROID",
  "provider": "APNS | FCM",
  "token": "string"
}
```

응답 204: (본문 없음)
응답 404: (본문 없음)

## DELETE /v1/me/device-tokens
기기 푸시 토큰 해제
인증: 필요 (Bearer)

요청 본문:
```json
{
  "provider": "APNS | FCM",
  "token": "string"
}
```

응답 204: (본문 없음)

## PATCH /v1/me/nickname
닉네임 변경
인증: 필요 (Bearer)

요청 본문:
```json
{
  "nickname": "string"
}
```

응답 200:
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```
응답 409:
```json
{
  "email": "string",
  "id": "string(uuid)",
  "nickname": "string",
  "provider": "GOOGLE | APPLE | KAKAO",
  "timezone": "string"
}
```

## GET /v1/me/notification-settings
알림 설정 조회
인증: 필요 (Bearer)

응답 200:
```json
{
  "connectedSourceEnabled": "boolean",
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean"
}
```

## PATCH /v1/me/notification-settings
알림 설정 변경
인증: 필요 (Bearer)

요청 본문:
```json
{
  "connectedSourceEnabled": "boolean",
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingEnabled": "boolean",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean"
}
```

응답 200:
```json
{
  "connectedSourceEnabled": "boolean",
  "eventReminderEnabled": "boolean",
  "heldRequestEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingPushEnabled": "boolean",
  "pushEnabled": "boolean",
  "requestedAnalysisEnabled": "boolean"
}
```

## GET /v1/me/usage
내 사용량 조회
인증: 필요 (Bearer)

응답 200:
```json
{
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

## GET /v1/notices
공지사항 목록 조회
인증: 불필요 (공개)

파라미터:
- `page` (query, 선택): integer(int32)
- `size` (query, 선택): integer(int32)

응답 200:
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
응답 400:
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "content": "string",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```
응답 404:
```json
{
  "content": "string",
  "id": "string(uuid)",
  "pinned": "boolean",
  "publishedAt": "string(date-time)",
  "title": "string"
}
```

## GET /v1/policies/{type}
현재 시행 중인 정책 문서 조회
인증: 불필요 (공개)

파라미터:
- `type` (path, 필수): string

응답 200:
```json
{
  "content": "string",
  "effectiveAt": "string(date-time)",
  "id": "string(uuid)",
  "type": "string",
  "version": "string"
}
```
응답 404:
```json
{
  "content": "string",
  "effectiveAt": "string(date-time)",
  "id": "string(uuid)",
  "type": "string",
  "version": "string"
}
```

## POST /v1/schedule-interpretations
일정 해석 접수
인증: 필요 (Bearer)

요청 본문:
```json
{
  "objectKeys": [
    "string"
  ],
  "source": "string",
  "text": "string"
}
```

응답 202:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 400:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```

## GET /v1/schedule-interpretations/held
보관함
인증: 필요 (Bearer)

파라미터:
- `cursor` (query, 선택): string(uuid)
- `size` (query, 선택): integer(int32)

응답 200:
```json
{
  "content": [
    {
      "heldAt": "...",
      "imageCount": "...",
      "jobId": "...",
      "source": "...",
      "text": "..."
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)

## POST /v1/schedule-interpretations/held/{id}/resume
보관함 요청 다시 보내기
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 202:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 402:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```
응답 404:
```json
{
  "failureReason": "NOT_SCHEDULE_TALK | TIME_UNRESOLVED | NOTHING_TO_CHANGE | PROVIDER_FAILED | TIMED_OUT",
  "interpretationId": "string(uuid)",
  "jobId": "string(uuid)",
  "status": "PENDING | RUNNING | DONE | NO_SCHEDULE | FAILED | HELD"
}
```

## GET /v1/schedule-proposals
제안 목록 조회
인증: 필요 (Bearer)

파라미터:
- `status` (query, 선택): PENDING | ACCEPTED | REJECTED

응답 200:
```json
[
  {
    "confidence": "number(double)",
    "groupId": "string(uuid)",
    "hint": "string",
    "id": "string(uuid)",
    "originalMessage": "string",
    "proposedSchedule": {
      "allDay": "...",
      "categoryId": "...",
      "date": "...",
      "dateShiftDays": "...",
      "description": "...",
      "endAt": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "startAt": "...",
      "timeOfDay": "...",
      "title": "..."
    },
    "requestId": "string(uuid)",
    "retryable": "boolean",
    "reviewReason": "BELOW_CONFIDENCE | AUTOMATION_MODE | TARGET_NOT_FOUND | TARGET_AMBIGUOUS | TARGET_TOO_MANY | DUPLICATE_SUSPECTED",
    "scheduleId": "string(uuid)",
    "sourceAssets": [
      "..."
    ],
    "status": "PENDING | ACCEPTED | REJECTED",
    "targetCandidates": [
      "..."
    ],
    "targetScheduleId": "string(uuid)",
    "targetScheduleIds": [
      "string(uuid)"
    ],
    "truncated": "boolean",
    "type": "CREATE | UPDATE | CANCEL"
  }
]
```

## POST /v1/schedule-proposals/{id}/accept
제안 수락
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "categoryId": "string(uuid)",
  "reminderMinutesBefore": [
    "integer(int32)"
  ],
  "targetScheduleId": "string(uuid)",
  "targetScheduleIds": [
    "string(uuid)"
  ]
}
```

응답 200:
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
      "categoryId": "...",
      "color": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "timezone": "...",
      "title": "..."
    }
  ]
}
```
응답 404:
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
      "categoryId": "...",
      "color": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "timezone": "...",
      "title": "..."
    }
  ]
}
```
응답 409:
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
      "categoryId": "...",
      "color": "...",
      "description": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "interpretationId": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "source": "...",
      "sourceAssets": "...",
      "sourceChannelName": "...",
      "sourceExternalMessageId": "...",
      "sourceMessage": "...",
      "sourcePlatform": "...",
      "startAt": "...",
      "status": "...",
      "timezone": "...",
      "title": "..."
    }
  ]
}
```

## POST /v1/schedule-proposals/{id}/reject
제안 거절
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)
응답 404: (본문 없음)
응답 409: (본문 없음)

## GET /v1/schedules
일정 커서 페이지 조회
인증: 필요 (Bearer)

파라미터:
- `from` (query, 선택): string(date-time)
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200:
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryId": "...",
      "color": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "startAt": "...",
      "status": "...",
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

요청 본문:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

응답 201:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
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
  "timezone": "string",
  "title": "string"
}
```

## GET /v1/schedules/range
기간 내 일정 조회
인증: 필요 (Bearer)

파라미터:
- `from` (query, 필수): string(date-time)
- `to` (query, 필수): string(date-time)

응답 200:
```json
[
  {
    "allDay": "boolean",
    "categoryId": "string(uuid)",
    "color": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "startAt": "string(date-time)",
    "status": "string",
    "title": "string"
  }
]
```
응답 400:
```json
[
  {
    "allDay": "boolean",
    "categoryId": "string(uuid)",
    "color": "string",
    "endAt": "string(date-time)",
    "externalCalendarEventId": "string",
    "externalCalendarProvider": "string",
    "id": "string(uuid)",
    "location": "string",
    "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
    "recurrenceEndAt": "string(date-time)",
    "reminderMinutesBeforeList": [
      "integer(int32)"
    ],
    "startAt": "string(date-time)",
    "status": "string",
    "title": "string"
  }
]
```

## GET /v1/schedules/search
일정 검색
인증: 필요 (Bearer)

파라미터:
- `q` (query, 선택): string
- `categoryId` (query, 선택): string(uuid)
- `period` (query, 선택): ALL | UPCOMING | PAST
- `cursor` (query, 선택): string
- `limit` (query, 선택): integer(int32)

응답 200:
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryId": "...",
      "color": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "startAt": "...",
      "status": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string",
  "totalElements": "integer(int64)"
}
```
응답 400:
```json
{
  "content": [
    {
      "allDay": "...",
      "categoryId": "...",
      "color": "...",
      "endAt": "...",
      "externalCalendarEventId": "...",
      "externalCalendarProvider": "...",
      "id": "...",
      "location": "...",
      "recurrence": "...",
      "recurrenceEndAt": "...",
      "reminderMinutesBeforeList": "...",
      "startAt": "...",
      "status": "...",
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

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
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
  "timezone": "string",
  "title": "string"
}
```
응답 404:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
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
  "timezone": "string",
  "title": "string"
}
```

## PATCH /v1/schedules/{id}
일정 수정
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "clearCategory": "boolean",
  "clearExternalCalendar": "boolean",
  "clearRecurrenceEndAt": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "startAt": "string(date-time)",
  "timezone": "string",
  "title": "string"
}
```

응답 200:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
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
  "timezone": "string",
  "title": "string"
}
```
응답 404:
```json
{
  "allDay": "boolean",
  "categoryId": "string(uuid)",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "externalCalendarEventId": "string",
  "externalCalendarProvider": "string",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "recurrence": "NONE | DAILY | WEEKLY | MONTHLY | YEARLY",
  "recurrenceEndAt": "string(date-time)",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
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
  "timezone": "string",
  "title": "string"
}
```

## DELETE /v1/schedules/{id}
일정 삭제
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 204: (본문 없음)
응답 404: (본문 없음)

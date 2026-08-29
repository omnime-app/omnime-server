# Omnime API — 엔드포인트 요약

OpenAPI 3.1.0 · 버전 v1

**이 파일은 `scripts/export-openapi.sh`가 생성한다. 직접 고치지 말 것.**
전체 스펙은 `api/openapi.json`에 있다. 여기서 엔드포인트를 찾고, 세부는 그쪽에서 본다.

인증이 필요한 엔드포인트는 `Authorization: Bearer <accessToken>` 를 요구한다.

## POST /v1/auth/refresh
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

## POST /v1/auth/sign-in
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
  "tokenType": "string"
}
```
응답 202:
```json
{
  "signupToken": "string"
}
```

## POST /v1/auth/sign-out
인증: 불필요 (공개)

요청 본문:
```json
{
  "refreshToken": "string"
}
```

응답 200: (본문 없음)

## POST /v1/auth/sign-up
인증: 불필요 (공개)

요청 본문:
```json
{
  "signupToken": "string",
  "timezone": "string"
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

## GET /v1/categories
인증: 필요 (Bearer)

응답 200:
```json
[
  {
    "builtInKey": "string",
    "color": "string",
    "id": "string(uuid)",
    "name": "string",
    "sortOrder": "integer(int32)"
  }
]
```

## POST /v1/categories
인증: 필요 (Bearer)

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
  "builtInKey": "string",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```

## PATCH /v1/categories/{id}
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
  "builtInKey": "string",
  "color": "string",
  "id": "string(uuid)",
  "name": "string",
  "sortOrder": "integer(int32)"
}
```

## DELETE /v1/categories/{id}
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200: (본문 없음)

## POST /v1/inquiries
인증: 필요 (Bearer)

요청 본문:
```json
{
  "imageUrls": [
    "string(uri)"
  ],
  "text": "string"
}
```

응답 200:
```json
{
  "id": "string(uuid)",
  "status": "RECEIVED"
}
```

## GET /v1/me
인증: 필요 (Bearer)

응답 200:
```json
{
  "id": "string(uuid)",
  "nickname": "string",
  "timezone": "string"
}
```

## DELETE /v1/me
인증: 필요 (Bearer)

응답 200: (본문 없음)

## PATCH /v1/me/nickname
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
  "id": "string(uuid)",
  "nickname": "string",
  "timezone": "string"
}
```

## GET /v1/me/notification-settings
인증: 필요 (Bearer)

응답 200:
```json
{
  "aiSuggestionEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingEnabled": "boolean",
  "scheduleReminderEnabled": "boolean"
}
```

## PATCH /v1/me/notification-settings
인증: 필요 (Bearer)

요청 본문:
```json
{
  "aiSuggestionEnabled": "boolean",
  "marketingEnabled": "boolean",
  "scheduleReminderEnabled": "boolean"
}
```

응답 200:
```json
{
  "aiSuggestionEnabled": "boolean",
  "marketingAgreedAt": "string(date-time)",
  "marketingEnabled": "boolean",
  "scheduleReminderEnabled": "boolean"
}
```

## GET /v1/notices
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

## GET /v1/notices/{id}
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

## GET /v1/policies/{type}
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

## GET /v1/policies/{type}/versions
인증: 불필요 (공개)

파라미터:
- `type` (path, 필수): string

응답 200:
```json
[
  {
    "effectiveAt": "string(date-time)",
    "id": "string(uuid)",
    "version": "string"
  }
]
```

## POST /v1/schedule-interpretations
인증: 필요 (Bearer)

요청 본문:
```json
{
  "imageUrls": [
    "string(uri)"
  ],
  "text": "string"
}
```

응답 200:
```json
{
  "confidence": "number(double)",
  "endAt": "string(date-time)",
  "location": "string",
  "startAt": "string(date-time)",
  "title": "string"
}
```

## GET /v1/schedules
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
      "color": "...",
      "endAt": "...",
      "id": "...",
      "location": "...",
      "startAt": "...",
      "status": "...",
      "title": "..."
    }
  ],
  "hasNext": "boolean",
  "nextCursor": "string"
}
```

## POST /v1/schedules
인증: 필요 (Bearer)

요청 본문:
```json
{
  "allDay": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "location": "string",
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
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "source": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "timezone": "string",
  "title": "string"
}
```

## GET /v1/schedules/range
인증: 필요 (Bearer)

파라미터:
- `from` (query, 필수): string(date-time)
- `to` (query, 필수): string(date-time)

응답 200:
```json
[
  {
    "allDay": "boolean",
    "color": "string",
    "endAt": "string(date-time)",
    "id": "string(uuid)",
    "location": "string",
    "startAt": "string(date-time)",
    "status": "string",
    "title": "string"
  }
]
```

## GET /v1/schedules/{id}
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200:
```json
{
  "allDay": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "source": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "timezone": "string",
  "title": "string"
}
```

## PATCH /v1/schedules/{id}
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

요청 본문:
```json
{
  "allDay": "boolean",
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "location": "string",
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
  "color": "string",
  "description": "string",
  "endAt": "string(date-time)",
  "id": "string(uuid)",
  "interpretationId": "string(uuid)",
  "location": "string",
  "reminderMinutesBeforeList": [
    "integer(int32)"
  ],
  "source": "string",
  "startAt": "string(date-time)",
  "status": "string",
  "timezone": "string",
  "title": "string"
}
```

## DELETE /v1/schedules/{id}
인증: 필요 (Bearer)

파라미터:
- `id` (path, 필수): string(uuid)

응답 200: (본문 없음)

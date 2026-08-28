# Domain Rules

## AI 폴백 정책

`FallbackAiGateway`는 **`RetryableAiException`에서만** 두 번째 provider로 넘어간다.

| 상황 | 폴백 |
|---|---|
| 타임아웃, 커넥션 실패 | O |
| HTTP 408 / 409 / 429 / 5xx | O |
| 인증(401) / 인가(403) | X — 그대로 전파 |
| 잘못된 요청(400), 스키마 오류 | X — 그대로 전파 |

이 catch를 `Exception`으로 넓히지 않는다. 넓히면 설정 오류가 비용과 지연으로 바뀌고 원인이 가려진다.
`fallbackEnabled`가 꺼져 있으면 재시도 가능한 오류여도 전파한다.

## 해석 결과 계약

`ScheduleDraft(title, startAt, endAt, location, confidence)`.

- `startAt`/`endAt`은 아는 경우 ISO-8601 offset date-time이다.
- `confidence`는 0과 1 사이다.
- **없는 사실을 지어내지 않는다.** 모르면 null로 둔다. 시스템 프롬프트가 이를 지시하고 있으며,
  프롬프트를 고칠 때도 이 조항은 유지한다.
- 모델이 코드펜스로 감싼 JSON을 돌려주는 경우가 있어 파싱 전에 펜스를 벗긴다. 파싱 실패는 삼키지 않고
  `IllegalStateException`으로 올린다.

## 일정 도메인

- `Schedule`은 `timezone`을 필수로 갖는다. 서버는 시간대를 추론해 저장하지 않는다.
- 확정 일정(`Schedule`)과 AI 제안(`ScheduleDraft`)을 한 모델로 합치지 않는다.
- 자동 확정 여부는 서버 정책이 아니라 클라이언트 정책이다. 서버는 confidence를 정직하게 내려보낸다.

## 아직 없는 것

인증/인가(Apple Sign In, JWT), S3 presigned upload, pgvector, Redis, Kafka, 별도 AI worker.
시큐리티 체인이 `/v1/schedule-interpretations/**`를 TODO와 함께 열어 두고 있다.
필요한 유스케이스가 생기기 전에 미리 만들지 않는다.

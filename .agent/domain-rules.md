# Domain Rules

일정과 AI 해석에 대한 규칙. 인증·세션은 [auth-rules.md](auth-rules.md)에 있다.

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

`ScheduleDraft(title, startAt, endAt, allDay, location, description, categoryId)`이고, 이것을 담는
`ScheduleProposal`이 `confidence`와 원문을 갖는다 — 신뢰도는 일정이 아니라 해석의 속성이다.

- `startAt`/`endAt`은 아는 경우 ISO-8601 offset date-time이다.
- `confidence`는 0과 1 사이다.
- `categoryId`는 AI가 사용자의 카테고리를 모르므로 항상 비어 있다. 수락하면서 사용자가 고른다.
- **없는 사실을 지어내지 않는다.** 모르면 null로 둔다. 시스템 프롬프트가 이를 지시하고 있으며,
  프롬프트를 고칠 때도 이 조항은 유지한다.
- 모델이 코드펜스로 감싼 JSON을 돌려주는 경우가 있어 파싱 전에 펜스를 벗긴다. 파싱 실패는 삼키지 않고
  `IllegalStateException`으로 올린다.

## 일정 도메인

- `Schedule`은 `timezone`을 필수로 갖는다. 서버는 시간대를 추론해 저장하지 않는다.
- 확정 일정(`Schedule`)과 AI 제안(`ScheduleDraft`)을 한 모델로 합치지 않는다.
- 자동 확정은 사용자의 자동화 설정을 서버가 적용해 판정한다(`AutomationPolicy`). 신뢰도가 최소
  신뢰도에 못 미치면 자동 모드여도 AI Inbox(`PENDING`)로 남긴다. 서버는 confidence를 손대지 않고
  그대로 내려보내므로 클라이언트도 같은 값으로 판단할 수 있다.

## 일정 카테고리

- 일정은 **무카테고리가 가능하다.** `schedules.category_id`는 nullable이고, 생성 시 카테고리를
  주지 않으면 무카테고리로 남는다. 기본 카테고리를 임의로 붙이지 않는다.
- 카테고리를 지우면 그 카테고리를 쓰던 일정은 **무카테고리가 된다**(`ON DELETE SET NULL`).
  다른 카테고리로 옮기지 않는다. 사용자가 지운 분류를 서버가 대신 골라주지 않는다.
- 기본 카테고리(`built_in_key != null`)는 이름·색을 바꿀 수 있지만 삭제할 수 없다. 무카테고리가
  가능해진 뒤로는 "카테고리가 0개가 되는 것"을 막을 이유는 사라졌지만, 클라이언트가 같은 규칙으로
  동작하고 있어 서버도 유지한다.
- 사용자당 카테고리는 최대 20개다.
- **색 우선순위: 일정의 `color`가 있으면 그것, 없으면 카테고리 색, 그것도 없으면 무채색.**
  일정과 카테고리가 각각 색을 가지므로 규칙이 없으면 화면마다 다르게 그린다.
- 일정의 원본 출처(`source_platform` / `source_channel_name` / `source_external_message_id`)는
  **클라이언트가 정하지 않는다.** 손으로 만든 일정은 비어 있고 AI 해석 경로만 채운다. 요청 본문으로
  받으면 출처를 위조할 수 있다.

## 아직 없는 것

S3 presigned upload, pgvector, Kafka, 별도 AI worker.
필요한 유스케이스가 생기기 전에 미리 만들지 않는다.

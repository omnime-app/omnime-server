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

## 인증

stateless JWT다. 앱 클라이언트라 세션을 쓸 수 없다.

- 액세스 토큰은 HS256, 기본 TTL 30분. `iss`는 평문 `omnime`(StringOrURI)이다.
- `security.jwt.secret`이 비어 있으면 기동 시 임시 키를 만들고 경고한다. 개발 편의용이며
  운영에서는 `JWT_SECRET`을 반드시 설정한다.
- 에러/비동기 디스패치는 `permitAll`이다. 이걸 빼면 permitAll 엔드포인트의 5xx가 빈 401로 둔갑한다.

## 일정 카테고리

- 일정은 **무카테고리가 가능하다.** `schedules.category_id`는 nullable이고, 생성 시 카테고리를
  주지 않으면 무카테고리로 남는다. 기본 카테고리를 임의로 붙이지 않는다.
- 카테고리를 지우면 그 카테고리를 쓰던 일정은 **무카테고리가 된다**(`ON DELETE SET NULL`).
  다른 카테고리로 옮기지 않는다. 사용자가 지운 분류를 서버가 대신 골라주지 않는다.
- 기본 카테고리(`built_in_key != null`)는 이름·색을 바꿀 수 있지만 삭제할 수 없다. 무카테고리가
  가능해진 뒤로는 "카테고리가 0개가 되는 것"을 막을 이유는 사라졌지만, 클라이언트가 같은 규칙으로
  동작하고 있어 서버도 유지한다.
- 사용자당 카테고리는 최대 20개다.

## 소셜 로그인

Google / Apple / Kakao 세 곳을 지원한다. 앱 SDK가 받은 id_token만 받고 authorization code
플로우는 쓰지 않는다. 서명 알고리즘은 세 곳 다 RS256이다.

| provider | issuer |
|---|---|
| GOOGLE | `https://accounts.google.com` |
| APPLE | `https://appleid.apple.com` |
| KAKAO | `https://kauth.kakao.com` |

**네이버는 지원하지 않는다.** `https://nid.naver.com/.well-known/openid-configuration`이 JWKS까지
정상 응답하지만 일반 애플리케이션에 id_token을 발급하지 않는다. 디스커버리 문서가 있다는 이유로
다시 추가하지 않는다.

- 계정 식별 키는 `(provider, subject)`다. **이메일로 계정을 병합하지 않는다.** 네이버는 이메일을
  안 줄 수 있고 Apple은 프라이빗 릴레이 주소를 준다.
- `aud`는 제공자마다 여러 개일 수 있다(플랫폼별 client id). 허용 목록으로 검사한다.
- 키는 `kid`로 고르고 헤더가 RS256인지를 따로 강제한다. 알고리즘 매칭 기반 선택기를 쓰지 않는
  이유는 캐시와 로테이션 갱신 정책을 우리가 소유해야 하고, JWK에 `alg`가 없어도 검증되어야 하기
  때문이다.
- 공개키는 Caffeine으로 캐시하되, 모르는 `kid`를 만나면 로테이션으로 보고 1회 강제 갱신한다.
  TTL만 두면 제공자가 키를 돌린 순간부터 TTL이 끝날 때까지 그 제공자 로그인이 전부 실패한다.
  강제 갱신에는 최소 간격을 둔다 — 없으면 아무 `kid`나 넣은 토큰으로 제공자를 두들기게 만들 수 있다.

## 리프레시 토큰

Redis에 불투명 토큰으로 저장하고 재발급마다 회전시킨다.

- 한 번의 로그인에서 파생된 회전 사슬을 **계열(family)**로 묶는다.
- **회전만 하고 재사용 감지를 하지 않으면 회전의 보안 이득이 절반만 남는다.** 이미 사용된 토큰이
  다시 오면 탈취로 보고 그 계열 전체를 폐기한다. 정상 사용자도 함께 로그아웃되지만, 공격자가
  훔친 사슬을 계속 쓰는 것보다 낫다.
- `markUsed`는 원자적이어야 한다. 읽고 나서 쓰면 동시 요청 둘 다 회전에 성공한다.
- 액세스 토큰은 폐기 검사를 하지 않는다. 탈취되면 `exp`까지 유효하므로 TTL을 짧게(30분) 둔다.
- Redis 재시작 시 전원 로그아웃되지 않도록 AOF를 켠다.
- 토큰/계열/사용자 세 종류의 키는 사용자별로 해시 태그 `{u:<userId>}`를 공유한다. Redis Cluster가
  이 태그만으로 슬롯을 정하므로, `issue`/`markUsed`/`revokeFamily`/`revokeAllForUser`를 각각 EVAL
  한 번으로 원자화할 수 있다. `revokeFamily`는 `familyId`만으로 키를 조립할 수 없어
  `(userId, familyId)`를 받는다.
- 토큰 값은 `Base64URL(userId 16바이트 ‖ random 32바이트)`다. 토큰 키의 TTL은 발급 시에만 정하고
  조회·사용 표시로 늘리지 않는다 — 슬라이딩 윈도우가 되면 만료 정책이 무의미해진다.

## 아직 없는 것

S3 presigned upload, pgvector, Kafka, 별도 AI worker.
필요한 유스케이스가 생기기 전에 미리 만들지 않는다.

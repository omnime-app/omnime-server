---
paths:
  - "app/api/src/main/resources/config/application-integration.yml"
  - "domain/integration/**"
  - "infrastructure/integration/**"
  - "app/api/src/main/java/**/Integration*.java"
---

# 연동 제공자 추가

Webex -> Slack -> Discord를 붙이는 동안 같은 자리에서 반복해 틀렸다. 새 제공자는 이 순서로 확인한다.

OAuth 요청 파라미터와 스코프 등록 규칙은 `.agent/auth-rules.md`에 있다. 하나만 덧붙인다:
**이름이 그럴듯하다고 쓸 수 있는 스코프가 아니다.** Discord `messages.read`는 이름과 달리 로컬 RPC
전용이라 서버에서 쓸 수 없다. 자기가 여는 엔드포인트를 이름으로 밝히지 않는 스코프는 의심하고
설명문을 끝까지 읽는다.

## 먼저 설정으로 되는지 본다

제공자 추가는 원칙적으로 `application-integration.yml` 블록 하나와 `Provider`/`Dialect` knob이다.
어댑터 클래스를 새로 만들기 전에 knob으로 흡수되는지 확인한다.

- 새 knob에는 **기존 제공자의 동작이 바뀌지 않는 기본값**을 준다. `dialect`에 적지 않은 항목이
  기본값(scope / 공백 / GET / DELETE)인 것이 그 규약이다.
- 그 기본값을 테스트로 고정한다. Discord가 `authorize-parameters`·`channels-url`·`bot-token`을 더할 때
  Webex·Slack의 요청이 한 글자도 바뀌지 않는 것을 테스트가 지킨다.

## "연동 하나"가 무엇인지 정한다 — 가장 자주 틀린 곳

`IntegrationAccountResponse.subject()`가 그것을 정한다. **토큰이 통하는 범위가 연동의 단위다.**

| 제공자 | 단위 | 이유 |
|---|---|---|
| Webex | 사람 | 토큰이 그 사람 전체에 통한다 |
| Slack | 워크스페이스 × 사람 | 토큰이 워크스페이스 하나에만 통한다 (`team_id:user_id`) |
| Discord | 서버(길드) | 봇이 서버마다 따로 들어간다 |

붙이기 전에 답한다: **같은 사람이 이걸 두 번 붙일 수 있나? 그때 연동은 둘이어야 하나?**
틀리면 두 번째 연동이 첫 번째를 조용히 덮어쓴다. Slack에서 한 번, Discord에서 또 한 번 겪었다.

## 방의 모양이 제공자마다 다르다

- Webex·Slack은 방 목록이 한 번에 온다. Discord는 길드를 받아 그 안의 채널을 다시 조회한다
  (`channels-url`). 계층이 한 겹 더 있을 수 있다고 보고 설계한다.
- **목록을 여는 토큰이 다를 수 있다.** Discord 채널 목록은 사용자 토큰이 아니라 봇 토큰(`bot-token`)으로
  연다 — 그 엔드포인트를 여는 user 스코프가 없기 때문이다.

## 이벤트 수신 방식이 근본적으로 다르다

- Webex·Slack은 HTTP 웹훅이다. Discord는 **Gateway(WebSocket)뿐이고 메시지를 주는 HTTP 웹훅이 없다.**
  수신 경로가 무엇인지를 붙이기 전에 확인한다. 없으면 방을 골라도 아무것도 들어오지 않는다.
- 페이로드에 본문이 실려 오는지도 다르다. Slack은 인라인, Webex는 id만 보내 추가 조회가 필요하다 —
  `InboundEventGateway.materialize`가 그 비대칭을 흡수한다.
- 서명 검증은 알고리즘·헤더·키 출처가 전부 다르다(Slack HMAC-SHA256 `v0:ts:body` / 앱 전역 secret,
  Webex HMAC-SHA1 raw body / 웹훅별 secret). **공통 필터로 빼려 하지 마라.** 하나로 합치면 어느 쪽도
  정확하지 않은 검사가 된다.
- **등록은 방마다가 아니라 연동마다 하나다.** 방별 필터를 받는 제공자(Webex `filter=roomId=...`)에게도
  쓰지 않는다 — 제공자는 전달이 계속 실패한 등록을 **등록마다 각각** 끄고(Webex는 5분 100회, 자동
  복구 없음) 방 수만큼 그 대상이 늘어난다. 거르는 일은 `ReceiveIntegrationMessage`가 어차피 모든
  제공자에게 하므로 공짜다. **방 선택이 비면 등록을 지운다** — 그게 사용자가 수집을 멈추는 경로다.
- 우리 수신 주소는 `integration.public-base-url` 하나에서 만든다(`IntegrationProperties.eventsUrl`).
  제공자 블록의 URL은 전부 제공자 것이고, 우리 주소를 제공자마다 적으면 호스트가 바뀌는 날 빠뜨린다.

## 켜는 순서: 자격 증명 -> enabled -> available

`integration_providers.available`(DB 고정값)과 `integration.oauth.<key>.enabled`(설정값)는 **별개
스위치다.** 자격 증명이 빈 채 `available`만 켜면 앱에 연결 버튼이 멀쩡히 보이고 누르는 순간 500이다.

이중 스위치 자체가 개선 대상이다 — `available`을 설정에서 파생시킬 수 있는지 다시 본다.

## 누르기 전에 알아야 할 것은 `consent_notice`에

제공자 고유 조건은 카탈로그의 `consent_notice`에 넣는다. 앱이 연동 시작 전 알럿으로 띄운다.
앱을 다시 배포하지 않고 고치려고 DB에 둔 값이다. Slack은 워크스페이스에 앱이 설치되고 관리자 승인이
필요할 수 있다는 것, Discord는 서버에 봇을 추가할 권한이 있어야 한다는 것이 그것이다.

## 콘솔에도 값을 넣는다

코드와 `.env`만 고치면 절반이다. **제공자 콘솔의 Redirect URI와 스코프도 함께 맞춘다.** 서버 주소가
바뀌면 모든 제공자 콘솔을 고쳐야 한다. 놓치면 콜백이 서버에 도달조차 하지 않아 로그에 아무 흔적이
남지 않는다 — 실제로 원인을 찾는 데 오래 걸렸다.

## 메신저가 아닌 제공자는 카탈로그만 공유한다

지금의 추상화(`IntegrationRoom` 선택 -> 그 방의 메시지 수신 -> AI 해석)는 **메신저 모양이다.**
캘린더에는 "대화방"이 없고 이미 구조화된 일정이라 AI 해석도 필요 없다. 캘린더를 붙이며 정한 선은
이렇다.

- **카탈로그는 `integration_providers.kind`로 갈려 공유한다.** 종류가 달라도 목록을 서버가 갖는
  이유는 같다. `kind`로 갈리는 목록에는 기본값을 준다 — 이미 배포된 앱이 파라미터 없이 부른다.
- **`IntegrationRoom`·구독·수신에는 끼우지 않는다.** 캘린더 상태는 `calendar_connections`(연결)와
  `calendar_event_links`(외부 일정 ↔ 우리 일정, 방향, 마지막으로 본 버전)가 따로 든다.
- **연결(`integration_connections`)이 없는 제공자가 있다.** 애플 로컬 캘린더는 기기가 읽어 서버가
  가질 토큰이 없다. `available=true`가 "연결 버튼"을 뜻하지 않는 첫 사례다.
- **서버가 직접 읽는 캘린더(네이버 예약, CalDAV)는 `calendar_connections`(reader=SERVER)에 둔다.**
  `integration_connections`에 넣으면 연동 수 상한과 연동 목록에 섞인다. 가져온 일정은 출처 `CALENDAR`,
  `read_only`이고 사용자 경로에서 고칠 수 없다(원본이 이긴다). 원본은 이음에 있고 출처 칸(source_*)은 메신저 전용이다.
- **다음 종류(메일 등)는 여전히 멈추고 논의한다.** 위 선은 캘린더에서 얻은 것이지 일반 규칙이 아니다.

연동은 일정 정보가 들어오는 경로 하나일 뿐이라는 것이 제품 경계다(`.agent/product.md`).

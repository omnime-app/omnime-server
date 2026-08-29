# Auth Rules

앱 클라이언트라 세션을 쓸 수 없다. 신원 확인부터 세션 유지까지의 규칙.

## 인증

stateless JWT다. 앱 클라이언트라 세션을 쓸 수 없다.

- 액세스 토큰은 HS256, 기본 TTL 30분. `iss`는 평문 `omnime`(StringOrURI)이다.
- `security.jwt.secret`이 비어 있으면 기동 시 임시 키를 만들고 경고한다. 개발 편의용이며
  운영에서는 `JWT_SECRET`을 반드시 설정한다.
- 에러/비동기 디스패치는 `permitAll`이다. 이걸 빼면 permitAll 엔드포인트의 5xx가 빈 401로 둔갑한다.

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

## 연동은 OIDC를 쓰지 않는다

로그인(Google/Apple/Kakao)은 OIDC이고 `OidcIdTokenVerifier`가 id_token을 검증한다. **연동은 아니다.**

Webex Integration의 스코프 카탈로그에는 `openid`/`email`/`profile`이 없다 — OIDC는 Webex 조직이 SSO를
붙일 때 쓰는 경로이고 서드파티 Integration에는 열려 있지 않다. 요청하면 `invalid_scope`로 거절당한다.
그래서 연동은 순수 OAuth 2.0으로 토큰만 받고, 계정은 제공자의 "내 정보" API(`account-url`)로 확인한다.

연동 제공자를 `SocialProvider` enum에 넣지 않는다. 넣으면 그 제공자로 우리 서비스에 **가입**할 수 있게
된다. 연동은 로그인 수단이 아니라 이미 로그인한 사용자가 붙이는 부가 자원이다.

## 연동 요청은 제공자 문서에 있는 파라미터만 보낸다

Webex authorize는 `response_type`·`client_id`·`redirect_uri`·`scope`·`state` 다섯 개만 규정하고 토큰
교환에도 `code_verifier`가 없다. 표준 관행이라는 이유로 PKCE를 얹었다가 걷어냈다. 값은 모두 퍼센트
인코딩한다 — `UriComponentsBuilder.encode()`는 query의 `:`와 `/`를 남기므로 직접 인코딩한다.

요청 스코프는 콘솔에 **등록된 목록과 정확히 같아야 한다.** 확실한 출처는 Integration 상세 페이지의
예제 Authorization URL이다. 카탈로그나 디스커버리로 추측하지 않는다.

## 연동은 사용자가 해제할 때만 지운다

갱신 실패·webhook 오류·제공자 장애 그 무엇으로도 연동 행을 지우지 않는다. 되살릴 수 없는 것은
사용자가 고른 대화방까지 함께 사라지기 때문이다. 토큰이 확정적으로 죽었으면(`invalid_grant`)
`NEEDS_RECONSENT`로 남기고, 재연결하면 같은 행을 갈아 끼운다.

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

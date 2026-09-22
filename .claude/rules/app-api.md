---
paths:
  - "app/api/**/*.java"
  - "app/api/src/main/resources/**/*.yml"
---

# app:api 규칙

`app:api`는 도메인과 인프라를 동시에 볼 수 있는 유일한 모듈이다.

- 모든 빈 조립은 `config/DomainConfig.java`에서 한다. 컨트롤러나 새 설정 클래스에 `@Bean`을 흩뿌리지
  않는다.
- 컨트롤러는 얇게 유지한다: 검증 → 유스케이스 호출 → 응답 매핑. 비즈니스 분기를 두지 않는다.
- **OpenAPI 애너테이션은 컨트롤러에 붙이지 않는다.** `controller/spec/<이름>ApiSpec` 인터페이스에
  모으고 컨트롤러가 그것을 구현한다. 구현체에 `io.swagger` import가 있으면 잘못된 것이다.
- 요청/응답 DTO는 컨트롤러 안의 중첩 `record`다 (`InterpretationController.Request`). 두 번째
  호출자가 생길 때만 별도 파일로 승격한다.
- 요청 본문은 `@Valid` + Jakarta 제약으로 검증한다.
- 경로는 버전 + 복수형 kebab-case다: `/v1/schedule-interpretations`.
- 엔드포인트를 추가·변경했으면 `scripts/export-openapi.sh`로 `api/openapi.json`과 `api/API.md`를
  갱신한다. 이 저장소의 API를 소비하는 클라이언트 개발이 이 파일들을 본다.
- 인증이 기본이다. 컨트롤러는 `@AuthenticationPrincipal Jwt`의 `sub`에서 사용자 id를 읽는다
  (`MeController` 참고). 공개 엔드포인트가 필요하면 `SecurityConfiguration`에 이유와 함께 추가한다.
- `application.yml`은 `spring.application.name`과 `spring.config.import`만 갖는다. 새 관심사는
  `resources/config/application-<concern>.yml` 파일 하나 + import 한 줄이다. 최상위 키를
  `application.yml`에 직접 추가하지 않는다.

## 목록과 상세는 다른 응답이다

**목록이 상세를 통째로 나르지 않는다.** 한 줄이 상세 전부를 실어 오면 두 가지가 한꺼번에 망가진다 —
열어 보지도 않을 원문과 사진을 페이지마다 보내게 되고, **상세를 목록 없이 여는 길이 사라진다.**
다른 화면에서 id 하나만 들고 그 상세로 들어가려 할 때 부를 API가 없다.

실제로 그렇게 됐다. 기록 목록(`GET /v1/interpretation-jobs`)이 출처·시각·원문·사진을 다 싣는 바람에
앱의 기록 상세는 목록 한 줄을 물려받아 그렸고, 제안 카드에서 같은 화면을 열었더니 **출처와 시각이
빈 채로** 떴다. 제안에는 요청 id뿐이고 그 id로 요청 한 건을 가져올 길이 없었다.

- 목록은 `<X>SummaryResponse`, 상세는 `<X>Response`. `ScheduleController`가 본보기다 —
  요약 21칸, 상세 30칸이고 메모·출처·원문·사진·하위 작업은 상세에만 있다.
- **목록이 있는 자원에는 상세도 둔다.** 지금 앱이 목록만 쓰더라도 마찬가지다. 그 자원을 가리키는
  id가 다른 응답에 실려 나가는 순간(`requestId` 같은 것) 상세가 필요해진다.
- `GET /{id}`가 이미 다른 뜻으로 쓰이고 있으면 그 계약을 바꾸지 말고 상세를 따로 낸다.
  `GET /v1/interpretation-jobs/{id}`는 업로드 폴링용이라 상태 넷만 준다 — 여기에 목록 칸을 얹으면
  폴링 한 번마다 개수 세기가 딸려 붙는다.
- **칸을 빼는 것은 깨는 변경이다.** 이미 나간 앱이 목록에서 읽던 칸은 그대로 두고, 상세를 새로
  더한다. 목록을 홀쭉하게 만드는 것은 그 칸을 읽던 버전이 다 사라진 뒤의 일이다.

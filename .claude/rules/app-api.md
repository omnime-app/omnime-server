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

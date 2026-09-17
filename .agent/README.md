# Omnime Server Agent Context

이 디렉터리는 AI coding agent가 Omnime 서버의 제품 의도와 아키텍처를 유지하도록 하는 프로젝트 컨텍스트다.

작업 전 다음 문서를 순서대로 읽는다.
1. `product.md`, `current-state.md`
2. `architecture.md`
3. `domain-rules.md`, `interpretation-rules.md`, `target-resolution.md`, `interpretation-jobs.md`, `auth-rules.md`
4. `coding-conventions.md`
5. `commit-conventions.md` — 커밋할 때
6. `harness.md` — 규칙 자체를 고칠 때

핵심 원칙:
- Spring Boot 3.5 / Java 21 / Gradle 멀티모듈.
- 예외는 클래스명·메시지·로그를 전부 영어로 쓴다.
- Ports & Adapters 의존 방향을 지킨다. `domain`은 `infrastructure`를 절대 알지 못한다.
- `app:api`가 유일한 composition root다.
- 도메인은 provider DTO가 아니라 `AiRequest` 계약만 본다. 새 모달리티는 그 계약을 확장한다.
- OpenRouter가 primary고 OpenAI는 가용성 탈출구다. 폴백은 좁게 유지한다.
- 스키마는 Flyway 마이그레이션만이 바꾼다. Hibernate가 테이블을 만들지 않는다.
- 이 저장소만 관리한다. 클라이언트 `omnime-ios`는 읽지도 고치지도 않는다.
- 에이전트가 읽는 문서는 100줄을 넘기지 않는다. 넘으면 늘리지 말고 쪼갠다 (`harness.md`).
- `secret/`·`.env`의 실제 값은 어디에도 노출하지 않는다 — 터미널 출력, 대화, 커밋, PR·이슈, 로그, 문서·테스트 예시
  모두. 값이 맞는지 확인해야 하면 값을 출력하지 않고 일치 여부만 본다. 문서·스크립트에는 가짜 값을 쓴다.
  근거: 한 번 출력된 값은 대화 기록·CI 로그에 남아 지울 수 없고, 그때는 키를 교체하는 수밖에 없다.

---
paths:
  - "**/src/test/**/*.java"
---

# 테스트 규칙

- JUnit 5 + AssertJ를 쓴다.
- **인메모리 대역은 그 포트를 가진 도메인 모듈의 `src/testFixtures`에 둔다.** 다른 모듈은
  `testImplementation testFixtures(project(':domain:<x>'))`로 가져다 쓴다. 의존 방향이 그대로 유지되는
  유일한 길이다 — `support:test`가 도메인 타입을 들면 도메인 자기 테스트가 그것을 쓸 수 없다.
- 한 모듈 안에서만 되풀이되는 대역은 그 모듈 `src/test`에 파일 하나로 뽑는다. 쓰는 곳이 하나뿐이면
  그 테스트 안에 둔다 — 쓰는 데가 둘 이상이 되었을 때 옮긴다.
- 픽스처는 기본값을 들고 테스트가 신경 쓰는 것만 말하게 한다. 열여덟 칸짜리 생성자를 테스트마다
  다시 쓰지 않는다.
- 테스트 메서드 이름은 검증하는 행동을 서술한다: `fallsBackOnlyWhenPrimaryFailureIsRetryable()`.
  given/when/then은 주석이 아니라 빈 줄로 구분한다.
- 포트는 목 프레임워크보다 람다나 작은 인라인 구현으로 대체한다. 이 저장소의 포트는 대부분 단일
  메서드라 람다 한 줄로 끝난다.
- 네트워크를 타는 테스트를 만들지 않는다. Postgres가 필요하면 Testcontainers를 쓰고 Docker가 떠 있어야
  한다(`docker compose up -d`). Docker가 없어서 실패한 것은 코드 실패로 보고하지 않는다.
- 규칙을 바꾸는 변경(폴백 조건, 검증, 매핑)에는 그 규칙을 고정하는 테스트가 함께 온다.

```bash
./gradlew :infrastructure:ai:test --tests FallbackAiGatewayTest
```

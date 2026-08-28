---
paths:
  - "**/src/test/**/*.java"
---

# 테스트 규칙

- JUnit 5 + AssertJ를 쓴다. 공용 픽스처와 Testcontainers 설정은 `support:test`에서 가져온다.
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

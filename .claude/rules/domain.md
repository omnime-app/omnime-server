---
paths:
  - "domain/**/*.java"
  - "domain/*/build.gradle"
---

# 도메인 모듈 규칙

- `com.jaeychoi.omnime.infrastructure.*`를 import하지 않고 `project(':infrastructure:…')`를 추가하지
  않는다. 바깥 기능이 필요하면 **여기에 포트를 선언**하고 인프라가 구현하게 한다.
- Spring은 `compileOnly 'org.springframework:spring-context'`까지만 허용한다. Spring Boot 타입과
  컨테이너가 필요한 애너테이션을 쓰지 않는다.
- 도메인 모듈끼리 의존하지 않는다. 두 도메인을 엮는 일은 `app:api`가 한다.
- 포트 이름은 역할 명사다: `AiGateway`, `ScheduleRepository`. `I` 접두사와 `Impl` 접미사를 쓰지 않는다.
- 모델은 `record`이고 생성 규칙은 정적 팩터리(`Schedule.create(...)`)에 둔다.
- 예외는 `support:common`의 `DomainException` 또는 그 하위 타입으로 던진다. 프레임워크/provider 예외를
  도메인 밖으로 흘리지 않는다.

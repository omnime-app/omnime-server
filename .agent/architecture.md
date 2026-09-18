# Architecture

## 모듈 의존 방향

```text
app:api  ──>  domain:*   그리고   infrastructure:*
infrastructure:*  ──>  domain:*
domain:*  ──X──>  infrastructure:*     금지
```

`app:api`가 유일한 composition root다. 하위가 상위를 참조하지 않는다.

## 책임

- `app:api`: 조립(`DomainConfig`), HTTP 경계, 설정 로딩
- `domain:*`: 모델, 유스케이스, **포트**(`AiGateway`, `ScheduleRepository`)
- `infrastructure:*`: 포트 구현, 외부 SDK/DTO, provider JSON, JPA 엔티티
- `support:*`: 모듈 공용 원시 타입(`DomainException`), 테스트 픽스처

도메인이 바깥 기능을 필요로 하면 인프라를 참조하는 게 아니라 **도메인에 포트를 추가**한다.
도메인 모듈끼리도 서로 의존하지 않는다. 엮는 일은 `app:api`가 한다.

## AI 가용성 전략

```text
ScheduleInterpretationService -> AiGateway -> FallbackAiGateway -> [OpenRouter | OpenAI]
```

OpenRouter는 내부적으로 provider 라우팅/페일오버를 한다. 직접 붙인 OpenAI 어댑터는 두 번째 라우팅
시스템이 아니라 **OpenRouter 장애용 애플리케이션 레벨 탈출구**다.

## 멀티모달 경계

도메인은 `AiRequest(system, text, imageUrls)`만 본다. 문서는 아직 없다 — 넣을 때 이 record를 확장한다.
음성은 기기에서 받아쓴 글이라 이 경계를 넘지 않는다(출처 `voice`, 입력은 `text`).
provider JSON은 `infrastructure:ai` 밖으로 나가지 않는다.

## 영속성

PostgreSQL이 system of record다. Flyway가 스키마를 소유하고 `ddl-auto`는 `validate`다.
JPA 엔티티는 `infrastructure:persistence` 안에만 존재하며 도메인 record를 엔티티로 재사용하지 않는다.

`pgvector`는 의미 기반 일정 검색을 실제로 구현할 때 도입한다. 임베딩 수명주기는 `schedules`와
분리해서 재임베딩/버전 변경이 일정 애그리게이트를 건드리지 않게 한다.

# AGENTS.md

이 저장소에서 작업하는 AI coding agent를 위한 지침이다. Claude Code는 `CLAUDE.md`를 통해 이 파일을 읽는다.

**이 저장소만 관리한다.** 클라이언트 `omnime-ios`는 별도로 관리되므로 읽지도 고치지도 않는다.
API 계약을 확인할 일이 있으면 추측하지 말고 사용자에게 묻는다.

## 제품/도메인 컨텍스트는 `.agent/`에 있다

아래 순서로 먼저 읽는다. 이 파일은 그 내용을 반복하지 않는다.

@.agent/README.md

- `.agent/product.md` — 서버의 역할, 확정 일정과 AI 제안의 분리
- `.agent/architecture.md` — 모듈 의존 방향, AI 가용성 전략, 멀티모달 경계
- `.agent/domain-rules.md` — 폴백 정책 표, 해석 결과 계약
- `.agent/coding-conventions.md` — 코딩 규칙 11개
- `.agent/commit-conventions.md` — 커밋 / 브랜치 / PR 규칙
- `.agent/harness.md` — 규칙을 어디서 강제하고 어떻게 개선하는지

## 빌드

```bash
docker compose up -d                                  # 영속성을 건드리면 필수
./gradlew build                                       # compile + test + spotlessCheck
./gradlew spotlessApply                               # 커밋 전 항상. 손으로 포맷하지 않는다
./gradlew :app:api:bootRun
./gradlew :infrastructure:ai:test --tests FallbackAiGatewayTest
scripts/check-architecture.sh                         # 의존 규칙 + 설정 레이아웃
scripts/check-docs.sh                                 # 에이전트 문서 100줄 제한
```

Spotless(palantir)가 `build`에 포함되어 있어 **포맷이 어긋나면 빌드가 깨진다.** 편집하면 hook이
해당 모듈에 자동으로 `spotlessApply`를 건다.

`/verify`로 아키텍처 검사 → 포맷 → 빌드 → 테스트를 한 번에 돌릴 수 있다.

## 모듈과 의존 규칙

```text
app:api  ──>  domain:*   그리고   infrastructure:*
infrastructure:*  ──>  domain:*
domain:*  ──X──>  infrastructure:*     금지
```

`app:api`가 유일한 composition root다. 도메인은 모델·유스케이스·**포트**만 갖고, 인프라가 그 포트를
구현하며, 조립은 `app/api/src/main/java/com/jaeychoi/omnime/app/api/config/DomainConfig.java`
한 곳에서만 한다.

도메인 변경에 인프라가 필요해 보이면 **도메인에 포트를 추가**한다. 코드를 쓰기 전에 확인한다, 쓰고 나서가
아니라. 이 저장소에서 가장 자주 놓치는 지점이다.

## 네이밍 (실제 코드 기준)

| 대상 | 규칙 | 예시 |
|---|---|---|
| 포트 | 역할 명사, `I` 접두사 없음 | `AiGateway`, `ScheduleRepository` |
| 포트 구현 | `<특성><포트명>`, package-private `final` | `FallbackAiGateway` |
| 유스케이스 | `<대상><행위>Service` | `ScheduleInterpretationService` |
| 인프라 설정 | `*Configuration` | `AiConfiguration` |
| 앱 조립 | `*Config` | `DomainConfig` |
| 설정 프로퍼티 | `*Properties` record | `AiProperties` |
| 예외 | 처리 방식이 이름에 드러남 | `RetryableAiException` |
| 도메인 모델 | `record` + 정적 팩터리 | `Schedule.create(...)` |

약어를 쓰지 않는다(`req`, `svc`, `cfg`). `id`, `url`, `ai`는 예외다. boolean은 술어로 읽히게
쓴다: `fallbackEnabled`.

## 설정과 스키마

`app/api/src/main/resources/application.yml`은 `spring.application.name`과 `spring.config.import`만
갖는다. 새 관심사는 `resources/config/application-<concern>.yml` 파일 하나 + import 한 줄이다.

스키마는 Flyway가 소유하고 `ddl-auto`는 `validate`다. 변경은
`infrastructure/persistence/src/main/resources/db/migration/`에 `V<n>__*.sql`을 **추가**하는 것뿐이고,
이미 적용된 파일은 수정하지 않는다.

비밀값은 환경변수로 받는다. 새 키는 `.env.example`에 등록한다.

## 하네스

컨벤션은 3계층(기계 강제 / 적시 주입 / 상시 문맥)으로 나뉘고, 에이전트 문서는 100줄을 넘지 않는다.
반복된 실수와 사용자 교정은 그때그때 규칙에 반영한다. 상세와 개선 절차는 `.agent/harness.md`.

경로별 규칙은 `.claude/rules/*.md`에 있고 `paths:` 스코프로 자동 주입된다. Claude Code 외의
에이전트를 쓴다면 편집 대상에 해당하는 파일을 직접 읽는다.

## 현재 상태에서 알아둘 것

- 구현된 엔드포인트는 `POST /v1/schedule-interpretations` 하나다. 나머지는 골격이다.
- 인증은 stateless JWT다. 세션을 쓰지 않으므로 `SessionCreationPolicy.STATELESS`를 되돌리지 않는다.
  소셜 로그인(Google/Apple/Kakao id_token)과 Redis 리프레시 회전까지 구현돼 있다.
- **예외 메시지는 영어로 쓴다.** 이 저장소의 예외는 클래스명·메시지·관련 로그를 전부 영어로 관리한다.
- `/v1/auth/**`와 `/actuator/health`만 열려 있다. 새 엔드포인트는 기본이 인증 필요이므로
  `permitAll`을 추가할 때는 이유를 함께 적는다.
- `infrastructure:storage`는 `README.java` 자리표시자뿐이다. **의도된 로드맵 자리표시자**이므로
  같은 역할을 새로 만들지 말고 이것을 채운다.
- S3 presigned upload, pgvector, Kafka, 별도 AI worker는 의도적으로 미룬 것이다. 유스케이스가
  생기기 전에 미리 추가하지 않는다.
- 국소적 변경을 넘어서는 작업은 먼저 접근 방식을 제안한다. 어떤 모듈을 건드리는지, 의존 규칙이
  유지되는지 밝힌다.

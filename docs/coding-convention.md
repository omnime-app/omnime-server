# 코딩 컨벤션

Omnime 서버(Spring Boot 3.5 / Java 21 멀티모듈)의 코드 작성 규칙이다.
설명이 필요 없는 부분은 Spotless가 강제하고, 나머지는 이 문서가 기준이다.

## 0. 원칙

1. **경계가 우선이다.** 어디에 두는가(모듈/패키지)가 어떻게 쓰는가보다 중요하다.
2. **도구가 강제할 수 있는 건 사람이 논쟁하지 않는다.** 포맷은 `spotlessApply`가 정한다.
3. **미래를 위해 미리 만들지 않는다.** 인터페이스·추상화는 두 번째 구현이 생길 때 도입한다.

## 1. 포맷팅

Spotless(palantir-java-format 2.50.0)가 유일한 기준이며 `build`에 `spotlessCheck`가 포함되어 있다.
포맷 어긋남은 빌드 실패다.

```bash
./gradlew spotlessApply    # 커밋 전 항상
```

- 들여쓰기, 줄바꿈, 줄 길이는 손으로 고치지 않는다. 포맷터 결과를 그대로 둔다.
- import 순서는 `java` → `javax` → `jakarta` → `org` → `com` → 기타 (root `build.gradle`에 정의).
- 와일드카드 import 금지, 사용하지 않는 import는 자동 제거된다.
- 파일 끝 개행, 후행 공백 제거는 자동 적용된다.

포맷터를 우회하고 싶은 코드가 생겼다면 대개 그 코드가 너무 길다는 신호다.

## 2. 모듈과 패키지 배치

패키지는 항상 `com.jaeychoi.omnime.<모듈 경로>` 를 그대로 따른다.

| 모듈 | 기본 패키지 | 여기에 두는 것 |
| --- | --- | --- |
| `app:api` | `...app.api` | 컨트롤러, 조립(`config`), 애플리케이션 진입점 |
| `domain:*` | `...domain.<name>` | 모델, 유스케이스, **포트** |
| `infrastructure:*` | `...infrastructure.<name>` | 포트 구현, 외부 SDK/DTO, 스프링 설정 |
| `support:*` | `...support.<name>` | 모듈 간 공유 원시 타입, 테스트 픽스처 |

### 의존 규칙 (강제)

```text
app:api          ──>  domain:*, infrastructure:*
infrastructure:* ──>  domain:*
domain:*         ──X──>  infrastructure:*
```

- `domain/**` 클래스는 `com.jaeychoi.omnime.infrastructure.*` 를 **절대 import 하지 않는다.**
  (`.claude/hooks/check-domain-boundary.sh` 가 검사한다.)
- 도메인이 외부 기능을 필요로 하면 인프라를 참조하는 게 아니라 **도메인에 포트를 추가**한다.
- 도메인 모듈은 스프링에 의존하지 않는다. 필요한 경우에도 `compileOnly 'org.springframework:spring-context'` 까지만 허용한다.
- 도메인 모듈끼리는 서로 의존하지 않는다. 두 도메인을 엮는 일은 `app:api`에서 한다.
- 빈 조립은 `app/api/.../config/DomainConfig.java` 한 곳에서만 한다.

새 코드를 쓰기 전에 이 표를 먼저 확인한다. 다 쓰고 나서 옮기는 건 이미 늦다.

## 3. 네이밍

| 대상 | 규칙 | 예 |
| --- | --- | --- |
| 포트(도메인 인터페이스) | 역할 명사, 접두사 `I` 금지 | `AiGateway`, `ScheduleRepository` |
| 포트 구현 | `<구현 특성><포트명>` | `FallbackAiGateway`, `JpaScheduleRepository` |
| 유스케이스 | `<대상><행위>Service` | `ScheduleInterpretationService` |
| 값 객체 / 응답 | 명사 그대로 | `Schedule`, `ScheduleDraft`, `AiRequest` |
| 스프링 설정 클래스 | 인프라는 `*Configuration`, 앱 조립은 `*Config` | `AiConfiguration`, `DomainConfig` |
| 설정 프로퍼티 | `*Properties` (record) | `AiProperties` |
| 예외 | `*Exception`, 이름으로 처리 방식이 드러나게 | `RetryableAiException` |
| 상수 | `UPPER_SNAKE_CASE` `private static final` | `SYSTEM_PROMPT` |
| 로거 | 항상 `log` | `private static final Logger log` |

- 축약어는 쓰지 않는다(`req`, `svc`, `cfg` 금지). 단, 널리 통용되는 `id`, `url`, `ai`는 허용한다.
- boolean 필드/메서드는 `is-`, `has-`, `can-`, `-Enabled` 로 시작하거나 끝낸다: `fallbackEnabled`.
- REST 경로는 복수 명사 + 케밥 케이스: `/v1/schedule-interpretations`.

## 4. 클래스 설계

- **불변 데이터는 `record`.** 도메인 모델, DTO, 설정 프로퍼티는 기본이 record다.
- 생성 규칙이 있으면 record 안에 정적 팩터리를 둔다(`Schedule.create(...)`). 공개 생성자에 로직을 넣지 않는다.
- **의존성은 생성자 주입만.** 필드 주입, `@Autowired`, 세터 주입은 쓰지 않는다. 필드는 `private final`.
- Lombok은 쓰지 않는다. record와 Java 21 문법으로 충분하다.
- **인프라 구현체는 package-private + `final`.** 외부에는 도메인 포트 타입만 노출하고, 조립은 같은 패키지의 `*Configuration`이 한다.
- 상태 분기가 있는 열거는 `enum`으로 (`ScheduleStatus`, `AssetType`). 문자열 상수로 대체하지 않는다.
- 유틸 클래스는 만들지 않는다. 동작은 그 동작이 속한 타입에 둔다.

## 5. 예외와 실패 처리

- 도메인 규칙 위반은 `support:common`의 `DomainException` 계층을 쓴다.
- **원인 예외는 반드시 보존한다.** `throw new XException(message, cause)` — 삼키지 않는다.
- `catch (Exception e)` 는 금지다. 잡을 예외를 명시한다.
- AI 폴백은 `RetryableAiException`(타임아웃, 커넥션 실패, HTTP 408/409/429/5xx)에서만 일어난다.
  인증·인가·잘못된 요청 오류는 그대로 전파한다. 이 catch 범위를 넓히지 않는다.
- 예외 메시지는 영어 한 문장으로, 무엇이 실패했는지 쓴다. 프롬프트 원문·API 키·사용자 개인정보는 넣지 않는다.

## 6. 로깅

```java
private static final Logger log = LoggerFactory.getLogger(FallbackAiGateway.class);

log.warn("Primary AI provider failed; falling back to secondary provider: {}", failure.getMessage());
```

- SLF4J만 사용한다. `System.out`, `printStackTrace()` 금지.
- 문자열 연결 대신 `{}` 플레이스홀더를 쓴다.
- 레벨: `error`(사람이 조치 필요) / `warn`(자동 복구된 이상) / `info`(경계에서 일어난 사건) / `debug`(개발용).
- **AI 프롬프트 전문, 응답 전문, 사용자 입력, 자격 증명은 로그에 남기지 않는다.**

## 7. null 처리

- 공개 메서드는 `null`을 반환하지 않는다. 없음은 `Optional`, 비어 있음은 `List.of()`.
- 컬렉션 파라미터가 비어 있을 수 있으면 경계(컨트롤러)에서 빈 리스트로 정규화한다.
- `Optional`은 반환 타입에만 쓴다. 필드나 파라미터에는 쓰지 않는다.

## 8. 설정

- `application.yml`에는 `spring.application.name`과 `spring.config.import` 목록만 둔다.
- 관심사가 늘면 `resources/config/application-<concern>.yml` 파일을 새로 만들고 import 한 줄을 추가한다.
  `application.yml`을 키우지 않는다.
- 비밀값은 yml에 하드코딩하지 않는다. 환경변수 치환(`${DB_PASSWORD}`)만 쓰고 `.env.example`에 키를 등록한다.
- 프로퍼티 바인딩은 `@ConfigurationProperties` record로 하고 `spring-boot-configuration-processor`를 붙인다.

## 9. 영속성

- 스키마 변경은 `infrastructure/persistence/src/main/resources/db/migration/V<n>__<snake_case>.sql` 파일 추가로만 한다.
- **적용된 마이그레이션은 절대 수정하지 않는다.** 되돌릴 일이 생기면 새 버전을 올린다.
- `ddl-auto: validate` 를 유지한다. Hibernate가 테이블을 만들게 하지 않는다.
- JPA 엔티티는 `infrastructure:persistence` 안에만 존재한다. 도메인 모델을 엔티티로 재사용하지 않고, 어댑터에서 매핑한다.

## 10. API 계층

- 컨트롤러는 얇게: 검증 → 유스케이스 호출 → 응답 매핑. 비즈니스 분기를 두지 않는다.
- 요청/응답 DTO는 컨트롤러 안의 중첩 `record`로 둔다. 재사용이 필요해지면 그때 꺼낸다.
- 요청 본문에는 `@Valid` + Jakarta 검증 애너테이션을 붙인다.
- 버전 접두사 `/v1`을 유지한다.

## 11. 테스트

- JUnit 5 + AssertJ. 공용 픽스처와 Testcontainers 설정은 `support:test`에서 가져온다.
- 테스트 클래스는 `<대상>Test`, 테스트 메서드 이름은 **검증하는 행동을 서술하는 camelCase 문장**으로 쓴다.
  `fallsBackOnlyWhenPrimaryFailureIsRetryable()` 처럼.
- given / when / then은 빈 줄로 구분한다. 주석으로 표시하지 않는다.
- **포트 스텁은 목 프레임워크 대신 람다나 작은 가짜 구현을 우선한다.** 포트가 함수형 인터페이스면 람다 한 줄로 끝난다.
- 단정은 AssertJ `assertThat`으로 통일한다.
- 외부 네트워크를 타는 테스트는 만들지 않는다. DB가 필요하면 Testcontainers를 쓴다.
- 규칙(예: AI 폴백 조건)을 바꾸는 변경에는 그 규칙을 고정하는 테스트가 함께 온다.

## 12. 주석

- 무엇을 하는지는 코드가 말하게 하고, 주석은 **왜**를 남긴다.
- 자명한 주석과 주석 처리된 코드는 남기지 않는다.
- 미완은 `// TODO: <무엇을, 어떤 조건에서>` 형식으로 쓴다. 예: 현재 시큐리티 체인의
  `/v1/schedule-interpretations/**` 허용은 인증 도입 시점에 제거될 TODO다.
- Javadoc은 공개 포트 중 계약이 자명하지 않은 경우에만 쓴다.

## 13. 커밋 전 체크리스트

```bash
./gradlew spotlessApply
./gradlew build
```

- [ ] `domain/**` 에서 `infrastructure` import가 없다
- [ ] 새 빈 조립이 `DomainConfig` 에만 있다
- [ ] 새 설정 키가 `resources/config/` 아래 파일 + `.env.example` 에 있다
- [ ] 스키마 변경이 새 `V<n>__*.sql` 로 들어갔다
- [ ] 바뀐 규칙을 고정하는 테스트가 있다
- [ ] 비밀값·프롬프트 원문이 로그나 커밋에 없다

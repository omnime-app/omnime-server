# Coding Conventions

- Java 21 문법을 우선한다. 불변 데이터는 `record`.
- 포맷은 Spotless(palantir)가 소유한다. 손으로 맞추지 않는다.
- Lombok은 `@Slf4j`와 `@RequiredArgsConstructor`만 쓴다. `@Data`·`@Builder`·`@Getter`는 record로 대체된다.
- 생성자 주입만 쓴다. 필드는 `private final`이고 `@Autowired`를 쓰지 않는다.
- 생성자는 `@RequiredArgsConstructor`로 만든다. 필드만 대입하는 생성자를 손으로 쓰지 않는다.
  검증이나 변환이 들어가는 생성자, JPA 엔티티의 매핑 생성자는 예외다.
- 도메인 모듈은 Spring을 `compileOnly spring-context`까지만 안다.
- 포트 구현은 package-private `final`로 두고 `*Configuration`이 도메인 포트 타입으로만 노출한다.
- 예외는 원인을 보존해서 올린다. `catch (Exception)`을 쓰지 않는다.
- **예외 메시지는 영어로 쓴다.** 클래스명·메시지·로그 모두. 한국어를 쓰지 않는다.
- 공개 메서드는 `null`을 반환하지 않는다. 없음은 `Optional`, 비어 있음은 빈 컬렉션.
- 프롬프트 원문·모델 응답·사용자 입력·자격 증명을 로그에 남기지 않는다.
- 유틸 클래스를 만들지 않는다. 동작은 데이터를 가진 타입에 둔다.
- 새로 만드는 엔티티의 id는 `UuidV7.generate()`를 쓴다. `UUID.randomUUID()`(v4)는 무작위라 인덱스를
  조각낸다. 정렬 기준은 **생성 시각**이지 도메인 시각이 아니므로 목록 정렬에 id를 쓰지 않는다.
- 빈 모듈을 미리 만들지 않는다. 실제 역할이 생길 때 추가한다.

## 패키지 배치

- **한 패키지에 파일이 20개를 넘으면 쪼갠다. 20개 이하면 평평하게 둔다.** 20개는 한 화면에서 훑을 수
  있는 한계다. 넘지도 않았는데 미리 나누면 폴더만 늘고 찾기는 나빠진다.
- **깊이는 `domain`/`infrastructure`를 최상위로 봤을 때 최대 3단이다.** `domain/user/auth/model`,
  `infrastructure/persistence/user`가 그 예다.
- 쪼개는 축은 그 패키지가 실제로 가진 축이다. 도메인은 관심사(`user/auth`, `integration/room`)가
  우선이고 관심사가 하나뿐일 때 역할(`model` `port` `usecase` `exception`)로 나눈다. 인프라는 항상
  관심사다 — `entity/` `repository/` 같은 역할 폴더는 한 애그리게이트의 어댑터를 흩어 놓아
  package-private을 깨뜨린다. 인프라 관심사 이름은 그 어댑터가 구현하는 도메인 모듈을 따른다.
- 관심사 패키지마다 그 패키지의 빈만 배선하는 `@Configuration`을 하나 둔다
  (`UserPersistenceConfiguration`). 루트에서 전부 배선하면 어댑터를 전부 `public`으로 열어야 한다.
  `@EntityScan`/`@EnableJpaRepositories`는 하위 패키지까지 훑으므로 스캔 선언만 루트에 남긴다.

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

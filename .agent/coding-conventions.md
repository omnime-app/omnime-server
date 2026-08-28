# Coding Conventions

- Java 21 문법을 우선한다. 불변 데이터는 `record`.
- 포맷은 Spotless(palantir)가 소유한다. 손으로 맞추지 않는다.
- 로깅은 `@Slf4j`를 쓴다. `LoggerFactory.getLogger(...)`를 손으로 선언하지 않는다.
- 그 외 Lombok 애너테이션(`@Data`, `@Builder`, `@Getter` 등)은 쓰지 않는다. record와 생성자 주입으로 충분하다.
- 생성자 주입만 쓴다. 필드는 `private final`이고 `@Autowired`를 쓰지 않는다.
- 도메인 모듈은 Spring을 `compileOnly spring-context`까지만 안다.
- 포트 구현은 package-private `final`로 두고 `*Configuration`이 도메인 포트 타입으로만 노출한다.
- 예외는 원인을 보존해서 올린다. `catch (Exception)`을 쓰지 않는다.
- **예외 메시지는 영어로 쓴다.** 클래스명·메시지·로그 모두. 한국어를 쓰지 않는다.
- 공개 메서드는 `null`을 반환하지 않는다. 없음은 `Optional`, 비어 있음은 빈 컬렉션.
- 프롬프트 원문·모델 응답·사용자 입력·자격 증명을 로그에 남기지 않는다.
- 유틸 클래스를 만들지 않는다. 동작은 데이터를 가진 타입에 둔다.
- 빈 모듈을 미리 만들지 않는다. 실제 역할이 생길 때 추가한다.

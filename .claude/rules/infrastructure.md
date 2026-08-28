---
paths:
  - "infrastructure/**/*.java"
  - "infrastructure/*/build.gradle"
---

# 인프라 모듈 규칙

- 포트 구현은 package-private `final`이다. 같은 패키지의 `*Configuration`이 **도메인 포트 타입으로만**
  노출한다 (`AiConfiguration` 참고). 구현 타입을 다른 모듈이 보게 하지 않는다.
- provider DTO, JSON 스키마, SDK 타입, JPA 엔티티는 이 모듈 안에서 끝난다. 경계에서 도메인 모델로
  매핑하고, 도메인 record를 JPA 엔티티로 재사용하지 않는다.
- AI 폴백은 `RetryableAiException`에서만 일어난다 — 타임아웃, 커넥션 실패, HTTP 408/409/429/5xx.
  인증·인가·잘못된 요청은 그대로 전파한다. `catch (Exception)`으로 넓히지 않는다.
- 도메인 계약은 `AiRequest(system, text, imageUrls)`다. 새 모달리티는 이 record를 확장한다.
- 프록시가 필요한 애너테이션(`@Transactional`, `@Cacheable`)은 `final` 클래스에 붙지 않는다.
  포트 구현은 `final`을 유지하고 `TransactionTemplate` 같은 명시적 API를 쓴다. 캐시처럼 애너테이션이
  꼭 필요하면 그 클래스만 non-final `public`으로 분리한다.
- 설정 바인딩은 `@ConfigurationProperties` record + `spring-boot-configuration-processor`.
  비밀값은 환경변수로 받고 새 키는 `.env.example`에 등록한다.

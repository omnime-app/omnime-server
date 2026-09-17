# Current State

지금 저장소의 상태에서 알아둘 것. `AGENTS.md`에서 옮겨 왔다.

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

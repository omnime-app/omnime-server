# AGENTS.md

이 저장소에서 작업하는 AI coding agent를 위한 지침이다. Claude Code는 `CLAUDE.md`를 통해 이 파일을 읽는다.

**이 저장소만 관리한다.** 클라이언트 `omnime-ios`는 별도로 관리되므로 읽지도 고치지도 않는다.
API 계약을 확인할 일이 있으면 추측하지 말고 사용자에게 묻는다.

## 제품/도메인 컨텍스트는 `.agent/`에 있다

아래 순서로 먼저 읽는다. 이 파일은 그 내용을 반복하지 않는다.

@.agent/README.md

- `.agent/product.md` — 서버의 역할, 확정 일정과 AI 제안의 분리
- `.agent/architecture.md` — 모듈 의존 방향, AI 가용성 전략, 멀티모달 경계
- `.agent/domain-rules.md` — 일정·카테고리·닉네임 규칙
- `.agent/interpretation-rules.md` — 폴백 정책 표, 해석 결과 계약, 초안과 지시문
- `.agent/target-resolution.md` — 변경·취소가 가리키는 일정 찾기
- `.agent/interpretation-jobs.md` — 해석 잡의 시간 제한, 실패 알림, 재시도
- `.agent/auth-rules.md` — 인증, 소셜 로그인, 리프레시 토큰
- `.agent/coding-conventions.md` — 코딩 규칙과 네이밍 표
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
scripts/check-migrations.sh                           # 마이그레이션 위치 + 이름
scripts/check-docs.sh                                 # 에이전트 문서 100줄 제한
scripts/export-openapi.sh                             # API 스펙 재생성 (엔드포인트를 바꾸면 실행)
```

**API 스펙**: `api/API.md`(엔드포인트 요약, 먼저 읽는다)와 `api/openapi.json`(전체 스펙).
둘 다 생성물이므로 손으로 고치지 않는다. 엔드포인트를 추가·변경했으면
`scripts/export-openapi.sh`를 돌려 갱신한다.

Spotless(palantir)가 `build`에 포함되어 있어 **포맷이 어긋나면 빌드가 깨진다.** 편집하면 hook이
해당 모듈에 자동으로 `spotlessApply`를 건다.

`/verify`로 아키텍처 검사 → 포맷 → 빌드 → 테스트를 한 번에 돌릴 수 있다.

## 실제 AI 서비스 호출은 매번 허락을 받는다

**프로덕션 코드가 부르는 것과 별개로, 에이전트가 확인·시험·측정을 위해 OpenRouter·OpenAI 등 실제 AI
서비스를 호출하는 것은 언제나 사전 허락 대상이다.** 임베딩 서비스도 마찬가지다.

호출 한 번은 돈이고, 확인 목적의 호출은 대개 반복된다 — 문턱 하나를 재려고 같은 시험지를 열 번 돌리는
것이 자연스러운 일이라 비용이 조용히 불어난다. 무엇을 확인하려는지와 몇 번 부를지를 먼저 말하고
허락을 받는다.

기본은 부르지 않고 되는 방법이다. 지시문 토큰은 `tiktoken`(`o200k_base`)으로 로컬에서 세고,
파싱·판정·점수는 고정 응답과 가짜 게이트웨이로 시험한다 — 이 저장소의 테스트는 전부 그렇게 되어 있다.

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

## 설정과 스키마

값의 자리는 셋이다: 기본값 `config/application-<concern>.yml`, 환경 차이
`application-{local,dev,prod}.yml`, 비밀·인스턴스 주소는 환경변수. 상세는
`.claude/rules/config-profiles.md`.

스키마는 Flyway가 소유하고 `ddl-auto`는 `validate`다. 변경은
`infrastructure/persistence/src/main/resources/db/migration/2026/`에
`V<YYYYMMDD>_<HHMM>__*.sql`을 **추가**하는 것뿐이다. 같은 디렉터리의 `legacy/`(V1~V38)는 봉인이고,
이미 적용된 파일은 이름도 내용도 바꾸지 않는다. 상세는 `.claude/rules/migrations.md`.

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

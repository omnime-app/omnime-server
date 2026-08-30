---
name: verify
description: Omnime 서버 변경사항을 검증한다. 아키텍처 규칙 → 포맷 → 빌드 → 테스트를 순서대로 실행하고 실패 지점을 보고한다. 여러 모듈에 걸친 변경 뒤나 커밋·리뷰 전에 실행한다.
---

Omnime 서버 저장소의 변경사항을 검증한다. 아래를 **순서대로** 실행한다. 첫 실패에서 멈추지 말고 전부
돌린 뒤 정리해서 보고한다.

## 1. 아키텍처 규칙

```bash
scripts/check-architecture.sh
```

`domain -> infrastructure` 의존, 도메인 모듈의 Spring Boot 누수, `application.yml`에 직접 추가된
최상위 키를 한 번에 검사한다. 위반이 나오면 `file:line`을 보고하고, 해결책은 항상 **도메인에 포트를
추가하고 인프라가 구현하는 것**으로 제시한다 — 의존 규칙을 완화하는 방향이 아니다.

## 2. 마이그레이션 위치와 이름

```bash
scripts/check-migrations.sh
```

새 마이그레이션은 `db/migration/2026/`에 `V<YYYYMMDD>_<HHMM>__*.sql`로만 들어간다. `legacy/`는
봉인이라 이름도 내용도 바뀌면 안 된다 — `flyway_schema_history`의 이력과 어긋나 기동이 깨진다.

## 3. 문서 크기

```bash
scripts/check-docs.sh
```

`AGENTS.md`, `.agent/*.md`, `.claude/rules/*.md`, `SKILL.md`은 100줄을 넘지 않는다. 넘었으면 내용을
쳐내는 게 아니라 관심사 단위로 쪼갠다 — 절차는 `.agent/harness.md`의 "문서 크기".

## 4. 포맷

```bash
./gradlew spotlessApply
```

palantir-java-format이 강제하므로 손으로 고치지 않는다. `spotlessCheck`가 `build`에 포함되어 있어
어긋난 채로 두면 빌드가 깨진다.

## 5. 빌드와 테스트

```bash
./gradlew build
```

컴파일 + 테스트 + `spotlessCheck`를 모두 돌린다.

Testcontainers를 쓰는 테스트는 Docker가 필요하다(`docker compose up -d`). Docker가 떠 있지 않아
실패한 경우에는 그렇다고 명시하고 코드 실패로 보고하지 않는다.

## 6. AI 폴백 정책

`infrastructure/ai`를 건드렸다면 폴백 범위가 좁게 유지되는지 확인한다.

```bash
grep -rn "catch (" infrastructure/ai/src/main/java --include="*.java"
```

`RetryableAiException` 외의 예외를 잡아 폴백하고 있으면 위반이다. 인증·인가·잘못된 요청은 전파해야 한다.

## 보고

각 단계의 통과/실패를 표로 정리하고, 실패한 경우 에러 메시지 원문과 `file:line`을 함께 제시한다.
통과했으면 그대로 통과했다고만 말한다.

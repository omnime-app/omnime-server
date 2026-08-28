# 커밋 컨벤션

Conventional Commits 기반이다. 커밋 로그는 "이 저장소에서 무슨 일이 있었는지"를 읽는 1차 문서이므로,
diff를 열지 않고도 변경의 의도를 알 수 있어야 한다.

## 1. 형식

```text
<type>(<scope>): <subject>

<body>

<footer>
```

- `type`, `subject`는 필수. `scope`, `body`, `footer`는 선택.
- 제목 줄은 **영어 명령형, 소문자 시작, 마침표 없이 72자 이내**.
  (`add`, `fix`, `remove` — `added`, `adds` 아님)
- 본문과 푸터는 한국어로 써도 된다. 제목만 영어로 통일한다.
- 본문은 제목과 빈 줄로 구분하고 한 줄 100자 이내로 감싼다.

## 2. type

| type | 쓰는 경우 |
| --- | --- |
| `feat` | 사용자에게 보이는 기능 추가 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변화 없는 구조 변경 |
| `perf` | 성능 개선 |
| `test` | 테스트 추가·수정만 |
| `docs` | 문서만 (`README`, `docs/**`, `AGENTS.md`) |
| `build` | Gradle, 의존성, 툴체인, Spotless 설정 |
| `chore` | 위 어디에도 없는 잡무 (`.gitignore`, 스크립트, IDE 설정) |
| `ci` | 파이프라인 설정 |
| `revert` | 되돌리기 |

`style`은 두지 않는다. 포맷은 Spotless가 자동으로 맞추므로 별도 커밋이 생길 일이 없다.

## 3. scope

Gradle 모듈의 **말단 이름**을 쓴다.

```text
api  user  schedule  interpretation  asset
persistence  ai  storage  security
common  test
```

모듈에 속하지 않는 변경은 `build`, `docs`, `ci`, `docker`, `config` 를 scope로 쓴다.
여러 모듈에 걸치면 scope를 생략하고, 본문에서 어떤 모듈이 왜 함께 바뀌었는지 설명한다.

```text
feat(interpretation): add confidence threshold to schedule draft
fix(ai): keep auth failures from falling back to openai
build: bump spring boot to 3.5.16
docs: add coding and commit conventions
```

## 4. subject 작성

- **무엇을 했는지가 아니라 무엇이 달라졌는지**를 쓴다.
  - ✅ `fix(ai): keep auth failures from falling back to openai`
  - ❌ `fix(ai): fix bug`
- 파일 이름을 나열하지 않는다. `update FallbackAiGateway.java` 는 정보가 아니다.
- 한 커밋에 두 가지를 넣고 싶어 "and"를 쓰게 되면, 커밋을 나눌 신호다.

## 5. body

필요할 때만 쓰되, 아래에 해당하면 **반드시** 쓴다.

- 자명하지 않은 선택을 했을 때 → 왜 그 방법을 택했고 무엇을 버렸는지
- 모듈 경계·의존 규칙에 영향이 있을 때 → 어떤 포트가 추가/이동됐는지
- 되돌리기가 어려운 변경(마이그레이션, 설정 키 삭제)일 때 → 영향 범위와 롤백 방법

```text
fix(ai): keep auth failures from falling back to openai

폴백 catch가 Exception이라 401/400까지 두 번째 프로바이더로 흘러가면서
비용과 지연만 늘고 원인 오류가 가려졌다. RetryableAiException으로 좁혀
가용성 오류(타임아웃, 408/409/429/5xx)에서만 폴백하도록 되돌린다.

Refs: #42
```

## 6. footer

- 이슈 연결: `Refs: #12` / 닫을 때는 `Closes: #12`
- 되돌리기: `Reverts: <commit sha>`
- 파괴적 변경: 제목 type 뒤에 `!` 를 붙이고 푸터에 내용을 적는다.

```text
feat(api)!: move interpretation endpoint under /v2

BREAKING CHANGE: /v1/schedule-interpretations 는 제거된다.
클라이언트는 /v2/schedule-interpretations 로 이동해야 한다.
```

## 7. 커밋 단위

- **하나의 커밋 = 하나의 논리적 변경.** 되돌릴 때 그 하나만 사라져야 한다.
- 각 커밋은 그 자체로 빌드가 통과해야 한다. `./gradlew build` 를 깨는 중간 커밋을 남기지 않는다.
- 리팩터링과 기능 변경을 한 커밋에 섞지 않는다. 먼저 `refactor`, 다음 `feat`.
- `spotlessApply` 결과는 그 변경을 만든 커밋에 함께 넣는다. "포맷팅" 커밋을 따로 만들지 않는다.
- 스키마 마이그레이션(`V<n>__*.sql`)은 그것을 필요로 하는 코드와 **같은 커밋**에 둔다.
- 자동 생성물, `.env`, 로컬 IDE 설정은 커밋하지 않는다.

## 8. 브랜치와 PR

브랜치 이름: `<type>/<scope>-<요약>`

```text
feat/interpretation-confidence-threshold
fix/ai-auth-fallback
docs/conventions
```

- `main`에 직접 푸시하지 않는다.
- PR 제목은 커밋 제목과 같은 형식을 쓴다. squash merge 시 그대로 커밋 메시지가 된다.
- PR 본문에는 무엇을/왜/어떻게 확인했는지를 쓰고, 모듈 의존 규칙(`domain -X-> infrastructure`)이
  유지되는지 한 줄로 명시한다.
- 머지는 squash를 기본으로 한다. 커밋을 의도적으로 나눠 놓은 PR만 rebase merge를 쓴다.

## 9. 커밋 전 확인

```bash
./gradlew spotlessApply && ./gradlew build
```

- [ ] 제목이 영어 명령형이고 72자 이내인가
- [ ] type과 scope가 실제 변경 범위와 맞는가
- [ ] 이 커밋만 되돌려도 말이 되는가
- [ ] 비밀값·토큰·`.env` 가 포함되지 않았는가
- [ ] 자명하지 않은 결정을 본문에 남겼는가

## 10. 예시

**좋음**

```text
feat(schedule): add recurring schedule expansion
refactor(ai): extract openai-compatible request mapping
test(interpretation): pin fallback behaviour for malformed json
build(ai): add configuration processor for AiProperties
```

**나쁨**

```text
update code                  # 무엇이 바뀌었는지 알 수 없음
fix: 버그 수정                # type만 있고 내용이 없음
feat: add API and refactor   # 두 가지 변경이 섞임
Fixed FallbackAiGateway.     # 과거형, 대문자, 마침표, 파일명 나열
```

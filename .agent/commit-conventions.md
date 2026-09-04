# Commit Conventions

## 커밋 메시지

Conventional Commits, 제목은 한국어 명령형.

```
<type>(<scope>): <제목>

<본문 — 무엇이 아니라 왜>
```

- **type**: `feat` `fix` `refactor` `style` `docs` `test` `chore` `build`
  (포맷은 Spotless가 자동 적용하므로 `style`은 이 저장소에서 거의 쓰이지 않는다)
- **scope**: Gradle 모듈의 말단 이름. `api` `user` `schedule` `interpretation` `asset`
  `persistence` `ai` `storage` `security` `common` `test`. 모듈 밖이면 `build` `docs` `ci` `docker`.
  여러 모듈에 걸치면 생략하고 본문에서 왜 함께 움직였는지 설명한다.
- **제목**: 72자 이내, 마침표 없음.

## 커밋 단위

- 한 커밋은 한 가지 변경만 담는다. 되돌렸을 때 말이 되어야 한다.
- 커밋마다 `./gradlew build`가 통과해야 한다.
- 리팩터링과 동작 변경을 섞지 않는다. `refactor` 먼저, 그다음 `feat`.
- `spotlessApply` 결과는 그것을 유발한 커밋에 함께 넣는다. 포맷 전용 커밋을 만들지 않는다.
- 마이그레이션(`2026/V<YYYYMMDD>_<HHMM>__*.sql`)은 그것을 필요로 하는 코드와 같은 커밋에 넣는다.
- 자명하지 않은 선택, 포트 이동, 되돌리기 어려운 변경(마이그레이션, 설정 키 삭제)은 본문에 이유와
  영향 범위를 남긴다.

```
feat(interpretation): 일정 초안에 confidence 임계값 추가
fix(ai): 인증 실패가 OpenAI로 폴백되던 문제 수정
refactor(ai): OpenAI 호환 요청 매핑 분리
```

## 브랜치 / PR

`<type>/<slug>` 형태. 예: `feat/interpretation-confidence`, `fix/ai-auth-fallback`.

**PR은 `develop`으로 낸다.** `main`은 운영에 올라가 있는 것이고 `develop`은 다음에 올라갈 것이다.
어느 쪽에도 직접 푸시하지 않는다.

릴리스는 `develop → main` PR 하나다. 무엇이 함께 올라가는지가 그 PR 하나에서 보인다.

개발 서버는 아직 없다. 생기면 `develop`이 그리로 배포된다.

PR 제목은 커밋 메시지와 같은 규칙을 따른다. 본문에는 변경 이유와 검증 방법을 적고, 모듈 의존 규칙이
유지되는지 한 줄로 명시한다.

**PR 본문에 Claude 세션 링크(`claude.ai/code/session_...`)를 넣지 않는다.** 저장소를 보는 사람에게
열리지 않는 주소이고, PR은 변경 자체로 읽혀야 한다.


## 워크트리

**만든 워크트리는 만든 쪽이 지운다.** 병렬 작업을 위해 `git worktree add`로 자리를 만들었으면,
그 작업이 끝나는 턴에 `git worktree remove`까지 해야 끝난 것이다. 서브에이전트에게 워크트리를
맡길 때는 "끝나면 지운다"를 지시문에 함께 넣는다 — 지우는 쪽을 정해 두지 않으면 아무도 안 지운다.

지우기 전에 **안에 커밋 안 된 것이 없는지 본다**(`git status --short --untracked-files=all`).
남아 있으면 지우지 말고 브랜치로 커밋해 푸시한 뒤 지운다. `--force`는 옮길 것을 옮겼다고
확인한 뒤에만 쓴다.

**왜:** 2026-09-05에 18개가 쌓여 있었다. 대부분은 이미 머지된 브랜치라 그냥 지우면 됐지만
다섯 개에는 어디에도 없는 E2E 재현 시험이 커밋 안 된 채 들어 있었다. 쌓인 워크트리의 진짜 비용은
디스크가 아니라, 볼 때마다 "이 안에 살릴 게 있나"를 처음부터 다시 판단해야 한다는 것이다.

여러 턴에 걸치는 작업이면 남겨도 된다. 그때는 인수인계 문서에 **왜 남겼는지**를 적는다.

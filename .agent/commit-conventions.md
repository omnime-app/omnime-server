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


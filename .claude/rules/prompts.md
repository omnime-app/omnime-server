---
paths:
  - "domain/interpretation/src/main/resources/prompts/**"
  - "domain/interpretation/src/main/java/**/ai/prompt/**"
  - "domain/interpretation/src/main/java/**/ai/split/*Prompt*.java"
  - "domain/interpretation/src/test/resources/prompt-snapshots/**"
---

# AI 지시문 — 글 파일과 목록

지시문 글은 Java 코드가 아니라 `domain/interpretation/src/main/resources/prompts/`의 파일이다(2026-10-16).
`catalog.yml`이 열쇠마다 판 이름·글 파일·끼우는 값을 정하고 `PromptCatalog`가 읽는다. 어떤 조각을 어떤 순서로
잇는지는 `SplitPrompts`·`AnalyzePrompt`가 안다.

- **글을 고치면 판 이름을 올린다.** 사용량 장부와 제안의 기록이 판으로 갈린다. 공통 조각(`shared/`)을 고치면 그것을
  쓰는 지시문의 판을 **모두** 올린다 — 조각에는 판이 없다.
- **스냅숏도 함께 고친다.** `PromptSnapshotTest`가 모델에게 가는 완성된 글을 `prompt-snapshots/`와 글자 단위로 견준다.
  PR에서 스냅숏의 차이가 곧 모델에게 가는 글의 차이다. 글을 바꾸지 않는 정리라면 스냅숏은 그대로여야 한다.
- **끼우는 값은 이름으로**(`{maxSteps}`). 글의 이름과 목록의 `values`가 다르면 서버가 뜰 때 깨진다. YAML은 `on`·`off`·
  `yes`·`no`를 참거짓으로 읽으니 그런 이름을 쓰지 않는다.
- **바뀌는 값은 맨 뒤다** — 예시 날짜·방 글·HINT. 앞부분이 같아야 접두어 캐시가 맞는다.
- 토큰은 `tiktoken`(`o200k_base`)으로 로컬에서 센다. 실제 모델로 재는 것은 매번 허락을 받는다(`AGENTS.md`).

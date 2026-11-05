---
paths:
  - "domain/interpretation/src/main/resources/prompts/**"
  - "domain/interpretation/src/main/java/**/ai/prompt/**"
  - "domain/interpretation/src/main/java/**/ai/split/*Prompt*.java"
  - "infrastructure/persistence/src/main/java/**/interpretation/prompt/**"
  - "app/api/src/main/java/**/AdminAiPromptController.java"
  - "app/api/src/main/java/**/DecidedProposalCategories.java"
  - "domain/interpretation/src/main/java/**/ai/decision/**"
---

# AI 지시문 — 글 파일과 목록

지시문 글은 Java 코드가 아니라 `domain/interpretation/src/main/resources/prompts/`의 파일이다(2026-10-16).
`catalog.yml`이 열쇠마다 판 이름·답 모양(`schema`)·글 파일·끼우는 값을 정하고 `PromptCatalog`가 읽는다. 어떤 조각을
어떤 순서로 잇는지는 `SplitPrompts`가 안다.

**쓰는 판은 DB에서 켠 것이다**(2026-10-16, `PromptRegistry`). 서버가 뜰 때 실린 판을 `ai_prompt_versions`에 올리고,
**새 판은 후보**다 — 운영 콘솔(`/admin/v1/ai/prompts`, OWNER)에서 켜야 쓰인다. 서버가 스스로 켜는 것은 켜진 판이 없을
때와 켜진 판의 답 모양을 읽지 못할 때뿐이다. 그래서 **배포만으로 새 글이 나가지 않는다** — 배포 뒤 콘솔에서 켠다.

- **글을 고치면 판 이름을 올린다.** 사용량 장부와 제안의 기록이 판으로 갈린다. 공통 조각(`shared/`)을 고치면 그것을
  쓰는 지시문의 판을 **모두** 올린다 — 조각에는 판이 없다.
- **답을 읽는 코드를 바꾸면 `schema`를 올린다.** 옛 판을 새 코드가 읽지 못하면 켜기가 막히고, 켜진 판이 그렇다면 배포가
  새 판을 바로 켠다. 끼우는 값을 더하거나 빼는 것도 답 모양과 같이 다룬다 — 옛 판에 없는 값이면 채울 수 없다.
- 판 이름이 같은데 글이 다르면 경고만 남기고 DB의 글을 덮는다. 기록이 섞이니 판 이름은 꼭 올린다.
- **지킬 문장은 시험으로 묶는다.** `AgentPromptTextTest`가 에이전트 지시문에 꼭 있어야 할 문장(Omni 밖 일의 한 줄 등)과 없어야 할
  도구 이름을 본다. 분석 규칙의 스냅숏 시험은 ✦ AI 분석과 함께 지웠다(2026-11-06).
- **켜진 판이 쓸 수 없게 되면 마이그레이션으로 판을 지운다**(2026-11-06) — 지운 열쇠, 그리고 남는 열쇠의 옛 판을 지우면 켜진 판이 없어진 열쇠는
  서버가 뜰 때 실린 판을 스스로 켠다(`V20261106_0524__drop_unused_prompt_versions.sql`).
- **끼우는 값은 이름으로**(`{maxSteps}`). 글의 이름과 목록의 `values`가 다르면 서버가 뜰 때 깨진다. YAML은 `on`·`off`·
  `yes`·`no`를 참거짓으로 읽으니 그런 이름을 쓰지 않는다.
- **바뀌는 값은 맨 뒤다** — 예시 날짜·방 글·HINT. 앞부분이 같아야 접두어 캐시가 맞는다.
- **Jev 질문 글도 여기 있다**(`prompts/decide/`, 2026-10-16). Jev(보기 고르기 모델, `DecisionGateway`)는 글을 쓰지 않고 정해진
  보기 중 하나를 고른다. 질문은 영어로, 보기 설명은 짧게. 글자 그대로 읽어서 규칙 한 줄과 예시가 답을 바꾼다 — 고치면 판을 올리고
  `study/2026-10-16/jev-bench/`의 시험지로 다시 잰다(값은 1원도 안 든다, 그래도 허락은 받는다).
- 토큰은 `tiktoken`(`o200k_base`)으로 로컬에서 센다. 실제 모델로 재는 것은 매번 허락을 받는다(`AGENTS.md`).

# Architecture

## 모듈 의존 방향

```text
app:api  ──>  domain:*   그리고   infrastructure:*
infrastructure:*  ──>  domain:*
domain:*  ──X──>  infrastructure:*     금지
```

`app:api`가 유일한 composition root다. 하위가 상위를 참조하지 않는다.

## 책임

- `app:api`: 조립(`DomainConfig`), HTTP 경계, 설정 로딩
- `domain:*`: 모델, 유스케이스, **포트**(`AiGateway`, `ScheduleRepository`)
- `infrastructure:*`: 포트 구현, 외부 SDK/DTO, provider JSON, JPA 엔티티
- `support:*`: 모듈 공용 원시 타입(`DomainException`), 테스트 픽스처

도메인이 바깥 기능을 필요로 하면 인프라를 참조하는 게 아니라 **도메인에 포트를 추가**한다.
도메인 모듈끼리도 서로 의존하지 않는다. 엮는 일은 `app:api`가 한다.

## 에이전트 (`domain:assistant`, 아직 운영 경로에 없음)

모델은 판단만 하고, 실행·권한·멈추기는 `AgentRunner`와 `ToolGate`가 한다. 모델을 믿지 않는다 — 신원
(`AgentPrincipal`)은 작업 행이나 검증한 토큰으로만 만들고, 도구 입력에 id 칸을 두지 않고 참조(`s1`)만 받는다.
결과는 내보내기 전에 `EntityVisibility`로 다시 걸러 "앱보다 더 보지 못하게" 한다. 반복과 관문은 일정을 모른다 —
일정 밖의 일은 `EntityKind`·도구·`AgentDefinition`을 더해 붙인다. 에이전트는 안내·일정·모임·근무(2026-10-30)·분석·메신저이고
(`AssistantAgents`), 안내만 `ask_*`로 맡기며 맡은 쪽은 다시 맡기지 못한다(별 모양). 근무 도구는 `config/assistant/roster/`에 모여 있다.
**남의 글을 읽은 턴은 바로 하지 않는다**(2026-10-31, `TurnTaint`) — 도구가 남의 글을 낸다고 밝히면 관문이 그 턴(맡기기 포함)에 표시를 달고, 그 뒤의
바로 하기는 모두 카드, 카드 없는 쓰기(메모 쓰기·고치기·모임 일정 숨기기)는 같은 일을 하는 카드(`cardWhenTainted`), 카드 닫기만 `READ_OTHERS_TEXT`(카드의
버튼으로 닫게)다. 개인 일정 읽기는 남이 글을 쓴 일정(남의 것·남이 고친 기록)이 섞일 때만 단다(`ScheduleMembers#writtenByOthers`) — 근무는 이름·시각만 싣고 장소·메모를 보내지 않는다. 남이 쓴 자유 글은
`{"user_text": …}`로 싣고 다음 턴에는 지운다. **표시는 결과에 실제로 남의 글이 있을 때만**(2026-10-31 실측) — 남이 지은 제목·남의 닉네임·남이 쓴 말이고,
내 것·수·id·모임장이 정한 근무표 틀(모임·근무표·근무 이름)은 아니며, 이 턴에 사람이 한 말에 이미 든 글도 아니다(`ToolOutput#withOthersText(context, …)`).

## 문의·신고 운영 (`domain:support`)

건 하나(`SupportCase`)에 마지막 답은 하나이고, 상태 바꾸기는 전부 조건부 쓰기다. 사용자에게 가는 글은 모두
`ReplyGuard` 한 문을 지난다 — 다른 회원 정보·서버 안쪽·서버 정보는 무슨 말을 들어도 나가지 않는다. 신고자에게 가는 말은
`ReplyTemplates`로만 만든다. 운영 채널 이름은 어댑터에만 있다.

## 근무표 (`domain:roster`, 뼈대·직접 배정·게시·신청 받기·계산·근무 바꾸기 뼈대까지)

근무 규칙(`RuleBook`)은 틀에서는 jsonb 한 덩어리, 근무표에서는 표다(`shift_types`·`roster_positions`·`roster_*` — 고를 때 펼쳐 든다).
앱·도메인의 근무·포지션 id는 규칙 안의 열쇠(`rule_id`)이고 표끼리는 UUID로 건다(`RosterRuleIds`). 들어올 때마다 코드가 형을 검사한다. 경고·칸 후보·사전 점검은 풀이기가 아니라 `RosterRules`가 한다(조건 하나 = `MemberShifts` 검사 하나). 같은 모임의
게시된 앞뒤 근무표(`PublishedNeighbours`)를 이어 센다 — 어김은 이 근무표의 칸으로만 알린다.
칸은 다듬기(`roster_draft_cells` — 칠할 때마다 지우고 다시 넣는 작업물, 지움 표시 원칙의 예외는 이것뿐, 바뀔 때마다 `draft_version` +1)와
게시본(`roster_cells`)이다. 게시(`PublishRoster`)는 칸 하나를 **그 멤버가 주인인 그 사람만의 모임 일정**(`roster_cells.schedule_id`)으로
만들고, 다시 게시하면 차이만 반영한다(`RosterCalendar`) — 그대로인 칸은 줄을 고치고, 일정을 이은 칸은 빠져도 지우지 않고 retired로 남긴다
(일정 하나는 칸 하나). 사전 점검·게시 확인 수는 앱을 믿지 않고 서버가 다시 센다.
신청(`request/`)은 근무표 잠금 안에서 상태·마감·상한을 다시 보고 통째로 바꾼다(날은 최신만). "안 돼요"는 반드시
(칠하기가 forced여도 막고 칸 후보는 넣을 수 없음 — 채우는 길은 물어보기 수락뿐), 휴무 희망·원해요는 되도록(합계의 신청 반영)이다. 마감·마감 하루 전은 `RosterRequestWorker`(잠금 + SKIP LOCKED)가
상태로 한 번만 넘기고, 물어보기(`ask/`)는 대기에서 한 번만 답한다.
계산(`solve/`)은 포트 `RosterSolver` 하나이고 어댑터는 `infrastructure:optimization`의 `CpSatRosterSolver`뿐이다(업체 이름은 거기만).
모델은 `RosterRules`와 같은 뜻으로 센다 — 조건을 고치면 `RosterModel`의 제약도 같이 고치고 `CpSatRosterSolverTest`(풀이기 답을 `RosterRules`로
다시 검사)로 짝을 본다. 잡은 해석 잡과 같은 뼈대다: QUEUED 줄 = 아웃박스 → 커밋 뒤 Redis에 id → `RosterSolveWorker`(자리 먼저, 해석과 따로)
→ 조건부 집기·임차 → 근무표 잠금 안에서 "아직 RUNNING이고 마지막 계산인가"를 보고 쓴다. 새 계산은 앞 계산을 덮는다(WHAT_IF 빼고).
근무 바꾸기(`swap/`)는 게시본으로만 판단한다 — "바꾼 뒤 모양"은 `RosterRules#evaluateChange` 하나(바뀐 사람만, 근무표 경계 포함)이고 후보·요청·
수락·승인이 모두 이것을 부른다. 반영은 게시 길을 탄다(`PublishRoster#applyChange`).
끝난 모임은 보기만 한다 — 멤버의 쓰기(신청·바꾸기·물어보기 답)도 410이고(`RosterTeams#requireActiveMember`), 쓰기는 근무표를 잠근 뒤 모임장·모임 상태를 다시 본다.

## AI 가용성 전략

```text
ScheduleInterpretationService -> AiGateway -> FallbackAiGateway -> [OpenRouter | OpenAI]
```

OpenRouter는 내부적으로 provider 라우팅/페일오버를 한다. 직접 붙인 OpenAI 어댑터는 두 번째 라우팅
시스템이 아니라 **OpenRouter 장애용 애플리케이션 레벨 탈출구**다.

## 멀티모달 경계

도메인은 `AiRequest(system, text, imageUrls)`만 본다. 문서는 아직 없다 — 넣을 때 이 record를 확장한다.
음성은 기기에서 받아쓴 글이라 이 경계를 넘지 않는다(출처 `voice`, 입력은 `text`).
provider JSON은 `infrastructure:ai` 밖으로 나가지 않는다.

## 영속성

PostgreSQL이 system of record다. Flyway가 스키마를 소유하고 `ddl-auto`는 `validate`다.
JPA 엔티티는 `infrastructure:persistence` 안에만 존재하며 도메인 record를 엔티티로 재사용하지 않는다.

`pgvector`는 의미 기반 일정 검색을 실제로 구현할 때 도입한다. 임베딩 수명주기는 `schedules`와
분리해서 재임베딩/버전 변경이 일정 애그리게이트를 건드리지 않게 한다.

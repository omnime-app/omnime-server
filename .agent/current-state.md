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
- **메신저 연동은 모임에 붙는다**(2026-10-05). `integration_connections.team_id`(NOT NULL), 관리는 모임장만,
  찾은 일정은 `interpretations.team_id`의 모임 제안 한 줄을 멤버 모두가 함께 본다. 개인 제안 조회는 전부
  `team_id IS NULL`이다 — 새 user_id 조회를 더하면 같은 조건을 붙인다. 캘린더 동기화는 개인 그대로다.
  모임 연동은 **모임 일정을 저절로 만들지 않는다** — 반영 방식이 없고 찾은 일정은 언제나 대기 제안이다.
- **커밋 뒤 콜백(`AfterCommit`) 안의 DB 쓰기는 저장되지 않는다** — 이미 커밋된 트랜잭션에 참여한다. 쓰려면
  `PROPAGATION_REQUIRES_NEW`로 감싼다(`DomainConfig.detachTeamIntegrations` 참고).
- **차단은 양쪽에 걸리고 서버가 가린다**(2026-10-08). 상대가 만든 모임 일정·조율은 내가 참석자(멤버 줄)가 아니면 목록·상세에서
  빠진다(`ResolveScheduleAccess`·`JdbcTeamScheduleQueries.BLOCK_HIDDEN`) — 남에게 보이는 일정을 고르는 새 조회를 더하면 같은 조건을
  붙인다. 사람 줄은 수를 두고 이름만 뺀다(`PeopleLens`). 상대의 행동이 일으킨 푸시는 `SendPushNotification.sendFrom`으로 보낸다.
- **모임은 지우지 않는다**(재설계 PR-D). 정리 작업은 `teams.deleted_at`을 적고 이름·사진·초대 해시를 비운다(운영자가 숨긴 삭제 대기 모임도).
  지운 모임·운영자가 숨긴 모임은 앱 쪽에서 없는 모임이다 — 모임을 읽는 새 질의는 `VisibleTeams`(보이는 모임 조건 한 곳)를 붙이고, 멤버·투표 멤버는
  남은 줄(`left_at IS NULL`)만 본다. 모임 일정의 소속은 `team_schedules`·`team_schedule_invites`, 숨김은 모임 상태 조인이다. 숨긴 모임의 모임장은 탈퇴할 수 없다.
- **일정 바탕은 20칸, 나머지는 곁 줄**(재설계 PR-E). 출처는 `schedule_origins.kind`(만들 때의 사실, 줄 없음 = MANUAL), 기념일은
  `schedule_anniversaries`(성격이 기념일일 때만), 체크는 `schedule_checks`(함께하는 챌린지의 완료는 셈 — `CheckedCompletions`)·
  `schedule_step_checks`(반복 없는 일정은 시작 날). 상태 칸은 없다(응답은 늘 ACTIVE). "마지막 수정"은 수정 기록의 마지막 `EDITED` 줄이다.
- **공유·모임 일정의 수정 기록은 고치는 길마다 남긴다**(2026-10-09, `schedule_edit_history`). 앱·AI·성격 바꾸기의 고치는 길이 `RecordScheduleEdit`으로
  감싼다 — 함께 보는 일정의 내용(제목·시각·장소·메모·반복·성격·코스·하위 작업·회차)을 바꾸는 새 길을 더하면 같이 감싼다. 체크·알림은 남기지 않는다.
- **캘린더 연동은 새 표 셋이다**(2026-10-29, 배포 B로 옮기기 끝). `calendar_connections`(사람 × 연동, reader DEVICE/SERVER)·
  `calendar_connection_calendars`·`calendar_event_links`(우리 일정 ↔ 바깥 일정, origin IMPORTED/EXPORTED, state LINKED/SKIPPED).
  바깥 캘린더에서 온 일정은 출처 `CALENDAR`이고, 고칠 수 없는지는 `schedules.read_only`(네이버처럼 한 방향 연결만 참)가 말한다 —
  거르는 새 질의는 출처가 아니라 `read_only`를 본다. 서버가 가져온 일정의 원본은 이음에 있고 출처 칸(source_*)은 메신저 전용이다.
  앱 1.12.0이 `source=IMPORTED`를 읽어 응답만 그렇게 싣는다(`ScheduleController.ScheduleResponse.wireSource`).
- **근무는 근무표에서만 바뀐다**(2026-10-30, 게시본 칸 `roster_cells.schedule_id` = `Schedule#isRosterShift`, 재설계 PR-C). 사람·AI의 쓰기는 `Schedule#applying`(내용이
  바뀌면)·`requireUserWritable`(지우기·체크·하위 작업)이 막고 자기 알림만 받는다 — 일정을 id로 고치는 새 길은 이 문을 지난다. 근무는 모임
  일정 목록·모임 상세·AI 대상·되살리기에서 빠진다. 모임을 떠나면 그 모임 근무표에 "탈퇴한 멤버"(`roster_members.left_at`)로 남고 앞으로
  칸·근무가 빈다(`EditRosterMembers#departTeam`). 근무표 알림은 일의 알림이라 차단을 보지 않는다(`RosterPushes`, 받는 사람 자신의 근무만 말한다).
  차단만으로는 근무표에서 빠지지 않는다(2026-10-30) — 근무할 멤버가 보는 사람 줄은 `PeopleLens`로 이름만 빼고, 모임장은 모임장으로 보는 화면에서
  늘 이름을 본다(`RosterController`). **계산(solver)에 차단한 두 사람을 떼어 놓는 조건을 넣지 않는다** — 근무가 갈리는 것으로 차단이 드러난다.
- **신청 받기·계산**(2026-10-30, PR 3·4): 닫으면 바로 CHOOSING이고 계산(FULL)이 저절로 실린다 — 신청 때문에 칸이 모자라면 계산 없이
  SHORTAGE를 적는다. 계산 중·실패는 카드가 마지막 FULL 계산으로 말한다(FILL·WHAT_IF는 카드를 바꾸지 않는다). 고르면 EDITING. 신청 받는 중(마감 전)에는 근무할 멤버·특정 날 인원을
  바꿀 수 없다. 풀이기는 앱 프로세스 안, 동시 1·스레드 1·대안 하나당 10초(S3) — 실측표는 PR 4 설명에 있다. 고르지 않은 대안은 게시하면 지운다
  (그 계산은 다시 쓰지 않는다). 대안 고르기에서 물어보기를 수락하면 같은 트랜잭션에 다시 계산한다(`RunTrigger.ASK_ACCEPTED`).
- **게시된 근무표의 지난날은 잠긴다**(2026-10-30 사용자). 바꿀 수 있는 첫날은 `Roster#firstChangeableDay`(근무표 시간대의 오늘) 하나가
  정한다 — 칠하기·특정 날 인원·물어보기는 409 `ROSTER_DAY_PASSED`, 계산은 그날 칸을 근무표 경계처럼 고정된 과거로 넘기고, 고르기·게시는
  오늘부터만 바꾼다. 게시된 근무표에서 멤버를 빼면 줄이 빠진 줄로 남는다(`removed_at` — 이름을 보이고 "근무표에서 빠짐", 모임을 떠나면 "탈퇴한 멤버": 까닭은 `team_members`에서 읽는다). 칸을 바꾸는 새 길은 이 날을 지난다.
- **근무 바꾸기**(2026-10-30, 뼈대 PR): 맞교환·넘기기 요청(`roster_swaps`·`roster_swap_cells`)은 근무표 잠금 안에서 게시본으로 사람·칸·마감·조건을
  다시 보고 조건부로 쓴다(열린 요청은 칸마다 하나 — 잠금 안의 SHIFT_BUSY, 점검 ⑦). 반영은 게시 길(`PublishRoster#applyChange`) — 게시본에 바뀐 칸만
  얹고 게시 번호를 올린다, 다듬기는 그 날만 같이 바꾼다(초안이 그 칸을 이미 고쳤으면 그대로, W1). 바뀐 칸은 게시본·다듬기의 `swap_id`가 기억한다 —
  칸을 새로 넣는 새 길은 표시를 옮길지 정한다. 근무표에서 빠지기·모임 떠나기·지우기는 열린 요청을 STALE로 닫는다(`CloseStaleRosterSwaps`) — 근무할 멤버를 빼는
  새 길은 이것을 부른다. 대신할 사람 찾기(OPEN_CALL)는 그 순간 고를 수 있는 넘기기 후보 모두를 `roster_swap_invitees`에 적고, 먼저 맡은 한 사람이
  조건부 쓰기로 상대가 된다 — 열린 OPEN_CALL을 다루는 새 길은 `targetId`가 비어 있을 수 있음을 본다. 알림은 `RosterSwapPushes`(data.type
  `roster_swap` + event, 열쇠 `team:roster-swap:{swapId}:{event}:{user}`), 마감은 `RosterRequestWorker`의 한 단계(`ExpireRosterSwaps`)다 —
  요청 상태를 바꾸는 새 길은 `RosterSwapEvents`를 부르고, 같은 순간 같은 사람에게 두 통이 가지 않게 한다.
- **Omni 근무 에이전트**(2026-10-30, `AssistantAgents.ROSTER`): 앞문 `ROSTER`·안내 `ask_roster`로 온다. 근무표 일이 있는 사람(`RosterTurnContext`)의
  근무 아닌 앞문 바로 가기는 확신 0.9부터이고, 안내는 지시문 끝 근무 맥락 줄(수만)로 맥락 없는 근무 말을 맡긴다(2026-10-31). 앞문은 이 대화에 근무표 만들기 세션이 열려 있으면 고쳐 말하기·이어 가기의 근무 말을 기다리는 카드의 주인보다 먼저 근무로, 내 모임 이름 + 모임 관리 말은 모임으로 보낸다(`JevTurnRouter`, 2026-11-02). 기간 말(다음 주·지난달)은 `RosterPeriod`가 편다. 판단(모임장·근무하는 사람·지난날·마감·조건·차단·이름·범위)은
  `RosterDesk`와 같은 근무표 유스케이스가 하고 지시문은 말로 옮긴다. 바로 하는 것은 보기와 이미 보낸 내 신청 고치기(자동 모드·확신, 첫 신청은 카드)뿐, 나머지는 카드 — 카드의 `shown.open`·`shown.edit`가
  앱 화면을 연다. 모임장이 말로 바꾼 게시본 칸은 누르면 그 칸만 게시본에 얹고 바뀐 사람에게만 알린다(`EditRosterCells` → `PublishRoster#applyEdit`) — 카드의
  [수정하기]로 연 다듬기의 [저장]도 같은 길이다(`POST /v1/rosters/{id}/published-cells`, `EditRosterCells#applyPublished`). 보기는 기간을 말하면 끝난 게시
  근무표까지 찾는다(`RosterDesk.Need#reachesFinished`, 바꾸는 일은 지금 근무표만).
  근무는 일정 쪽 쓰기(지우기·바꾸기·하위 작업·코스·분석 제안)로 카드가 되지 않는다(`RosterShiftWrites`, 2026-10-31) — 멤버는 근무 바꾸기, 모임장은 칸 바꾸기
  카드를 가리킨다. 앱의 일정 수정·지우기도 403 `SCHEDULE_READ_ONLY`. 모델에게는 근무의 이름·시각만 가고 장소·메모는 가지 않는다(`ScheduleFields`).
  예외는 **자기 근무의 알림만** 바꾸는 `propose_update`다(2026-10-31 사용자, `ScheduleAccess#shift`) — 다른 칸이 섞이면 `ROSTER_SHIFT`, 반영 규칙은 평소대로(카드).
- **모든 확인 카드의 `shown.open`·`shown.edit`**(2026-10-31, 기획 서버 S): 근무 카드와 같은 꼴 `{screen, …id, prefill?}` 또는 `null`.
  만드는 자리는 `ActionCards.screen`·`edit`·`entry`이고, id는 카드를 만들 때 고른(차단 사이를 뺀) 것만 싣는다.
- **근무표 만들기 세션**(2026-10-31, 기획 7-2절): 대화 한 줄기에 하나, Redis(`ConversationDrafts`, 잠근 봉투)에 마지막으로 고친 때부터 24시간. 단계 순서·다음
  물음·꼭 정할 것·사전 점검은 `RosterSessionDesk`가 정하고, 세션은 매 턴 근무 지시문 끝에 붙는다(`RosterSessionPrompts` — 맡긴 실행은 앞 대화가 없다).
  근무 규칙 저장·근무표 만들기는 늘 카드이고 앱과 같은 `SaveRosterTemplate`·`CreateRoster`(+ 신청 열기/다듬기 시작, 한 트랜잭션)를 누른 사람으로 부른다.
- **개인 근무**(2026-10-31, PR2): 근무 종류의 시간대 `GET/PUT /v1/categories/{id}/shift-types`, 여러 날 `POST …/shift-schedules`
  (`CreateShiftSchedules`, 상한 `plans.shift.max-days-per-batch`). 일정 칸 `shift_*`(넣을 때 휴게 `shift_break_minutes`까지 복사 — 근무 시간 합계용). 연장은 일정 + 사람 단위 표 `shift_overtimes`
  (개인·모임 근무 모두, 남긴 사람만 봄 — `RecordShiftOvertime`이 주인·배정 멤버만 받는다, 끝점 `PUT/DELETE /v1/schedules/{id}/overtime`). 개인 근무는 `Schedule#personalShift`이고 모임 근무(`isShift`, roster_id)와 다르다 — 마음대로 고친다.
  **근무 종류에 놓이는 일정에는 개인 근무 칸이 있다**(2026-11-01, 400 `SHIFT_TYPE_REQUIRED`, `ShiftTypes#requireShiftType`) — 만들기·묶음·AI 받아들이기·고치기의 결과가 지난다.
  일반 만들기는 근무 종류면 막히고, 근무 종류로 옮기려면 `shiftTypeId`를 함께 보낸다. 일정이 든 종류는 성격을 근무로 바꿀 수 없다(400 `SHIFT_TYPE_CHANGE_HAS_SCHEDULES`).
  Omni의 종류 이름 맞추기(`ProposalCategoryNames`)는 근무 종류를 후보에서 뺀다. 일정을 만들거나 종류를 바꾸는 새 길은 이 문을 지난다.
- **Omni 개인 근무는 근무 에이전트가 든다**(2026-11-01, `assistant/roster/shift`). 넣기 `propose_shifts`는 근무 종류 하나에 확인 카드 한 장(`shift_plan`,
  제안 표가 아니다), 누르면 `CreateShiftSchedules`로 다시 센다. 연장 `propose_shift_overtime`(`shift_overtime`)은 어느 근무인지·몇 분인지를 코드가 센다
  ("근무 끝"은 서버가 받은 때 = 요청 id의 UUIDv7 시각) — 이미 연장이 있으면 늘 카드. 근무 시간대 저장 `propose_shift_types`는 늘 카드, 합계 `get_shift_totals`(휴게는 일정에 복사된 값).
- **근무 연장 알림**(2026-10-31): 근무 종료 알림은 `ShiftOvertimeAskWorker`(1분) → `AskShiftOvertimes`, 근무마다 한 번 — `shift_overtime_asks` 줄을 먼저 넣은
  쪽만 보내고 열쇠 `shift_overtime_ask:{일정}`이 둘째 겹이다(재시도 없음). 근무 끝 시각 뒤에 만들거나 고친 근무는 묻지 않는다(`schedules.updated_at`).
  근무표가 근무를 지우면(`ScheduleSideRosterCalendar.remove`) 오늘·앞으로 근무의 연장도 지우고 알린다(`DropShiftOvertimes`) — 근무를 지우는 새 길은 이것을 지난다.
- **모임·근무표·일정 재설계의 검증 틀**(2026-11-01, PR-0): 운영 모양 고정 데이터(L1)·점검 조회문(L2)·응답 대조(L4)·운영 사본 연습(L6)은
  `docs/redesign-verification.md`. 재설계 PR은 마이그레이션 시험을 그 고정 데이터 위에 짓고, 기준선과 응답을 견준 보고를 PR에 싣는다.

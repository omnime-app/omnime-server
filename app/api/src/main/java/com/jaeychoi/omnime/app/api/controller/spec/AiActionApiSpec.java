package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.AiActionController.AiActionResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Interpretation", description = "텍스트·이미지에서 일정 초안을 추출하는 AI 해석")
public interface AiActionApiSpec {

    @Operation(
            summary = "AI가 확인을 기다리는 일",
            description =
                    """
                    AI 대화에서 AI가 남긴 확인 카드 중 **기다리는 것**, 남긴 차례. 모임 만들기·고치기, 초대 링크, 가입 받기·거절,
                    멤버 내보내기, 모임 지우기, 일정 조율처럼 되돌리기 어렵거나 남에게 닿는 일은 AI가 바로 하지 않고 이 카드를 남긴다.
                    남긴 지 24시간이 지난 카드는 빠진다. 대화 턴의 `actions`에도 같은 카드가 상태를 가리지 않고 실린다.
                    자동 모드에서 AI가 바로 한 일(`autoApplied` 참, 처음부터 `DONE`)은 기다리는 것이 아니라 여기 없고 대화 턴의 `actions`에만
                    있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<AiActionResponse> pending(Jwt accessToken);

    @Operation(
            summary = "확인 카드 실행",
            description =
                    """
                    누른 사람의 권한으로 **그때 다시 검사하고** 실행한다 — 앱의 같은 화면(모임 만들기, 가입 신청 받기 등)과 같은
                    규칙과 오류 코드다(예: 모임장이 아니면 403 `TEAM_OWNER_ONLY`, 앞으로 일정이 있으면 409, 금칙어면 422
                    `CONTENT_NOT_ALLOWED`). 규칙에 걸리면 아무것도 바뀌지 않고 카드는 다시 기다림(`PENDING`)이다 — 고쳐 다시
                    누르거나 거절한다. 두 기기에서 함께 눌러도 한 번만 실행된다.

                    **다시 눌러도 될 수 없는 까닭**(끝난·없어진 모임, 꽉 찬 모임, 마감·확정된 조율, 없어진 일정·메모, 이미 정해진 가입
                    신청)으로 막히면 서버가 카드를 닫는다 — 오류는 그대로 돌려주고(그 일의 상태 코드·`message`), 카드는 `DECLINED` +
                    `closedReason` `CANNOT_SUCCEED` + `closedMessage`(같은 한 줄)다. 실행하면 같은 종류·같은 대상의 다른 기다리는 카드도
                    닫힌다(`SIBLING_DONE`). AI가 같은 대상의 새 카드를 내면 앞 카드가 닫힌다(`SUPERSEDED`, 그 턴의 `closedActions`).

                    본문은 카드에서 사람이 채운 값이다. 채울 것이 없는 카드는 본문 없이 부른다.
                    - `time_poll`: `{"myAnswer": {"none": false, "slotStarts": [...], "days": [...]}}` — 일정 조율 만들기의 `myAnswer`와
                      같은 모양. 카드의 `details.myAnswer`가 비어 있으면(말에 내 시간이 없었다) 칠해서 보내야 한다(없으면 400
                      `TIME_POLL_CREATOR_ANSWER_REQUIRED`). 보내면 카드의 값보다 앞선다
                    - `settings`(설정 바꾸기): 본문 없음. `details.device`의 기기 설정은 앱이 그 폰에서 **먼저** 바꾸고 확인을 보낸다 —
                      서버는 기기 몫을 모르고 카드를 끝냄으로만 남긴다. 계정 몫(`details.account`)은 서버가 설정 화면과 같은 처리로
                      바꾸고(이미 쓰는 이름 409·금칙어 422 `CONTENT_NOT_ALLOWED` 등 설정 화면과 같다), `result.accountChanged`가
                      거짓이면 그사이 이미 같은 값이었다. 바꾼 뒤 알림·Omni 일정 변환·시간대·프로필 화면은 다시 읽는다
                    - `shift_plan`(Omni 개인 근무 넣기, 근무 종류 하나에 카드 한 장): 본문 없음이면 카드의 날 그대로 넣는다. [수정하기]로 고친 날은
                      `{"days": [{"date", "shiftTypeId", "start"?, "end"?}], "title"?}`(근무 넣기 끝점의 `days`와 같은 모양)로 보낸다 — 서버가
                      근무 넣기와 같은 규칙(최대 `limits.maxShiftDaysPerBatch`개 400 `SHIFT_BATCH_LIMIT`·내 근무 종류·시간대)으로 다시 센다.
                      그사이 넣은 같은 날 같은 시간대는 `ALREADY_EXISTS`, 지운 시간대의 날은 `SHIFT_TYPE_GONE`으로 빼고 나머지를 넣는다.
                      `result` = `{created, createdIds, skipped: [{date, code, reason}], edited, message}`(message 예 "근무 7개를 추가했어요.
                      이미 있는 근무 2개는 제외했어요."). [수정하기] 화면에서 근무 넣기 끝점으로 직접 저장했으면 `done-in-app`으로 닫는다.
                      `details`: `categoryId`·`categoryName`·`title`·`from`·`to`·`period`("11월 2일~30일")·`days[{date, shiftTypeId, code,
                      name, start, end, endsNextDay, color}]`·`summary{total, days, byCode, line}`(line 예 "근무 9회 · 데이 3회 · 나이트 4회")·
                      `excluded{existing, unknownShifts}`·`notices[]`(예 "이미 있는 근무 2개는 제외했어요.")·`more{leftOut, madeUntil}`?·`open`·`edit`
                      (`{screen: "shift_batch", categoryId, month, prefill: {title, days}}`). 바로 넣은 카드의 되돌리기는 만든 근무만 삭제한다
                    - `shift_types`(근무 시간대 저장, 늘 카드): 본문 없음. 누를 때의 목록에 얹어 저장한다(같은 약칭은 그 시간대를 고친다) —
                      근무 시간대 저장과 같은 오류(400 `SHIFT_TYPE_INVALID`·`SHIFT_TYPE_LIMIT`). `details`: `categoryId`·`categoryName`·
                      `types[{name, code, start, end, breakMinutes, updates, endsNextDay, label}]`·`open`·`edit`(`{screen: "shift_types",
                      categoryId, prefill: {types}}`)
                    - `shift_overtime`(Omni 연장 남기기): 본문 없음이면 카드의 값. 카드에서 고쳤으면 `{"minutes", "side"?, "note"?}`. 연장
                      입력 창과 같은 규칙(1~720분 400 `SHIFT_OVERTIME_INVALID`, 개인 근무는 주인·모임 근무는 배정된 본인만 404)이고, 카드를 만든
                      뒤 그 근무의 연장이 바뀌었으면 덮지 않고 409 `SHIFT_OVERTIME_PLAN_CHANGED`다. `details`: `scheduleId`·`date`·`kind`
                      (`PERSONAL`|`TEAM`)·`categoryName` 또는 `teamId`·`teamName`·`shiftName`·`shiftCode`·`start`·`end`·`minutes`·`label`
                      ("연장 2시간 15분")·`side`·`note`?·`before`(이미 있던 연장 `{minutes, side, planned, label}` 또는 null — 있으면 `question`
                      "연장 예정 2시간 → 2시간 15분으로 변경할까요?")·`open`(`schedule_detail`)·`edit`(`{screen: "shift_overtime", scheduleId,
                      prefill: {minutes, side, note?}}`). 바로 남긴 카드의 되돌리기는 그 연장을 지운다(그사이 고쳤으면 409 `NOT_UNDOABLE`)
                    """)
    @ApiResponse(responseCode = "200", description = "실행했다. `result`에 돌려준 것")
    @ApiResponse(responseCode = "404", description = "없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 확인·거절했거나 실행 중인 카드 (code AI_ACTION_DECIDED) · 그 밖은 그 일의 오류 코드")
    AiActionResponse confirm(Jwt accessToken, UUID id, com.fasterxml.jackson.databind.JsonNode input);

    @Operation(
            summary = "AI가 바로 한 일 되돌리기",
            description =
                    """
                    자동 모드에서 AI가 카드를 기다리지 않고 바로 한 일(`autoApplied` 참)을 되돌린다 — 응답의 `undoable`이 참인
                    카드만 된다. 되돌리는 처리는 앱의 같은 화면과 같다: 완료 체크 ↔ 체크 풀기, 지운 일정 되살리기 → 다시 지우기,
                    일정 조율 답 → 앞의 답(처음 답이었으면 답을 거둔다), 새 모임 → 지우기(7일 삭제 대기, 그사이 멤버가 들었거나 가입
                    신청이 왔으면 안 된다). 메모 지우기·취소 제안 되돌리기는 되돌리는 길이 없어 `undoable`이 거짓이다.
                    기한은 `undoableUntil`(한 때 + 7일, `interpretation.undo-window`)이다. 두 기기에서 함께 눌러도 한 번만 된다.
                    규칙에 걸리면(그사이 마감된 조율 409 등 그 일의 오류) 아무것도 바뀌지 않고 다시 누를 수 있다. 본문은 없다.

                    AI가 바로 반영한 **일정 제안**(새 일정·바꾸기·지우기)은 이 카드가 아니라 제안이다 — 지운 일정의 되돌리기는
                    `POST /v1/schedule-proposals/{id}/undo`다.
                    """)
    @ApiResponse(responseCode = "200", description = "되돌렸다. `undoneAt`이 차고 `undoable`은 거짓")
    @ApiResponse(responseCode = "404", description = "없거나 남의 것 (code AI_ACTION_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "바로 한 일이 아니거나 되돌리는 길이 없거나 그사이 남에게 닿게 됨 (code NOT_UNDOABLE) · 기한 지남 (code"
                    + " UNDO_EXPIRED) · 이미 되돌림 (code ALREADY_REVERTED) · 그 밖은 그 일의 오류 코드")
    AiActionResponse undo(Jwt accessToken, UUID id);

    @Operation(summary = "확인 카드 거절", description = "실행하지 않고 닫는다.")
    @ApiResponse(responseCode = "204", description = "닫았다")
    @ApiResponse(responseCode = "404", description = "없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 확인·거절한 카드 (code AI_ACTION_DECIDED)")
    ResponseEntity<Void> decline(Jwt accessToken, UUID id);

    @Operation(
            summary = "확인 카드를 앱 화면에서 한 것으로 닫기",
            description =
                    """
                    카드의 [수정하기]로 연 앱 화면에서 사람이 저장했을 때 부른다 — 거절(`decline`) 대신. 카드는 `DECLINED` +
                    `closedReason` `DONE_IN_APP`으로 닫히고, 앱은 "화면에서 저장했어요"로 그린다(다시 불러와도 같다). 그만둔 것이
                    아니라 한 것이라 Omni도 그렇게 읽는다.
                    카드의 일은 실행하지 않고 카드 말고는 아무것도 바꾸지 않는다 — 일은 앱 화면이 이미 했다. 같은 대상의 다른 카드도
                    닫지 않는다. 기다리는(`PENDING`) 카드만 되고, 두 기기에서 함께 불러도 한쪽만 닫는다. 본문은 없다.
                    """)
    @ApiResponse(responseCode = "200", description = "닫았다. 닫은 카드(`closedReason` `DONE_IN_APP`)")
    @ApiResponse(responseCode = "404", description = "없거나 남의 것이거나 24시간이 지남 (code AI_ACTION_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 확인·거절했거나 실행 중이거나 닫힌 카드 (code AI_ACTION_DECIDED)")
    AiActionResponse doneInApp(Jwt accessToken, UUID id);
}

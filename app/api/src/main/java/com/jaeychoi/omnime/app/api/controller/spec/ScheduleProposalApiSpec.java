package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.ScheduleController;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.AcceptScheduleProposalRequest;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.ScheduleProposalAcceptResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalController.ScheduleProposalUndoResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "ScheduleProposal", description = "AI Inbox. AI가 찾아낸 일정 제안 조회·수락·거절")
public interface ScheduleProposalApiSpec {

    @Operation(
            summary = "제안 목록 조회",
            description =
                    "해당 상태의 제안을 최신순으로 전부 반환한다. status를 주지 않으면 PENDING이다. 응답의 status에는 REVERTED가 실리지 않는다 — 되돌린 제안은 REJECTED로 나가고 revertedAt이 찬다(옛 앱이 모르는 상태를 대기로 읽기 때문이다). status=REVERTED로 물으면 되돌린 제안들이 그 모양으로 나간다. CORRECTED는 대기 중인 새 일정 제안을 AI 대화에서 고쳐 말해 고친 제안이 새로 생긴 옛 제안이다 — correctedById가 새 제안을 가리키고, 수락·무시할 수 없으며(409 PROPOSAL_ALREADY_RESOLVED) 기본 목록(PENDING)에 나오지 않는다. 대화(GET /v1/ai-conversation)에는 상태를 가리지 않고 나온다. 대기 중인 변경(UPDATE) 제안은 targetAfter에 대상·고를 후보마다 반영한 뒤의 시작·끝·종일을 싣는다 — 서버가 반영과 같은 계산(일정 자신의 시간대, 종일 건너기, 여정 접기, 회차 예외)으로 센 값이라 카드는 이것을 그대로 그린다. 반복 계열은 occurrenceScope ALL(모든 회차에 반영했을 때 가리킨 회차의 모습)과 THIS(이번 회차만) 두 원소이고 occurrenceDate(바뀌기 전 원래 날짜)가 그 회차의 키다. 반영할 수 없으면 시각 대신 issue(ALL_DAY_TIME_SHIFT·END_BEFORE_START·OCCURRENCE_GONE·NOT_APPLICABLE)가 찬다. reviewReason CHANGE_UNCLEAR는 변경이 대상의 모양 때문에 애매해 물은 제안이고 까닭은 changeUnclearReason(END_BEFORE_START·SERIES_DATE_FIXED·OCCURRENCE_COLLIDES·ANNIVERSARY_TIME·MULTI_DAY_ALL_DAY_TIME·NO_TIME_GIVEN)이다 — 옛 앱은 일반 확인으로 그린다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<ScheduleProposalResponse> list(Jwt accessToken, ProposalStatus status);

    @Operation(
            summary = "제안 수락",
            description =
                    "제안을 확정 일정에 반영하고 제안을 ACCEPTED로 바꾼다. 반영된 일정과, 반영하지 못한 대상을 함께 돌려준다. 본문은 선택이다 — 보내지 않거나 categoryId가 null이면 무카테고리 일정이 되고, 보내면 그 카테고리로 만든다. reminderMinutesBefore는 시작 몇 분 전에 알릴지를 담은 목록이고 0은 시작 시각이다. 비우거나 보내지 않으면 알림 없이 만든다. 변경·취소·하위 작업은 targetScheduleIds로 대상을 여러 개 고를 수 있고 고른 전부에 같은 명령이 적용된다(단수 targetScheduleId는 예전 클라이언트용이며 곧 지운다). 서버가 대상을 정하지 못한 제안이면 targetCandidates 밖이어도 사용자 본인의 쓰기 가능한 일정(가져온 일정 제외)을 고를 수 있다. 그 밖의 id(없는 일정·남의 일정·가져온 일정)가 하나라도 섞이면 409이고 아무것도 반영되지 않는다. 서버가 이미 대상을 정한 제안에 선택을 보내도 409(code TARGET_ALREADY_CHOSEN)다. 하위 작업 제안에 할 일(TODO) 종류가 아닌 일정을 고르면 422(code TARGET_NOT_A_TODO)이고 제안은 PENDING으로 남는다 — 그 일정의 종류를 할 일로 바꾼 뒤 다시 수락한다. 일부 대상만 실패하면 나머지는 반영되고 실패한 것만 failures에 담겨 200으로 나간다. 대상이 전부 실패하면 그 사유가 그대로 오류로 나간다. 카테고리가 그 사용자의 것이 아니면 404이고 제안은 PENDING으로 남는다. 음수 오프셋은 400이다. checkStale을 true로 보내면(새 앱) 대상의 지금 시각이 찾을 때와 다를 때 반영하지 않고 409(code TARGET_CHANGED, details에 [{scheduleId, before{startAt,endAt,allDay}, now{…}}])로 알린다 — 제안은 PENDING으로 남고, 확인 뒤 checkStale 없이(또는 false로) 다시 보낸다. 보내지 않으면 지금처럼 반영된다. 반복 대상의 변경·취소는 occurrenceScope로 범위를 고른다(새 앱 1.8.0~): THIS면 그 회차 하나에만 반영한다 — 취소는 그 회차만 지우고(이미 지운 회차면 성공), 변경은 그 회차만 옮기거나(기준은 그 회차의 지금 시각) 이 회차만의 이름·장소를 둔다. 종류는 회차마다 둘 수 없어 다른 칸과 함께 오면 빼고 반영하고 종류만 온 변경이면 그 대상은 실패다. 회차는 서버가 찾을 때 고정한 날짜(응답의 occurrenceDate)이고, 고정하지 못한 대상(후보·검색에서 고른 일정)은 occurrenceDates{대상 id: 원래 날짜}로 보낸다 — 고정한 날짜와 다르면 409 OCCURRENCE_MISMATCH. 날짜를 보내지 않으면 서버가 제안 조건의 기간 안 첫 회차, 없으면 지금 이후 다음 회차(회차 예외 반영)로 정한다. 보낸 날짜가 언제나 이긴다. occurrenceScope가 없으면(옛 앱) ALL, 즉 계열 전체다 — 단 reviewReason CHANGE_UNCLEAR·changeUnclearReason SERIES_DATE_FIXED(반복 계열에 날짜를 못 박은 변경)는 없으면 THIS다(계열 전체로 옮기면 앞 회차가 사라진다). 계열 전체로 옮기려면 ALL을 보낸다 — 매주 계열을 날짜째 옮기면 요일과 따로 바꾼 회차도 같은 날 수만큼 옮겨 간다. 이번 회차부터 뒤로만(\"여기부터\") 바꾸는 범위는 없다. 반복이 아닌 대상에는 THIS가 와도 그 일정에 반영한다. THIS에 checkStale을 보내면 회차 단위로 견준다(details에 occurrenceDate, 그 회차가 지워졌으면 now 없이 occurrenceCancelled=true, 취소 제안이면 묻지 않고 성공). THIS로 지운 회차는 7일 되돌리기로 지우기 전 모습(없음·옮김·이름)으로 돌아간다.")
    @ApiResponse(
            responseCode = "200",
            description = "수락 성공. 일부 대상은 실패했을 수 있다(회차 실패 사유: 어느 회차인지 알 수 없어요 / 이미 지워진 회차예요 / 종류는 회차마다 바꿀 수 없어요)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안·카테고리이거나 존재하지 않음. 대상 일정이 전부 사라진 경우도 포함")
    @ApiResponse(
            responseCode = "409",
            description =
                    "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED — 다시 할 일이 없다)이거나, 고를 수 없는 대상을 골랐거나, 서버가 이미 정한 대상에 선택을 보냈거나(code TARGET_ALREADY_CHOSEN), 대상을 정하지 못한 변경·취소. checkStale을 보냈고 그사이 대상이 바뀌었다(code TARGET_CHANGED, details). occurrenceDates가 서버가 고정한 회차와 다르다(code OCCURRENCE_MISMATCH)")
    @ApiResponse(
            responseCode = "422",
            description = "하위 작업 제안에 할 일 종류가 아닌 일정을 골랐다(code TARGET_NOT_A_TODO). 이번 회차만(THIS) 수락에서 대상 전부가 회차에"
                    + " 반영되지 못했다(code OCCURRENCE_UNKNOWN·OCCURRENCE_GONE·OCCURRENCE_CATEGORY_ONLY). 제안은 PENDING 그대로다")
    ScheduleProposalAcceptResponse accept(Jwt accessToken, UUID id, AcceptScheduleProposalRequest request);

    @Operation(
            summary = "고쳐서 추가",
            description =
                    "새 일정 제안을 사용자가 고친 모양으로 수락한다(카드의 \"고쳐서 추가\"). 본문은 일정 만들기(POST /v1/schedules)와 같다 — 만들기 화면이 만든 그대로 보낸다(fromCalendarSync는 무시). 일정을 만들고 제안을 ACCEPTED로 바꾸는 것이 한 요청이다. 만든 일정은 제안의 원본으로 남는다(출처가 AI 요청으로 이어진다). courseStops가 있으면 여정과 코스를 한 트랜잭션으로 만들고, 코스가 여정 기간 밖이면 일정 만들기처럼 422다. 만들지 못하면 제안은 PENDING으로 남는다. 하위 작업은 일정 만들기처럼 만든 뒤 따로 붙인다.")
    @ApiResponse(responseCode = "200", description = "만든 일정(schedules 하나). failures는 늘 비어 있다")
    @ApiResponse(responseCode = "402", description = "메모가 요금제 한도를 넘었다(code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안·카테고리이거나 존재하지 않음")
    @ApiResponse(
            responseCode = "409",
            description = "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 새 일정 제안이 아니다(code NOT_EDITABLE)")
    @ApiResponse(
            responseCode = "422",
            description = "코스를 여정이 아닌 종류에 실었다(code NOT_ITINERARY), 코스가 기간 밖(code COURSE_STOP_OUT_OF_RANGE), 100곳을 넘김")
    ScheduleProposalAcceptResponse acceptEdited(
            Jwt accessToken, UUID id, ScheduleController.CreateScheduleRequest request);

    @Operation(
            summary = "고쳐서 반영",
            description =
                    "대상이 하나로 정해진 변경 제안을 사용자가 일정 수정 화면에서 고친 모양으로 수락한다(변경 카드의 \"수정하기\"). 본문과 적는 길은 일정 수정(PATCH /v1/schedules/{id})과 같다 — 함께 편집하는 일정은 소유자의 일정에, 종류·알림은 부른 사람의 것으로 적고, version이 있으면 그것으로 겹친 수정을 막는다. 제안이 말한 값은 쓰지 않는다(화면이 얹어 보낸다). 일정을 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 계열 전체를 고친다(이번 회차만은 받지 않는다).")
    @ApiResponse(responseCode = "200", description = "고친 일정(schedules 하나). failures는 늘 비어 있다")
    @ApiResponse(responseCode = "402", description = "메모가 소유자의 요금제 한도를 넘었다(code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(
            responseCode = "403",
            description = "보기만 가능한 일정이다(code SCHEDULE_VIEW_ONLY), readOnly 일정·근무표의 근무(code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다")
    @ApiResponse(
            responseCode = "409",
            description =
                    "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 변경 제안이 아니다(code NOT_EDITABLE), 그사이 다른 사람이 고쳤다(version)")
    ScheduleProposalAcceptResponse acceptEditedChange(
            Jwt accessToken, UUID id, ScheduleController.UpdateScheduleRequest request);

    @Operation(
            summary = "하위 작업 제안 고쳐서 반영",
            description =
                    "대상이 하나로 정해진 하위 작업 제안(ADD_STEPS·EDIT_STEPS)을 사용자가 하위 작업 편집 화면에서 고친 모양으로 수락한다(카드의 \"수정하기\"). 본문과 적는 길은 하위 작업 저장(PUT /v1/schedules/{id}/steps)과 같다 — titles가 화면의 차례대로 목록을 통째로 바꾸고, 체크와 줄 id는 제목을 따라 물려받는다. 함께 편집하는 일정은 소유자의 일정에 적고, 하위 작업을 가린 사람은 못 한다. 제안이 말한 줄은 쓰지 않는다(화면이 얹어 보낸다). 하위 작업을 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 닫힌 제안은 목록·대화에서 acceptedEdited=true로 읽힌다. 되돌리기(undo)는 없다 — 사람이 화면에서 직접 고친 것이다.")
    @ApiResponse(responseCode = "200", description = "고친 일정(schedules 하나, steps 포함). failures는 늘 비어 있다")
    @ApiResponse(responseCode = "400", description = "제목이 비었거나, 새로 쓴 제목이 글자 수를 넘음")
    @ApiResponse(
            responseCode = "403",
            description =
                    "보기만·체크만 가능한 자리(code SCHEDULE_VIEW_ONLY·SCHEDULE_CHECK_ONLY), 하위 작업을 가린 사람(code SCHEDULE_FIELD_HIDDEN), readOnly 일정(code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다")
    @ApiResponse(
            responseCode = "409",
            description =
                    "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 하위 작업 제안이 아니다(code NOT_EDITABLE)")
    @ApiResponse(responseCode = "422", description = "요금제 한도를 넘게 늘리려 함(code TOO_MANY_SCHEDULE_STEPS)")
    ScheduleProposalAcceptResponse acceptEditedSteps(
            Jwt accessToken, UUID id, ScheduleController.ReplaceStepsRequest request);

    @Operation(
            summary = "코스 고치기 제안 고쳐서 반영",
            description =
                    "대상이 하나로 정해진 코스 고치기 제안(EDIT_COURSE)을 사용자가 코스 편집 화면에서 고친 모양으로 수락한다(카드의 \"수정하기\"). 본문은 화면에서 더한 곳(added: 코스 한 줄 본문), 바꾼 곳(changed: {stopId, stop: 코스 한 줄 본문}, 통째로 바꾸며 메모도 보낸 값이 된다), 뺀 곳(removed: 줄 id)이다. 셋 다 비어도 된다. 한 트랜잭션에 쓰고 하나라도 어긋나면 아무것도 쓰지 않는다 — 규칙은 코스 입력과 같다: 더하는 곳과 날을 바꾸는 곳은 여정 기간 안, 글자 수 한도, 늘어날 때만 100곳 한도, 같은 줄을 두 번 바꾸면 400. 제안이 말한 고치기는 쓰지 않는다(화면이 얹어 보낸다). 코스를 고치고 제안을 ACCEPTED로 바꾸는 것이 한 요청이고, 고치지 못하면 제안은 PENDING으로 남는다. 닫힌 제안은 목록·대화에서 acceptedEdited=true로 읽힌다.")
    @ApiResponse(responseCode = "200", description = "고친 여정(schedules 하나, courseStops 포함). failures는 늘 비어 있다")
    @ApiResponse(responseCode = "400", description = "이름이 비었거나 글자 수를 넘음, 시각 모양이 틀림, 같은 줄을 두 번 바꿈")
    @ApiResponse(
            responseCode = "403",
            description =
                    "보기만·체크만 가능한 자리(code SCHEDULE_VIEW_ONLY·SCHEDULE_CHECK_ONLY), readOnly 일정(code SCHEDULE_READ_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음, 대상 일정이 사라졌다, 바꾸거나 뺄 줄이 그 여정에 없다")
    @ApiResponse(
            responseCode = "409",
            description =
                    "이미 수락하거나 거절한 제안(code PROPOSAL_ALREADY_RESOLVED), 대상이 하나로 정해진 코스 고치기 제안이 아니다(code NOT_EDITABLE)")
    @ApiResponse(
            responseCode = "422",
            description =
                    "여정이 아님(code NOT_ITINERARY), 여정 기간 밖의 날(code COURSE_STOP_OUT_OF_RANGE), 100곳을 넘김(code TOO_MANY_COURSE_STOPS)")
    ScheduleProposalAcceptResponse acceptEditedCourse(
            Jwt accessToken, UUID id, ScheduleProposalController.AcceptEditedCourseRequest request);

    @Operation(
            summary = "제안으로 지운 일정·고친 하위 작업 되돌리기",
            description =
                    "하위 작업 더하기·고치기(ADD_STEPS·EDIT_STEPS, 수동 수락·자동 반영 모두)는 그 일정의 하위 작업을 고치기 직전 목록으로 돌려놓는다(반복 일정이면 고친 회차의 체크도) — 단, 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤으면(줄·순서·체크, 반복 일정이면 어느 회차의 체크든) 거절한다(409 STEPS_CHANGED). 응답은 그 일정 하나다. 반영된 취소 제안(수동 수락·자동 반영 모두)은 지운 일정을 같은 id로 되살리고(지움 표시를 지운다 — 공유·모임·수정 기록이 붙은 채 돌아온다. 이번 회차만 지운 것이면 그 계열의 그 회차를 지우기 전 모습으로 돌려놓는다), 제안을 되돌린 상태로 옮긴다(응답의 status는 REJECTED, revertedAt이 찬다 — 옛 앱이 모르는 상태를 싣지 않는다). 본문은 없다. 외부 캘린더 짝은 따라오지 않는다(앱 동기화가 다시 내보낸다). 기한은 제안의 undoableUntil(반영 시각 + undo-window, 기본 7일)이다.")
    @ApiResponse(responseCode = "200", description = "되살린 일정들, 하위 작업이면 고친 일정 하나(schedules)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음, 하위 작업을 고친 일정이 사라졌다")
    @ApiResponse(
            responseCode = "409",
            description =
                    "기한이 지났다(code UNDO_EXPIRED), 되돌릴 수 없는 제안이다 — 취소·하위 작업이 아니거나 반영하지 않았거나 되돌릴 기록을 남기기 전에 반영했다(code NOT_UNDOABLE), 하위 작업이 그 뒤에 바뀌었다(code STEPS_CHANGED, message: 하위 작업이 그 뒤에 바뀌어 되돌릴 수 없어요.), 이미 되돌렸다(code ALREADY_REVERTED), 지운 모임 일정인데 모임이 끝났거나 일정 주인이 모임을 나갔다(code TEAM_SCHEDULE_NOT_RESTORABLE)")
    ScheduleProposalUndoResponse undo(Jwt accessToken, UUID id);

    @Operation(summary = "제안 거절", description = "제안을 REJECTED로 바꾼다. 일정은 만들지 않는다.")
    @ApiResponse(responseCode = "204", description = "거절 성공")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 제안이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "이미 수락하거나 거절한 제안 (code PROPOSAL_ALREADY_RESOLVED)")
    ResponseEntity<Void> reject(Jwt accessToken, UUID id);
}

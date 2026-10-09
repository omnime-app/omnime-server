package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.ChangeTimePollDeadlineRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.CreateTimePollRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.DecideTimePollRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollAnswerRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollListResponse;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Team time polls",
        description = "모임 일정 조율(시간 정하기) — 멤버의 가능한 시간 모으기: 만들기·모임별 목록·상세·답하기·참여 신청·지금 마감·마감 시각 바꾸기·" + "다시 알리기·정하기·취소")
public interface TeamTimePollApiSpec {

    @Operation(
            summary = "시간 투표 만들기",
            description = "멤버만, 진행 중인 모임만. 모으는 동안에는 일정을 만들지 않는다(캘린더·겹침·목록 어디에도 없다). categoryType은 PLAIN·"
                    + "ITINERARY만. unit=TIME(가능한 시간 windowStart~windowEnd 안의 30분 칸, durationMinutes는 30분 단위·가능한 시간"
                    + " 이하, windowEnd \"00:00\"은 자정) · DAY(하루 칸, durationDays 1~28, 후보 안에 그만큼 이어진 날). dateMode=DATES"
                    + "(dates 1~28일) · RANGE(rangeStart~rangeEnd 28일 이하). 날짜는 투표 timezone의 오늘이거나 뒤다. deadlineAt을 비우면"
                    + " 첫 날짜 전날 오후 9시(투표 시간대)이고, 지금보다 뒤·첫 후보 시작(TIME은 첫날의 windowStart, DAY는 첫날 0시)보다"
                    + " 앞이어야 한다. audience=ALL(기본)이면 지금 멤버 모두, SELECTED면 targetUserIds와 나에게 묻는다. myAnswer(내 답,"
                    + " PUT answer와 같은 모양)는 필수다. 물어본 사람이 나뿐이면 만들자마자 마감(status CLOSED, closeReason"
                    + " ALL_ANSWERED)이다. 나를 뺀 물어본 사람에게 \"민지 님이 ‘회식’의 되는 시간을 물어요\" 알림이 간다. 만든 투표의"
                    + " 상세를 돌려준다. 다른 날짜로 다시 물을 때는 replacesPollId에 옛 조율 id를 싣는다 — 같은 모임·내가 만든·모으는"
                    + " 중(OPEN)이거나 마감(CLOSED)한 것이어야 하고, 새 조율을 만드는 같은 트랜잭션에서 알림 없이 닫힌다(status CANCELED,"
                    + " closeReason REPLACED). 닫힌 옛 조율에는 확정 요청·닫힘 정기 알림이 가지 않는다. 새 조율이 실패하면 옛 조율도"
                    + " 그대로다.")
    @ApiResponse(responseCode = "201", description = "만들었다")
    @ApiResponse(
            responseCode = "400",
            description = "칸이 틀림 · 성격이 일정·여정이 아님 (code TIME_POLL_CATEGORY) · 28일 넘음 (TIME_POLL_RANGE_TOO_LONG) ·"
                    + " 날짜가 없거나 지났거나 거꾸로 (TIME_POLL_DATES_INVALID) · 가능한 시간·소요가 틀림"
                    + " (TIME_POLL_INVALID_WINDOW) · 마감이 틀림 (TIME_POLL_DEADLINE_INVALID) · 내 답 없음"
                    + " (TIME_POLL_CREATOR_ANSWER_REQUIRED) · 내 답이 칸도 없음도 아님 (TIME_POLL_ANSWER_INVALID) · 후보 밖 칸"
                    + " (TIME_POLL_CELL_OUTSIDE) · 고른 멤버 없음·멤버 아님·나 자신 (TEAM_SCHEDULE_TARGETS_EMPTY ·"
                    + " TEAM_SCHEDULE_TARGET_NOT_MEMBER · TEAM_SCHEDULE_TARGET_IS_CREATOR) · 시간대 이름이 틀림")
    @ApiResponse(responseCode = "402", description = "메모가 요금제 한도를 넘음 (code SCHEDULE_NOTES_LIMIT)")
    @ApiResponse(responseCode = "404", description = "멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "후보 날짜가 모임이 끝나는 때를 넘음 (code TEAM_SCHEDULE_AFTER_END, details[{teamEndsAt}]) · replacesPollId가"
                    + " 없거나 다른 모임·남의 것이거나 이미 확정·취소·닫힘 (TIME_POLL_REPLACE_INVALID)")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    ResponseEntity<TimePollResponse> create(Jwt accessToken, UUID teamId, CreateTimePollRequest request);

    @Operation(
            summary = "모임의 시간 투표 목록",
            description = "모임 화면 \"시간 모으는 중\" 칸. 이 모임에서 내가 물어본 사람인 투표 중 모으는 중(OPEN)·마감(CLOSED)인 것과,"
                    + " 그만두었거나(CANCELED) 닫힌(EXPIRED) 지 하루가 안 된 것. 다시 물어 닫힌 조율(closeReason REPLACED)은 누구에게도"
                    + " 내지 않는다(상세는 열린다). 그리고 내가 물어본 사람이 아니어도 참여를 신청할 수 있는"
                    + " 투표(audience SELECTED·applyOpen·OPEN) — 그 줄은 myAnswer가 null이고 canApply가 true다(POST apply로 들어온다)."
                    + " 마감이 이른 차례. 줄마다 myAnswer(PENDING·AVAILABLE·NONE, 물어본 사람이 아니면 null)·canApply·"
                    + "answeredCount/memberCount(만든 사람 포함)·deadlineAt. 끝난 모임도 볼 수 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    TimePollListResponse list(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "시간 투표 상세",
            description = "물어본 사람만. 설정(days는 후보 날짜 전부), 내 답(myAnswer·mySlotStarts·myDays), 고른 수, myBusy(후보 기간 안"
                    + " 내 일정 구간 — 회차마다 한 줄과 그 이름 title, 할 일·취소 제외, 겹침과 같은 규칙. 하루 종일은 그날 0시~다음 날 0시). 만든 사람에게만 pending"
                    + "(아직 안 고른 사람)과 cellCounts(칸별 가능한 사람, 1명 이상인 칸만)·remindedAt·remindableAt(다시 알릴 수 있게"
                    + " 되는 때, 지금 되면 null)·targets(만들 때 고른 멤버 — 다시 묻기 폼을 채운다. audience ALL이면 빈 목록, 참여 신청한"
                    + " 사람과 지금 모임에 없는 사람은 빠진다)이 있고 다른 사람에게는 null이다. 마감한(CLOSED) 투표의 만든 사람에게는"
                    + " recommendations(추천 시간 많아야 3개: 걸리는 시간 내내 가능한 사람이 많은 차례, 같으면 이른 시작. 가능한 사람이"
                    + " 없는 묶음은 빠진다. 줄마다 TIME은 startAt·endAt, DAY는 firstDay·lastDay, availableCount·available·partial(일부만"
                    + " 가능한 사람). 마감 뒤 안 고른 사람은 안 됨으로 센다)가 있다. 정했으면 scheduleId·decidedAt. 시각은 투표 시간대의"
                    + " 오프셋으로 낸다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    TimePollResponse get(Jwt accessToken, UUID pollId);

    @Operation(
            summary = "참여 신청",
            description = "모임 멤버만. 고른 멤버(audience SELECTED)에게 묻고 신청을 받는(applyOpen) 모으는 중(OPEN) 투표에 승인 없이"
                    + " 바로 물어본 사람으로 들어간다(아직 고르지 않음). 목록 줄의 canApply가 true인 투표다. 이미 물어본 사람이면 아무것도"
                    + " 바꾸지 않고 상세를 그대로 돌려준다. 알림은 없다. 들어간 뒤의 상세를 돌려준다 — 이어서 PUT answer로 고른다.")
    @ApiResponse(responseCode = "200", description = "들어갔다(이미 물어본 사람이었어도 200)")
    @ApiResponse(responseCode = "404", description = "없거나 그 모임 멤버가 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description =
                    "모으는 중이 아님 (code TIME_POLL_CLOSED) · 멤버 모두에게 묻거나 신청을 받지 않는 투표" + " (TIME_POLL_APPLY_NOT_ALLOWED)")
    TimePollResponse apply(Jwt accessToken, UUID pollId);

    @Operation(
            summary = "되는 시간 고르기",
            description = "물어본 사람만, 모으는 중일 때만. 답을 통째로 갈아 끼운다: TIME 투표는 slotStarts(30분 칸 시작 시각), DAY 투표는"
                    + " days(날), 또는 none: true(되는 때가 없어요). 마감 전까지 몇 번이고 고칠 수 있다. 이 답으로 모두 골랐으면 그 자리에서"
                    + " 마감한다(status CLOSED, closeReason ALL_ANSWERED). 답한 뒤의 상세를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "저장했다")
    @ApiResponse(
            responseCode = "400",
            description = "칸도 none도 아니거나 둘 다 (code TIME_POLL_ANSWER_INVALID) · 후보 밖 칸 (TIME_POLL_CELL_OUTSIDE)")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "모으는 중이 아님 (code TIME_POLL_CLOSED)")
    TimePollResponse answer(Jwt accessToken, UUID pollId, TimePollAnswerRequest request);

    @Operation(
            summary = "지금 마감하기",
            description = "만든 사람만, 모으는 중(OPEN)일 때만. status CLOSED, closeReason EARLY가 된다. 아직 고르지 않은 사람은 불참으로"
                    + " 세고 그 사람들에게 \"‘회식’ 응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요.\" 알림이 간다. 마감한 뒤의 상세(추천"
                    + " 포함)를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "마감했다")
    @ApiResponse(responseCode = "403", description = "만든 사람이 아님 (code TIME_POLL_NOT_OWNER)")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "모으는 중이 아님 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)")
    TimePollResponse close(Jwt accessToken, UUID pollId);

    @Operation(
            summary = "마감 시각 바꾸기",
            description = "만든 사람만, 모으는 중(OPEN)일 때만. deadlineAt은 지금보다 뒤, 첫 후보 시작보다 앞이어야 한다. 날짜·시간은"
                    + " 바꾸지 않는다(바꾸려면 취소하고 새로 묻는다). 알림은 없다. 바꾼 뒤의 상세를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "바꿨다")
    @ApiResponse(responseCode = "400", description = "마감이 틀림 (code TIME_POLL_DEADLINE_INVALID)")
    @ApiResponse(responseCode = "403", description = "만든 사람이 아님 (code TIME_POLL_NOT_OWNER)")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "모으는 중이 아님 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)")
    TimePollResponse changeDeadline(Jwt accessToken, UUID pollId, ChangeTimePollDeadlineRequest request);

    @Operation(
            summary = "다시 알리기",
            description = "만든 사람만, 모으는 중(OPEN)일 때만, 하루(24시간)에 한 번. 아직 고르지 않은 사람(상세의 pending)에게"
                    + " \"‘회식’에 가능한 시간을 골라 주세요. 10월 14일 오후 9시에 마감해요.\" 알림이 간다(시각은 받는 사람 시간대)."
                    + " 알린 뒤의 상세(remindedAt·remindableAt)를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "알렸다")
    @ApiResponse(responseCode = "403", description = "만든 사람이 아님 (code TIME_POLL_NOT_OWNER)")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "하루가 안 지남 (code TIME_POLL_REMIND_TOO_SOON, details[{nextRemindAt}]) · 모으는 중이 아님"
                    + " (TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)")
    TimePollResponse remind(Jwt accessToken, UUID pollId);

    @Operation(
            summary = "정하기",
            description = "만든 사람만, 마감한(CLOSED) 투표만. TIME 투표는 startAt(30분 칸 시작, 그 날 가능한 시간 안에 소요 시간이"
                    + " 들어가야 한다), DAY 투표는 startDay(후보 안에서 소요 일수만큼 이어진 날의 첫날) 하나만 보낸다 — 추천 밖도 된다."
                    + " 모임 일정을 만든다: 이름·장소·메모(description)·미리 알림·성격·누구에게·신청 받기는 투표에서 옮기고, TIME은"
                    + " startAt부터 소요 시간만큼, DAY는 첫날부터 소요 일수만큼 하루 종일이다(투표 시간대). 그 묶음의 칸을 전부 칠한"
                    + " 사람은 바로 참여(myPlace PARTICIPANT), 나머지 물어본 사람은 불참(myPlace DECLINED — \"참여로 바꾸기\"가 열려"
                    + " 있다)이다. 참여 요청 알림은 없고, 만든 사람을 뺀 물어본 사람 모두(불참 포함)에게 \"‘회식’이 10월 15일 오후"
                    + " 7시~9시로 확정됐어요.\" 알림이 간다(data.type team_schedule_changed, scheduleId). participantsCanEdit(참여자도"
                    + " 수정할 수 있어요)는 만들 일정의 설정이고 비우면 false다(모임 일정 만들기와 같다). 정한 뒤의 상세(status"
                    + " DECIDED, scheduleId)를 돌려준다.")
    @ApiResponse(responseCode = "200", description = "정했다")
    @ApiResponse(
            responseCode = "400",
            description = "후보 밖이거나 startAt·startDay가 투표 단위와 맞지 않음 (code TIME_POLL_DECISION_OUTSIDE)")
    @ApiResponse(responseCode = "403", description = "만든 사람이 아님 (code TIME_POLL_NOT_OWNER)")
    @ApiResponse(
            responseCode = "404",
            description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND) · 모임을 나감 (TEAM_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "아직 모으는 중 (code TIME_POLL_NOT_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED) · 취소했거나 닫힘"
                    + " (TIME_POLL_CLOSED) · 모임이 끝나는 때보다 뒤 (TEAM_SCHEDULE_AFTER_END)")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    TimePollResponse decide(Jwt accessToken, UUID pollId, DecideTimePollRequest request);

    @Operation(
            summary = "일정 조율 취소",
            description = "만든 사람만, 모으는 중(OPEN)·마감(CLOSED)일 때만. status CANCELED가 되고 기록은 남는다 — 모임 목록에 하루 동안"
                    + " 보인다. 만든 사람을 뺀 물어본 사람에게 \"민지 님이 ‘회식’ 일정 조율을 취소했어요.\" 알림이 간다.")
    @ApiResponse(responseCode = "204", description = "취소했다")
    @ApiResponse(responseCode = "403", description = "만든 사람이 아님 (code TIME_POLL_NOT_OWNER)")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "이미 취소했거나 닫힘 (code TIME_POLL_CLOSED) · 이미 정함 (TIME_POLL_ALREADY_DECIDED)")
    ResponseEntity<Void> cancel(Jwt accessToken, UUID pollId);
}

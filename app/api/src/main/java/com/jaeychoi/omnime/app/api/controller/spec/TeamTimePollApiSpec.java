package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.CreateTimePollRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollAnswerRequest;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollListResponse;
import com.jaeychoi.omnime.app.api.controller.TeamTimePollController.TimePollResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Team time polls", description = "모임 일정 시간 정하기 — 멤버의 되는 시간 모으기: 만들기·모임별 목록·상세·답하기")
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
                    + " 상세를 돌려준다.")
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
            description = "후보 날짜가 모임이 끝나는 때를 넘음 (code TEAM_SCHEDULE_AFTER_END, details[{teamEndsAt}])")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    ResponseEntity<TimePollResponse> create(Jwt accessToken, UUID teamId, CreateTimePollRequest request);

    @Operation(
            summary = "모임의 시간 투표 목록",
            description = "모임 화면 \"시간 모으는 중\" 칸. 이 모임에서 내가 물어본 사람인 투표 중 모으는 중(OPEN)·마감(CLOSED)인 것과,"
                    + " 그만두었거나(CANCELED) 닫힌(EXPIRED) 지 하루가 안 된 것. 마감이 이른 차례. 줄마다 myAnswer(PENDING·"
                    + "AVAILABLE·NONE)·answeredCount/memberCount(만든 사람 포함)·deadlineAt. 끝난 모임도 볼 수 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "멤버가 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    TimePollListResponse list(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "시간 투표 상세",
            description = "물어본 사람만. 설정(days는 후보 날짜 전부), 내 답(myAnswer·mySlotStarts·myDays), 고른 수, myBusy(후보 기간 안"
                    + " 내 일정 구간 — 할 일·취소 제외, 겹침과 같은 규칙. 하루 종일은 그날 0시~다음 날 0시). 만든 사람에게만 pending"
                    + "(아직 안 고른 사람)과 cellCounts(칸별 가능한 사람, 1명 이상인 칸만)가 있고 다른 사람에게는 null이다. 시각은"
                    + " 투표 시간대의 오프셋으로 낸다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 물어본 사람이 아님 (code TIME_POLL_NOT_FOUND)")
    TimePollResponse get(Jwt accessToken, UUID pollId);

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
}

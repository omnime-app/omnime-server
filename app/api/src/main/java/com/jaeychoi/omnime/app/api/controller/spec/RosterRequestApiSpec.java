package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.AskCreatedResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.AskListItem;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.AskRequest;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.AskResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.MemberRequestBody;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.MyRequestResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.RemindResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.RequestStatusResponse;
import com.jaeychoi.omnime.app.api.controller.RosterRequestController.RequestSubmission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Roster requests",
        description = "근무표 신청 받기 — 열기·닫기, 멤버의 신청(안 돼요·휴무 희망·원해요), 모임장의 신청 현황·다시 알리기, 물어보기."
                + " 상태: DRAFT --open-requests--> REQUESTING --(마감 정기 작업 | close-requests: 계산이 저절로 실린다)--> CHOOSING"
                + " --choose--> EDITING --publish--> PUBLISHED. 계산은 Roster solve."
                + " 남의 신청은 모임장만 본다. 신청 화면은 그 근무표의 근무할 멤버만 — 근무하지 않는 모임 멤버에게는 없는 근무표다"
                + " (404 ROSTER_NOT_FOUND). 알림 data.type: 열기·마감 하루 전·다시 알리기·마감 바뀜은 roster_requests {rosterId, teamId}, 물어보기는"
                + " 물어본 사람에게 roster_ask {askId, rosterId, teamId}(앱은 GET /v1/roster-asks/{askId}를 연다), 물어보기 답은 모임장에게"
                + " roster_ask_answered {rosterId, teamId, askId, status: accepted|declined, date, shiftId}(모임장은 물어보기 시트를 열 수 없다 — 근무표를"
                + " 연다).")
public interface RosterRequestApiSpec {

    String OWNER_ERRORS = " 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.";

    @Operation(
            summary = "신청 받기 시작",
            description =
                    """
                    만드는 중(DRAFT)인 신청 받기 근무표를 받는 중(REQUESTING)으로. /start와 같은 사전 점검을 지나야 한다(409
                    ROSTER_PRECHECK_FAILED + details). 마감은 지금보다 뒤, 첫날 0시(근무표 시간대)보다 앞이어야 한다. 근무할 멤버(모임장
                    빼고)에게 "{모임} {근무표} 신청을 받고 있어요. {M월 d일(E) HH:mm}까지 신청해 주세요."(열쇠
                    team:roster:{id}:requests-open:{user}). 이미 받는 중이면 그대로 돌려준다(알림 없음).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "근무표 전체(status REQUESTING)")
    @ApiResponse(responseCode = "400", description = "ROSTER_INVALID_DEADLINE · ROSTER_TIMEZONE_REQUIRED")
    @ApiResponse(
            responseCode = "409",
            description =
                    "ROSTER_NOT_REQUESTS_MODE(직접 배정) · ROSTER_NOT_CHANGEABLE(만드는 중이 아니다) · ROSTER_PRECHECK_FAILED")
    RosterResponse openRequests(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "지금 근무표 만들기(신청 닫기)",
            description = "받는 중(REQUESTING)을 마감 전에 닫고 대안 고르기(CHOOSING)로. 보내지 않은 사람은 모든 날이 괜찮은 것으로 본다."
                    + " 닫으면 계산(대안 다섯, FULL)이 저절로 실린다(Q4) — 신청 때문에 그날 칸을 채울 사람이 모자라면 계산하지 않고"
                    + " outcome SHORTAGE인 계산을 적는다(화면 4-1 ②). 계산 중·실패는 근무표 상태가 아니라 GET /solve-runs/latest가 말한다."
                    + " 이미 닫았으면 그대로 돌려준다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "근무표 전체(status CHOOSING)")
    @ApiResponse(responseCode = "409", description = "ROSTER_NOT_REQUESTS_MODE · ROSTER_NOT_REQUESTING")
    RosterResponse closeRequests(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "내 신청 보기",
            description = "그 근무표의 근무할 멤버(모임장도 근무하면)만, 신청을 연 뒤(REQUESTING·EDITING·PUBLISHED)에만."
                    + " open은 지금 보낼 수 있는지(받는 중이고 마감 전). limits는 근무 규칙의 신청 상한 — 휴무 희망 최대(조건이 꺼져 있으면"
                    + " 기간 일수), 안 돼요 최대(값이 비었으면 기간의 절반). 보내지 않았으면 request.days가 비고 submittedAt이 없다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND)")
    MyRequestResponse getMyRequest(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "내 신청 보내기·고치기",
            description =
                    """
                    신청을 통째로 바꾼다 — 받는 중이고 마감 전에만. 서버가 다시 본다: 날짜는 기간 안·한 날에 하나, 원해요(SHIFT_WISH)는
                    근무표에 있는 shiftId가 있어야 하고 다른 표시는 shiftId가 없어야 한다, 휴무 희망·안 돼요 수는 상한 안(details
                    [{limit}]), desiredShiftCount 0~기간 일수, note 200자. 보낸 때(submittedAt)가 적힌다.
                    """)
    @ApiResponse(responseCode = "200", description = "보낸 신청")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT · ROSTER_INVALID_REQUEST ·"
                            + " ROSTER_TOO_MANY_OFF_WISHES · ROSTER_TOO_MANY_UNAVAILABLE · ROSTER_INVALID_DESIRED_SHIFT_COUNT ·"
                            + " ROSTER_REQUEST_NOTE_TOO_LONG")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND · TEAM_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "마감됐다 (ROSTER_REQUESTS_CLOSED)")
    MyRequestResponse submitMyRequest(Jwt accessToken, UUID rosterId, RequestSubmission request);

    @Operation(
            summary = "신청 현황(모임장)",
            description = "지금 근무할 멤버마다 보낸 때와 표시별 수·원하는 근무 수·하고 싶은 말. 모임장은 차단 관계여도 이름·사진을 본다."
                    + " 임시 멤버도 줄에 든다(guest=true, userId = memberId, 이름은 근무표의 이름) — 모임장이 대신 입력하고"
                    + " submittedCount·memberCount에 세지 않는다(\"아직\" 수에 들지 않는다)."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "409", description = "직접 배정 근무표 (ROSTER_NOT_REQUESTS_MODE)")
    RequestStatusResponse getRequestStatus(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "한 멤버의 신청(모임장)",
            description = "보내지 않았으면 빈 신청이다. 임시 멤버는 userId 자리에 근무 멤버 번호를 보낸다(대신 입력 화면이 지금 신청을 읽는다)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "근무할 멤버가 아니다 (ROSTER_NOT_ROSTER_MEMBER)")
    @ApiResponse(responseCode = "409", description = "직접 배정 근무표 (ROSTER_NOT_REQUESTS_MODE)")
    MemberRequestBody getMemberRequest(Jwt accessToken, UUID rosterId, UUID userId);

    @Operation(
            summary = "아직 안 한 멤버에게 다시 알리기",
            description = "받는 중이고 마감 전에만. 보내지 않은 근무할 회원 멤버(모임장·임시 멤버 빼고)에게 \"{모임} {근무표} 신청을 기다리고 있어요."
                    + " {마감}까지 신청해 주세요.\" — 한 사람에게 하루(근무표 시간대의 날) 한 번(열쇠"
                    + " team:roster:{id}:requests-remind:{yyyy-MM-dd}:{user}). remindedCount는 이번에 알린 수다."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "알린 수")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_NOT_REQUESTS_MODE · ROSTER_NOT_REQUESTING · ROSTER_REQUESTS_CLOSED")
    RemindResponse remindRequests(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "임시 멤버의 신청 대신 입력(모임장)",
            description = "멤버의 신청 보내기(PUT /requests/me)와 같은 입력·검사로 임시 멤버의 신청을 통째로 바꾼다 — 모임장만, 임시 멤버만, 받는 중이고"
                    + " 마감 전에만. 대신 입력하지 않은 임시 멤버는 보내지 않은 멤버처럼 모든 날이 괜찮은 것으로 계산한다. 임시 멤버에게는 알림이 없다."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "바꾼 신청")
    @ApiResponse(
            responseCode = "400",
            description = "근무하는 이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST) · 신청 보내기와 같은 검사"
                    + " (ROSTER_INVALID_REQUEST · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT ·"
                    + " ROSTER_TOO_MANY_OFF_WISHES · ROSTER_TOO_MANY_UNAVAILABLE · ROSTER_INVALID_DESIRED_SHIFT_COUNT ·"
                    + " ROSTER_REQUEST_NOTE_TOO_LONG)")
    @ApiResponse(
            responseCode = "409",
            description = "ROSTER_NOT_REQUESTS_MODE · 받는 중이 아니거나 마감됨(ROSTER_REQUESTS_CLOSED)")
    MemberRequestBody submitGuestRequest(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "임시 멤버의 근무 멤버 번호") UUID memberId,
            RequestSubmission request);

    @Operation(
            summary = "물어보기",
            description =
                    """
                    다듬기·게시 뒤 편집·대안 고르기(CHOOSING — 부족한 칸의 "다시 묻기")에서, 근무할 멤버 한 사람에게 칸 하나(date·shiftId·positionId)를 맡아 줄 수 있는지 묻는다. 날은 기간
                    안, 근무·포지션은 근무표에 있고 그 사람이 할 수 있어야 한다. 그 사람에게 "{모임} {M월 d일(E)} {근무} {포지션}을 맡아 줄 수
                    있나요?"(data.type roster_ask {askId, rosterId, teamId}, 열쇠 team:roster:{id}:ask:{askId}). 같은 칸(사람·날·근무)에 대기 중인 물어보기가 있으면 그것을 돌려준다(알림 없음).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "201", description = "물어보기(status PENDING)")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION ·"
                            + " ROSTER_POSITION_NOT_ALLOWED")
    @ApiResponse(
            responseCode = "409",
            description = "다듬기·게시 뒤 편집·대안 고르기가 아니다 (ROSTER_NOT_EDITING) · 게시된 근무표의 지난날이다" + " (ROSTER_DAY_PASSED)")
    ResponseEntity<AskCreatedResponse> askMember(Jwt accessToken, UUID rosterId, AskRequest request);

    @Operation(
            summary = "물어보기 목록(모임장)",
            description = "최근 것부터. status PENDING·ACCEPTED·DECLINED·CANCELLED." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<AskListItem> listAsks(Jwt accessToken, UUID rosterId);

    @Operation(summary = "내게 온 물어보기", description = "물어본 사람만 본다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "내게 온 것이 아니거나 근무표가 없다 (ROSTER_ASK_NOT_FOUND)")
    AskResponse getAsk(Jwt accessToken, UUID askId);

    @Operation(
            summary = "물어보기 수락",
            description = "대기 중일 때 한 번. 그 칸이 다듬기 revision에 직접 고친 칸(MANUAL)으로 들어간다(조건 무시 표시 없이, 그날 다른"
                    + " 근무는 그대로) — 게시된 근무표면 다음 게시에 간다. 대안 고르기(CHOOSING)면 같은 요청 안에서 대안 다섯 계산(FULL)이 저절로"
                    + " 실린다(화면 4-1 ② \"응답이 오면 다시 계산\") — 수락한 칸은 직접 고친 칸 남기기로 고정되고, 아직 부족한 칸이 있으면"
                    + " 풀지 않고 outcome SHORTAGE로 남은 부족을 다시 적는다. 끝나면 모임장에게 roster_run 알림. 다듬기·게시 뒤 편집에서는 칸만"
                    + " 넣는다. 그날의 \"안 돼요\"는 신청에서 빠진다. 모임장에게 \"{이름}님이 {M월 d일} {근무}를"
                    + " 맡기로 했어요.\"(data.type roster_ask_answered, status accepted, 열쇠 team:roster:{id}:ask:{askId}:accepted) 그 사람이 근무표에서 빠졌거나 근무표가 다듬기·대안 고르기 밖이거나 그날이 지났으면(게시된 근무표의 지난날) 물어보기를 닫고"
                    + " (CANCELLED) 409다.")
    @ApiResponse(responseCode = "200", description = "답한 물어보기")
    @ApiResponse(responseCode = "404", description = "ROSTER_ASK_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "이미 답했거나 닫혔다 (ROSTER_ASK_CLOSED)")
    AskResponse acceptAsk(Jwt accessToken, UUID askId);

    @Operation(
            summary = "물어보기 거절",
            description = "대기 중일 때 한 번. 모임장에게 \"{이름}님이 {M월 d일} {근무}를 맡기 어렵대요.\"(data.type roster_ask_answered,"
                    + " status declined, 열쇠 team:roster:{id}:ask:{askId}:declined)")
    @ApiResponse(responseCode = "200", description = "답한 물어보기")
    @ApiResponse(responseCode = "404", description = "ROSTER_ASK_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "이미 답했거나 닫혔다 (ROSTER_ASK_CLOSED)")
    AskResponse declineAsk(Jwt accessToken, UUID askId);
}

package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterController.AssignmentsRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.CellCandidatesResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.DayDemandBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.DayDemandRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterCheckResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterCreateRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterMemberBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterMemberRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPrecheckResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.WaiverRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Rosters",
        description = "모임 근무표 — 만들기·근무할 멤버·특정 날 인원·직접 배정·다듬기 경고·칸 후보·사전 점검. 지금은 모임장만 쓰고 본다"
                + "(게시 전 근무표는 모임장만 본다). 신청 받기·계산·게시는 아직 없다")
public interface RosterApiSpec {

    String OWNER_ERRORS = " 403 TEAM_OWNER_ONLY · 404 TEAM_NOT_FOUND · 410 TEAM_ENDED(바꾸기만)는 모임 화면과 같다.";

    @Operation(summary = "모임의 근무표 목록", description = "기간이 늦은 것부터. 지운 것은 빠진다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<RosterSummaryResponse> listRosters(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "근무표 만들기",
            description =
                    """
                    고른 근무 규칙(templateId)을 복사해 든다 — 틀을 고쳐도 이 근무표는 그대로다. 만드는 중(DRAFT)에서 시작한다.
                    직접 배정(DIRECT)은 POST /start로 다듬기(EDITING)에 들어가고, 신청 받기(REQUESTS)는 지금은 저장만 된다.
                    title 1~50자, 기간 최대 62일(endDate 포함). requestDeadline은 신청 받기에서만.
                    근무할 멤버(members)는 모임 멤버만, 포지션은 규칙에 있는 것만, weeklyMaxDays 0~7. **근무표당 20명, 멤버 × 기간 일수
                    1,240까지**(설정값). 특정 날 인원(dayDemands)은 기간 안, 0~99(0이면 그날 그 칸은 근무 없음).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "201", description = "만든 근무표 전체")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_TITLE_BLANK · ROSTER_TITLE_TOO_LONG · ROSTER_PERIOD_ORDER · ROSTER_PERIOD_TOO_LONG ·"
                    + " ROSTER_MEMBER_LIMIT · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_DUPLICATE_MEMBER ·"
                    + " ROSTER_INVALID_WEEKLY_MAX · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL ·"
                    + " ROSTER_REQUEST_DEADLINE_NOT_ALLOWED · ROSTER_RULES_UNKNOWN_SHIFT · ROSTER_RULES_UNKNOWN_POSITION ·"
                    + " ROSTER_RULES_POSITION_REQUIRED")
    @ApiResponse(responseCode = "404", description = "그 모임에 없는 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)")
    ResponseEntity<RosterResponse> createRoster(Jwt accessToken, UUID teamId, RosterCreateRequest request);

    @Operation(
            summary = "근무표 전체",
            description = "복사해 든 규칙, 근무할 멤버, 특정 날 인원, 다듬기 revision(draftRevision = publishedRevision + 1)의 배정."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 지운 근무표 (code ROSTER_NOT_FOUND)")
    RosterResponse getRoster(Jwt accessToken, UUID rosterId);

    @Operation(summary = "근무표 지우기", description = "지움 표시만 한다. 게시 전이라 멤버 캘린더에 닿는 것이 없다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "204", description = "지웠다")
    @ApiResponse(responseCode = "404", description = "없거나 이미 지운 근무표 (code ROSTER_NOT_FOUND)")
    ResponseEntity<Void> deleteRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "다듬기 시작(직접 배정의 \"다음\")",
            description = "만드는 중(DRAFT) → 다듬기(EDITING). 이미 다듬기면 그대로 돌려준다. 사전 점검의 부족은 막지 않는다(앱이 보여 준다)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "근무표 전체")
    @ApiResponse(
            responseCode = "409",
            description = "신청 받기 근무표 (code ROSTER_REQUESTS_NOT_AVAILABLE) · 이미 지난 상태 (ROSTER_NOT_CHANGEABLE)")
    RosterResponse startRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "근무할 멤버 넣기·바꾸기",
            description = "만드는 중·다듬기에서. 없으면 넣고(다듬기에서 넣으면 joined ADDED_LATER), 있으면 포지션·한 주 최대만 바꾼다. 상한(20명·"
                    + "멤버 × 일수 1,240)은 근무표를 잠그고 센다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "넣은 멤버")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_MEMBER_LIMIT · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_INVALID_WEEKLY_MAX ·"
                            + " ROSTER_RULES_UNKNOWN_POSITION")
    @ApiResponse(responseCode = "409", description = "만드는 중·다듬기가 아님 (code ROSTER_NOT_CHANGEABLE)")
    RosterMemberBody putRosterMember(Jwt accessToken, UUID rosterId, UUID userId, RosterMemberRequest request);

    @Operation(summary = "근무할 멤버 빼기", description = "그 사람의 다듬기 칸이 빈 칸이 된다(부족 경고로)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "204", description = "뺐다")
    @ApiResponse(responseCode = "400", description = "근무할 멤버가 아님 (code ROSTER_NOT_ROSTER_MEMBER)")
    @ApiResponse(responseCode = "409", description = "만드는 중·다듬기가 아님 (code ROSTER_NOT_CHANGEABLE)")
    ResponseEntity<Void> removeRosterMember(Jwt accessToken, UUID rosterId, UUID userId);

    @Operation(
            summary = "특정 날 인원 바꾸기",
            description = "그날의 칸(shiftId × positionId, count 0~99)을 통째로 바꾼다. 비우면 그날은 근무 규칙 그대로다. 근무 규칙(틀)은"
                    + " 바뀌지 않는다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "그날의 특정 날 인원")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL · ROSTER_RULES_UNKNOWN_SHIFT ·"
                            + " ROSTER_RULES_UNKNOWN_POSITION · ROSTER_RULES_POSITION_REQUIRED")
    @ApiResponse(responseCode = "409", description = "만드는 중·다듬기가 아님 (code ROSTER_NOT_CHANGEABLE)")
    List<DayDemandBody> replaceRosterDayDemand(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "그날(yyyy-MM-dd)") LocalDate date,
            DayDemandRequest request);

    @Operation(
            summary = "칸 칠하기(직접 배정)",
            description =
                    """
                    다듬기(EDITING)에서만. days의 칸(사람 × 날)마다 그 사람의 그날을 통째로 바꾼다 — shifts가 비면 그날 쉰다. 여러 칸을
                    한 번에 받고, 칠한 뒤의 경고(GET /warnings와 같은 모양)를 돌려준다. 쓰는 곳은 다듬기 revision이고 출처는 MANUAL이다.
                    할 수 없는 포지션은 받지 않는다(400). 조건을 어기는 칸은 받고 경고로 보인다 — waived=true로 넣으면(조건 무시하고 추가)
                    그 칸이 든 어김은 허용됨이다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "칠한 뒤의 경고")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL ·"
                    + " ROSTER_POSITION_NOT_ALLOWED · ROSTER_TOO_MANY_CHANGES · ROSTER_RULES_UNKNOWN_SHIFT ·"
                    + " ROSTER_RULES_UNKNOWN_POSITION · ROSTER_RULES_POSITION_REQUIRED")
    @ApiResponse(responseCode = "409", description = "다듬기가 아님 (code ROSTER_NOT_EDITING)")
    RosterCheckResponse assignRosterShifts(Jwt accessToken, UUID rosterId, AssignmentsRequest request);

    @Operation(
            summary = "이번만 허용",
            description = "있는 칸(userId·date·shiftId)에 허용 표시를 붙이거나(waived=true) 뗀다. 없는 칸은 건너뛴다. 허용된 칸이 든 조건 어김은"
                    + " 회색 \"허용됨\"이고 openWarnings에서 빠진다. 부족 경고는 허용할 수 없다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "바꾼 뒤의 경고")
    @ApiResponse(responseCode = "409", description = "다듬기가 아님 (code ROSTER_NOT_EDITING)")
    RosterCheckResponse waiveRosterCells(Jwt accessToken, UUID rosterId, WaiverRequest request);

    @Operation(
            summary = "다듬기 경고",
            description =
                    """
                    부족(shortages: 날·근무·포지션마다 필요 인원보다 적은 칸. 필요 인원은 특정 날 인원 → 근무 규칙의 평일·주말 숫자, 공휴일은
                    holidayMode)과 반드시 지킬 근무 조건의 어김(violations: kind, 누구·언제·어느 칸, limit·actual, waived). "되도록"은
                    경고하지 않고 사람마다 합계(tallies)로만 보인다. 이번 근무표 안만 센다 — 앞뒤 근무표를 잇는 것은 게시가 생긴 뒤.
                    한 주는 월~일이고, 한 주 최소는 기간 안에 온전히 든 주만 본다. 개인 한 주 최대(weeklyMaxDays)는 늘 반드시다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    RosterCheckResponse rosterWarnings(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "칸 후보(바꿔 줄 사람)",
            description =
                    """
                    부족 경고 시트·칸 꾹 누르기. 그 칸(날 × 근무 × 포지션)에 넣을 수 있는 근무할 멤버를 넷으로 가른다 — CAN_ADD(그날 쉬고
                    포지션 가능, 넣어도 새 어김 없음, 근무 수 적은 차례) · SWAP(그날 다른 근무에서 옮겨 오면 새 어김이 없고, 비는 칸이
                    모자라게 되면 바로 채울 사람(fillers)이 있음) · IGNORE_CONDITIONS(넣으면 어기는 조건 breaks) · CANNOT(포지션 불가).
                    이미 그 근무에 든 사람은 빠진다. "안 돼요"·"휴무 희망"은 신청이 생기면 더한다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description =
                    "기간 밖 (ROSTER_DATE_OUTSIDE_PERIOD) · ROSTER_RULES_UNKNOWN_SHIFT · ROSTER_RULES_UNKNOWN_POSITION ·"
                            + " ROSTER_RULES_POSITION_REQUIRED")
    CellCandidatesResponse rosterCandidates(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "그날(yyyy-MM-dd)") LocalDate date,
            @Parameter(description = "근무 시간대 id") String shiftId,
            @Parameter(description = "포지션 id. 포지션 없는 근무 규칙이면 비운다") String positionId);

    @Operation(
            summary = "사전 점검",
            description =
                    """
                    배정하기 전에 숫자로 보이는 부족(화면 4-1 ①). 셋 다 필요조건만 본다 — 모자라면 어떻게 짜도 모자라지만 통과했다고 짤 수
                    있다는 뜻은 아니다. weeks: 주마다 필요한 근무 수 vs 멤버들의 한 주 최대 합(하루 한 근무가 꺼져 있으면 하루 근무 시간대
                    수만큼). positions: 포지션마다 가장 많이 필요한 날의 인원 vs 할 수 있는 사람, 가장 빠듯한 주의 필요 수 vs 할 수 있는 사람의
                    한 주 최대 합. nights: 달마다 필요한 야간 수 vs 야간을 할 수 있는 사람 × 한 달 최대 야간(기간 안 날 수까지).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    RosterPrecheckResponse rosterPrecheck(Jwt accessToken, UUID rosterId);
}

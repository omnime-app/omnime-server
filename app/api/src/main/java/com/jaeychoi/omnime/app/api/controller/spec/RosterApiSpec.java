package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.RosterController.AssignmentsRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.CellCandidatesResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.ConversionPreviewResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.DayDemandBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.DayDemandRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.GuestConversionRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.GuestEntry;
import com.jaeychoi.omnime.app.api.controller.RosterController.GuestPairsRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.MyRosterSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.PublishedCellsRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.PublishedCellsResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.PublishedRosterResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterCardsResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterCheckResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterCreateRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterMemberBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterMemberRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPersonBody;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPrecheckResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPublishRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterPublishResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterSummaryResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.RosterUpdateRequest;
import com.jaeychoi.omnime.app.api.controller.RosterController.TodayShiftsResponse;
import com.jaeychoi.omnime.app.api.controller.RosterController.WaiverRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(
        name = "Rosters",
        description = "모임 근무표 — 만들기·근무할 멤버·특정 날 인원·직접 배정·다듬기 경고·칸 후보·사전 점검·게시. 게시 전 근무표는"
                + " 모임장만 쓰고 본다. 게시된 근무표(전체 표·오늘 근무·내 근무)는 모임장과 그 근무표의 근무할 멤버만 본다 —"
                + " 근무하지 않는 모임 멤버에게는 없는 근무표다(404 ROSTER_NOT_FOUND). 신청 받기는 Roster requests, 계산은 Roster solve")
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
                    직접 배정(DIRECT)은 POST /start로 다듬기(EDITING)에 들어가고, 신청 받기(REQUESTS)는 POST /open-requests로 신청을 연다.
                    title 1~50자, 기간 최대 62일(endDate 포함). requestDeadline은 신청 받기에서만, 반드시 — 지금보다 뒤, 첫날 0시(근무표
                    시간대)보다 앞(400 ROSTER_INVALID_DEADLINE). timezone(IANA)은 신청 받기에 반드시(400 ROSTER_TIMEZONE_REQUIRED)이고
                    근무표의 고정 시간대가 된다 — 게시도 이것을 쓴다(직접 배정도 보내면 그때 정한다).
                    근무할 멤버(members)는 모임 멤버만, 포지션은 규칙에 있는 것만, weeklyMaxDays 0~7. **근무표당 20명, 멤버 × 기간 일수
                    1,240까지**(설정값 — 앱은 GET /v1/me/plan의 limits.maxRosterMembers·maxRosterPeriodDays·maxRosterMemberDays로 읽는다). 특정 날 인원(dayDemands)은 기간 안, 0~99(0이면 그날 그 칸은 근무 없음).
                    location(100자)·notes(일정 메모 한도)·reminderMinutesBefore(일정 미리 알림 범위)는 게시하면 근무 일정에 실린다.
                    임시 멤버(guests — 이름 1~20자, 서로 겹치지 않음)는 상한에 함께 든다. 근무 규칙의 근무 짝은 둘 다 근무할 멤버인 것만 담기고,
                    guestPairs(임시 멤버가 든 짝 — 사람은 userId 또는 같은 요청의 guestName, 하나 이상이 임시 멤버)가 그 뒤에 붙는다(합쳐 20개).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "201", description = "만든 근무표 전체")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_TITLE_BLANK · ROSTER_TITLE_TOO_LONG · ROSTER_PERIOD_ORDER · ROSTER_PERIOD_TOO_LONG ·"
                    + " ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_DUPLICATE_MEMBER ·"
                    + " ROSTER_INVALID_WEEKLY_MAX · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL ·"
                    + " ROSTER_REQUEST_DEADLINE_NOT_ALLOWED · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION ·"
                    + " ROSTER_LOCATION_TOO_LONG · ROSTER_NOTES_TOO_LONG · ROSTER_INVALID_REMINDER · ROSTER_INVALID_DEADLINE ·"
                    + " ROSTER_TIMEZONE_REQUIRED · ROSTER_INVALID_TIMEZONE · ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG ·"
                    + " ROSTER_DUPLICATE_GUEST_NAME · ROSTER_NOT_ROSTER_MEMBER(짝의 사람) · ROSTER_RULES_INVALID_PAIR ·"
                    + " ROSTER_RULES_TOO_MANY_PAIRS")
    @ApiResponse(responseCode = "404", description = "그 모임에 없는 근무 규칙 (code ROSTER_TEMPLATE_NOT_FOUND)")
    ResponseEntity<RosterResponse> createRoster(Jwt accessToken, UUID teamId, RosterCreateRequest request);

    @Operation(
            summary = "근무표 전체",
            description = "복사해 든 규칙, 근무할 멤버, 특정 날 인원, 다듬기 revision(draftRevision = publishedRevision + 1)의 배정."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 지운 근무표 (code ROSTER_NOT_FOUND)")
    RosterResponse getRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "근무표 지우기",
            description = "지움 표시만 한다. 게시된 근무표면 그 근무표가 만든 근무 일정(멤버 캘린더의 근무)도 모두 함께 지움 표시한다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "204", description = "지웠다")
    @ApiResponse(responseCode = "404", description = "없거나 이미 지운 근무표 (code ROSTER_NOT_FOUND)")
    ResponseEntity<Void> deleteRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "다듬기 시작(직접 배정의 \"다음\")",
            description = "만드는 중(DRAFT) → 다듬기(EDITING). 이미 다듬기면 그대로 돌려준다. **사전 점검에서 모자람이 하나라도 있으면"
                    + " 막는다**(서버가 같은 산수로 다시 센다 — 앱이 버튼을 꺼 두는 것을 믿지 않는다)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "근무표 전체")
    @ApiResponse(
            responseCode = "409",
            description = "신청 받기 근무표 — POST /open-requests를 쓴다 (code ROSTER_REQUESTS_NOT_AVAILABLE) · 이미 지난 상태"
                    + " (ROSTER_NOT_CHANGEABLE) ·"
                    + " 사전 점검 모자람 (ROSTER_PRECHECK_FAILED, details[0]는 GET /precheck와 같은 모양)")
    RosterResponse startRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "근무할 멤버 넣기·바꾸기",
            description =
                    "만드는 중·대안 고르기(CHOOSING — 신청 때문에 부족한 칸을 멤버를 더해 푼다)·다듬기·게시 뒤 편집(PUBLISHED)에서. 없으면 넣고(다듬기에서 넣으면 joined ADDED_LATER), 있으면 포지션·한 주"
                            + " 최대만 바꾼다. 모임을 떠나 left로 남은 줄이면 되살린다(다음 게시에 \"올라왔어요\"). 상한(20명·멤버 × 일수 1,240)은"
                            + " 지금 근무하는 멤버로 근무표를 잠그고 센다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "넣은 멤버")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_NOT_TEAM_MEMBER · ROSTER_INVALID_WEEKLY_MAX ·"
                            + " ROSTER_UNKNOWN_POSITION")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    RosterMemberBody putRosterMember(Jwt accessToken, UUID rosterId, UUID userId, RosterMemberRequest request);

    @Operation(
            summary = "근무할 멤버 빼기",
            description =
                    "만드는 중·대안 고르기·다듬기·게시 뒤 편집(PUBLISHED)에서. 그 사람의 다듬기 칸이 빈 칸이 된다(부족 경고로). 게시된 적이 있는 근무표면 지난날(근무표 시간대의 오늘보다 앞선 날)의"
                            + " 칸은 남는다 — 줄은 left=true·removed=true(이름은 그대로, \"근무표에서 빠짐\")로 남고 오늘부터의 칸만 빈다(이미 빠진"
                            + " 줄이면 그대로). 그 사람이 나중에 모임을 떠나면 removed=false(\"탈퇴한 멤버\")가 된다. 다시 넣으면 둘 다 거짓. 그리고 그 사람의 앞으로 근무를 바로"
                            + " 지우고 \"빠졌어요\"를 알린다(열쇠 team:roster:{id}:rev:{n}:removed:{user} — 다시 넣어 같은 revision을 게시하면"
                            + " \"올라왔어요\"가 간다)."
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "204", description = "뺐다")
    @ApiResponse(responseCode = "400", description = "근무할 멤버가 아님 (code ROSTER_NOT_ROSTER_MEMBER)")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    ResponseEntity<Void> removeRosterMember(Jwt accessToken, UUID rosterId, UUID userId);

    @Operation(
            summary = "임시 멤버 넣기",
            description = "가입하지 않은 사람을 이 근무표에만 이름으로 넣는다(임시 멤버). 근무할 멤버 넣기와 같은 상태(만드는 중·대안 고르기·다듬기·게시 뒤 편집)에서,"
                    + " 상한(근무표 20명·멤버 × 일수)에 회원 멤버와 함께 든다 — 모임 멤버 한도에는 들지 않는다. 이름은 앞뒤 빈칸을 뗀 1~20자이고 이"
                    + " 근무표의 임시 멤버끼리 겹치지 않는다(회원 멤버와 같은 이름은 된다). 게시된 근무표에서 뺀 같은 이름의 임시 멤버가 빠진 줄로 남아"
                    + " 있으면 그 줄을 되살린다. 임시 멤버에게는 캘린더 일정·알림·근무 바꾸기·물어보기가 없다. 응답의 userId는 근무 멤버 번호(memberId와"
                    + " 같다)이고 guest=true."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "201", description = "넣은 임시 멤버")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG · ROSTER_DUPLICATE_GUEST_NAME ·"
                    + " ROSTER_MEMBER_LIMIT(details[0].limit = 상한) · ROSTER_MEMBER_DAYS_LIMIT · ROSTER_INVALID_WEEKLY_MAX ·"
                    + " ROSTER_UNKNOWN_POSITION")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    ResponseEntity<RosterMemberBody> addRosterGuest(Jwt accessToken, UUID rosterId, GuestEntry request);

    @Operation(
            summary = "임시 멤버 고치기",
            description = "이름·가능한 포지션·주간 최대 근무일수를 통째로 바꾼다. 들어온 때(joined)는 그대로다. 같은 상태 규칙." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "고친 임시 멤버")
    @ApiResponse(
            responseCode = "400",
            description = "근무하는 이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST) ·"
                    + " ROSTER_GUEST_NAME_BLANK · ROSTER_GUEST_NAME_TOO_LONG · ROSTER_DUPLICATE_GUEST_NAME · ROSTER_INVALID_WEEKLY_MAX ·"
                    + " ROSTER_UNKNOWN_POSITION")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    RosterMemberBody editRosterGuest(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "임시 멤버의 근무 멤버 번호") UUID memberId,
            GuestEntry request);

    @Operation(
            summary = "임시 멤버 빼기",
            description = "근무할 멤버 빼기와 같은 길이다. 게시 전이면 줄·칸·신청·그 사람이 든 근무 짝이 사라진다. 게시된 적이 있으면 줄은 left=true·removed=true(이름"
                    + " 그대로)로 남아 지난날의 칸만 남고 오늘부터의 칸이 빈다. 캘린더 일정·알림은 없다."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "204", description = "뺐다")
    @ApiResponse(
            responseCode = "400",
            description =
                    "이 근무표의 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 회원 멤버임(ROSTER_NOT_GUEST — DELETE /members/{userId}로)")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    ResponseEntity<Void> removeRosterGuest(
            Jwt accessToken, UUID rosterId, @Parameter(description = "임시 멤버의 근무 멤버 번호") UUID memberId);

    @Operation(
            summary = "회원으로 전환해 보기",
            description = "임시 멤버를 이 모임 멤버로 전환하면 어떻게 되는지 — 쓰지 않는다. 확인 창의 수: 오늘 이후 근무 수(upcomingShifts, 게시됐으면"
                    + " 캘린더에 추가하고 알림), 이전 근무 수(pastShifts, 기록으로 함께 옮김), 대상 회원의 게시된 앞뒤 근무표와 이어 세면 새로 생기는 조건"
                    + " 위반(violations). 전환은 violations 수를 seenViolations로 보낸다. 막는 규칙은 전환과 같다."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "전환해 본 결과")
    @ApiResponse(
            responseCode = "400",
            description = "근무하는 임시 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER · ROSTER_NOT_GUEST) · 대상이 모임 멤버가 아님"
                    + "(ROSTER_NOT_TEAM_MEMBER) · 대상이 이미 이 근무표에 있음 — 빠진 줄 포함(ROSTER_ALREADY_ROSTER_MEMBER)")
    @ApiResponse(responseCode = "409", description = "근무표 기간이 끝남(ROSTER_ENDED) · 근무표를 계산하는 중(ROSTER_SOLVING)")
    ConversionPreviewResponse previewRosterGuestConversion(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "임시 멤버의 근무 멤버 번호") UUID memberId,
            @Parameter(description = "전환받을 모임 멤버의 회원 번호") UUID targetUserId);

    @Operation(
            summary = "회원으로 전환",
            description = "임시 멤버를 이 근무표에 없는 모임 멤버로 전환한다(한 트랜잭션). 근무 멤버 번호(memberId)는 그대로이고 칸·신청·근무 짝은 고치지"
                    + " 않는다 — 임시 멤버 이름은 사라지고 그 회원의 칸이 된다. 근무표 마지막 날까지(신청 받는 중 포함) 된다. 게시된 근무표면 오늘(근무표"
                    + " 시간대) 이후 칸만 그 회원의 캘린더에 근무 일정을 만들고 알림을 한 번 보낸다(오늘 이후 근무가 없으면 알리지 않는다). 이전 칸은 기록만"
                    + " 옮긴다. 게시 전이면 일정·알림이 없다. 새로 생기는 조건 위반은 seenViolations와 같아야 하고, 그 칸에는 forced(조건 어김) 표시가 남는다."
                    + " 근무 규칙에서 그 회원이 든 짝 중 상대도 지금 근무할 회원 멤버인 것을 다시 담는다. 같은 요청을 다시 보내면 아무것도 하지 않고 지금"
                    + " 근무표를 준다(알림도 다시 가지 않는다)."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "전환한 뒤의 근무표")
    @ApiResponse(
            responseCode = "400",
            description = "근무하는 임시 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER · ROSTER_NOT_GUEST) · 대상이 모임 멤버가 아님"
                    + "(ROSTER_NOT_TEAM_MEMBER) · 대상이 이미 이 근무표에 있음 — 빠진 줄 포함(ROSTER_ALREADY_ROSTER_MEMBER)")
    @ApiResponse(
            responseCode = "409",
            description = "근무표 기간이 끝남(ROSTER_ENDED) · 근무표를 계산하는 중(ROSTER_SOLVING) · 새로 생기는 조건 위반 수가"
                    + " seenViolations와 다름(ROSTER_CONVERSION_UNCONFIRMED — details에 지금 위반, 다듬기 경고의 violations와 같은 모양)")
    RosterResponse convertRosterGuest(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "임시 멤버의 근무 멤버 번호") UUID memberId,
            GuestConversionRequest request);

    @Operation(
            summary = "임시 멤버가 든 근무 짝 바꾸기",
            description = "임시 멤버가 든 짝 전부를 보낸 것으로 통째로 바꾼다 — 이 근무표에만 저장된다. 회원끼리 짝은 바뀌지 않는다(근무 규칙에서 정한다). 보낸 짝마다"
                    + " 하나 이상이 임시 멤버여야 하고, 사람은 userId(회원) 또는 memberId(근무 멤버 번호)로 지금 근무할 멤버만 가리킨다. 회원끼리 짝 뒤에"
                    + " 보낸 차례대로 붙고, 합쳐 20개까지. 같은 상태 규칙."
                    + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "바꾼 뒤의 근무표(rules.pairs)")
    @ApiResponse(
            responseCode = "400",
            description = "근무할 멤버가 아님(ROSTER_NOT_ROSTER_MEMBER) · 임시 멤버가 없는 짝·사람이 없거나 같음·기간 거꾸로"
                    + " (ROSTER_RULES_INVALID_PAIR) · 20개 넘음(ROSTER_RULES_TOO_MANY_PAIRS)")
    @ApiResponse(responseCode = "409", description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE)")
    RosterResponse replaceRosterGuestPairs(Jwt accessToken, UUID rosterId, GuestPairsRequest request);

    @Operation(
            summary = "특정 날 인원 바꾸기",
            description = "만드는 중·대안 고르기(CHOOSING — 신청 때문에 부족한 날의 인원을 줄여 푼다)·다듬기·게시 뒤 편집(PUBLISHED)에서."
                    + " 그날의 칸(shiftId × positionId, count 0~99)을 통째로 바꾼다. 비우면 그날은 근무 규칙 그대로다. 근무 규칙(틀)은"
                    + " 바뀌지 않는다. 게시된 적이 있는 근무표의 지난날(근무표 시간대의 오늘보다 앞선 날)은 바꾸지 않는다(409"
                    + " ROSTER_DAY_PASSED) — 오늘은 바꿀 수 있다." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "그날의 특정 날 인원")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_INVALID_COUNT · ROSTER_DUPLICATE_CELL · ROSTER_UNKNOWN_SHIFT ·"
                            + " ROSTER_UNKNOWN_POSITION")
    @ApiResponse(
            responseCode = "409",
            description = "만드는 중·대안 고르기·다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_CHANGEABLE) · 지난날 (code ROSTER_DAY_PASSED)")
    List<DayDemandBody> replaceRosterDayDemand(
            Jwt accessToken,
            UUID rosterId,
            @Parameter(description = "그날(yyyy-MM-dd)") LocalDate date,
            DayDemandRequest request);

    @Operation(
            summary = "칸 칠하기(직접 배정)",
            description =
                    """
                    다듬기(EDITING)나 게시 뒤 편집(PUBLISHED)에서. days의 칸(사람 × 날)마다 그 사람의 그날을 통째로 바꾼다 — shifts가 비면
                    그날 쉰다. 여러 칸을 한 번에 받고, 칠한 뒤의 경고(GET /warnings와 같은 모양)를 돌려준다. 쓰는 곳은 다듬기 revision이고
                    출처는 MANUAL이다. 할 수 없는 포지션은 받지 않는다(400). 모임을 떠난(left) 줄에는 칠할 수 없다(400
                    ROSTER_NOT_ROSTER_MEMBER). 조건을 어기는 칸은 받고 경고로 보인다 — forced=true(조건 무시하고 추가)는 칸에 "조건 어김"
                    표시만 남기고 그 어김은 경고·게시 확인 수에 그대로 든다. 허용(waived)은 POST /assignments/waivers로만 정한다.
                    그 멤버가 그날 "안 돼요"를 냈으면 forced=true여도 넣지 않는다(400 ROSTER_MEMBER_UNAVAILABLE) — 그 칸은 물어보기
                    수락으로만 채운다. 휴무 희망·원해요는 막지 않는다(되도록 — 합계의 신청 반영으로 보인다).
                    게시된 적이 있는 근무표에서 지난날(근무표 시간대의 오늘보다 앞선 날)이 하나라도 든 요청은 통째로 409 ROSTER_DAY_PASSED다
                    — 오늘은 바꿀 수 있다. 이번만 허용(/assignments/waivers)은 지난날에도 된다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "칠한 뒤의 경고")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL ·"
                    + " ROSTER_POSITION_NOT_ALLOWED · ROSTER_TOO_MANY_CHANGES · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION ·"
                    + " ROSTER_MEMBER_UNAVAILABLE")
    @ApiResponse(
            responseCode = "409",
            description = "다듬기·게시 뒤 편집이 아님 (code ROSTER_NOT_EDITING) · 지난날이 들었다 (code ROSTER_DAY_PASSED)")
    RosterCheckResponse assignRosterShifts(Jwt accessToken, UUID rosterId, AssignmentsRequest request);

    @Operation(
            summary = "게시본의 칸 바꾸기",
            description =
                    """
                    게시된 근무표에서 칸 바꾸기 카드의 [수정하기]로 연 다듬기의 [저장] — 그 칸만 게시본에 바로 반영하고 바뀐 사람에게만 알린다(카드를
                    누를 때와 같은 동작·같은 검사). 모임장이 다듬던 다른 칸은 초안에 남는다. 같은 사람 × 날을 초안에서 이미 다르게 고쳐 뒀으면 초안은
                    그대로 두고 draftKept가 참이다. removed는 지금 게시본에 있는 칸이어야 하고, added는 칠하기와 같은 검사(근무할 멤버·기간·
                    근무·포지션·‘안 돼요’·겹침)를 지난다. 지난날(근무표 시간대의 오늘보다 앞선 날)이 하나라도 들면 통째로 409 ROSTER_DAY_PASSED.
                    반드시 지킬 조건을 어기면 forced가 참일 때만 반영하고 어기는 칸에 "조건 어김" 표시가 남는다(어김은 경고 수에 그대로 든다).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "반영한 결과와 다듬기 경고")
    @ApiResponse(
            responseCode = "400",
            description = "ROSTER_NOT_ROSTER_MEMBER · ROSTER_DATE_OUTSIDE_PERIOD · ROSTER_DUPLICATE_CELL ·"
                    + " ROSTER_POSITION_NOT_ALLOWED · ROSTER_TOO_MANY_CHANGES · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION ·"
                    + " ROSTER_MEMBER_UNAVAILABLE")
    @ApiResponse(
            responseCode = "409",
            description = "게시되지 않은 근무표 (code ROSTER_NOT_PUBLISHED) · 지난날이 들었다 (code ROSTER_DAY_PASSED) ·"
                    + " 그사이 근무표가 바뀌었다 (code ROSTER_CELLS_CHANGED) · 조건을 어기는데 forced가 아니다 (code"
                    + " ROSTER_EDIT_BREAKS_CONDITIONS, details = 어김 줄)")
    PublishedCellsResponse editPublishedCells(Jwt accessToken, UUID rosterId, PublishedCellsRequest request);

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
                    경고하지 않고 사람마다 합계(tallies)로만 보인다. 근무표 경계: 같은 모임의 게시된 다른 근무표에서 같은 사람이 한 근무를 함께
                    센다 — 연속 근무·근무 사이 휴식·야간 뒤 휴식은 앞뒤 근무표로 잇고, 한 주(월~일)·한 달 야간은 근무표를 가로질러 센다.
                    어김은 이 근무표의 칸으로만 알린다. 다듬는 중인 다른 근무표는 세지 않는다. 한 주 최소는 온전한 주만 본다(다른 게시된
                    근무표가 나머지 날을 덮으면 온전하다). 개인 한 주 최대(weeklyMaxDays)는 늘 반드시다. 모임을 떠난(left) 멤버의 지난 칸은
                    필요 인원에만 센다. 신청: "안 돼요"를 낸 날에는 칸이 생기지 않는다(칠하기가 막는다). 휴무 희망·원해요는 경고가 아니라
                    tallies의 requestsMet·requestsTotal·unmet[{date, kind, shiftId — 원해요만}]으로 보인다.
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
                    모자라게 되면 바로 채울 사람(fillers)이 있음) · IGNORE_CONDITIONS(넣으면 어기는 조건 breaks — 그날 휴무 희망을 냈으면
                    OFF_WISH) · CANNOT(reason POSITION_NOT_ALLOWED, 또는 그날 "안 돼요"면 reason UNAVAILABLE·askable true — 물어보기
                    POST /asks로 묻는다). 이미 그 근무에 든 사람은 빠진다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(
            responseCode = "400",
            description = "기간 밖 (ROSTER_DATE_OUTSIDE_PERIOD) · ROSTER_UNKNOWN_SHIFT · ROSTER_UNKNOWN_POSITION")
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
                    days: 신청 때문에 생긴 부족(화면 4-1 ②) — 날마다 칸마다 필요 인원(needed) vs "안 돼요"가 아니고 그 포지션을 할 수 있는
                    근무할 멤버(available). days는 shortage에 들지 않는다(다음 단계를 막지 않는다).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    RosterPrecheckResponse rosterPrecheck(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "근무표 게시",
            description =
                    """
                    다듬기 revision(publishedRevision + 1)을 게시한다. 게시 뒤 편집도 같은 길이다 — 칸 바꾸기·멤버 넣고 빼기는 게시된
                    근무표(PUBLISHED)에서도 되고 다음 revision에 쓰이며, 다시 게시하면 두 revision의 차이만 멤버 캘린더에 반영된다.
                    **허용되지 않은 경고가 있으면 confirmedOpenWarnings에 확인 창이 보여 준 수를 실어야 한다** — 서버가 다시 센 수와
                    다르면(그사이 다듬기가 바뀌었다) 409이고 details[0].openWarnings가 지금 수다. 경고가 없으면 비워도 된다.
                    timezone(IANA)은 처음 게시에만 필요하고 그 뒤로는 바뀌지 않는다(근무 시각을 이 시간대로 읽는다).
                    칸 하나 = 그 멤버 한 사람만의 모임 일정(성격 PLAIN, 일정 응답의 team.shift에 근무 표시). 근무할 멤버(모임장 제외)에게
                    한 번씩 알림이 간다 — 처음 든 멤버 "올라왔어요", 근무가 바뀐 멤버 "바뀌었어요", 빠진 멤버 "빠졌어요". 알림은 일의
                    알림이라 차단 관계를 보지 않는다. 근무 일정에는 근무표의 장소·메모·미리 알림이 실린다. 그대로인 칸도 이어진 근무 일정이
                    지워졌으면(빠졌다 다시 든 멤버) 새로 만든다. removedShifts는 이 게시가 지운 것만 센다.
                    다시 게시할 때 지난날(근무표 시간대의 오늘보다 앞선 날)은 근무 일정을 만들지도 고치지도 지우지도 않고 "바뀌었어요"에도 들지
                    않는다 — 오늘이던 날에 고친 칸이 게시 전에 지난날이 되면 그날은 게시된 칸으로 돌아간다(확인 수는 모임장이 본 다듬기로 센다).
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "게시 결과")
    @ApiResponse(responseCode = "400", description = "ROSTER_TIMEZONE_REQUIRED · ROSTER_INVALID_TIMEZONE")
    @ApiResponse(
            responseCode = "409",
            description = "다듬기·게시 뒤 편집이 아니다 (ROSTER_NOT_PUBLISHABLE) · 경고 수 확인이 없거나 다르다"
                    + " (ROSTER_WARNINGS_UNCONFIRMED) · 근무가 모임이 끝나는 때보다 뒤 (TEAM_SCHEDULE_AFTER_END)")
    RosterPublishResponse publishRoster(Jwt accessToken, UUID rosterId, RosterPublishRequest request);

    @Operation(
            summary = "게시된 근무표 전체",
            description = "게시된 revision의 표. 모임장과 그 근무표의 근무할 멤버만 — 근무하지 않는 모임 멤버·빠진 멤버는 404."
                    + " 다듬는 중인 다음 revision은 보이지 않는다. 모임을 떠난 멤버는 members[]에 left=true·removed=false(이름·사진 없음 —"
                    + " \"탈퇴한 멤버\"), 게시된 근무표에서 모임장이 뺀 멤버는 left=true·removed=true(이름·사진·blocked는 빠지지 않은 줄과"
                    + " 같은 규칙 — \"근무표에서 빠짐\")로 남고 떠나기(빠지기) 전 날의 칸만 남는다. rules는 모임장에게 전부, 근무할 멤버에게는 positions·shifts·demand만(conditions·pairs"
                    + " 빈 목록)."
                    + " 사람 줄의 name·photoUrl은 근무할 멤버가 볼 때 차단 관계인 사람(어느 쪽이든)이면 비고 칸·사람 수는 그대로다 — 모임장에게는 늘 있다."
                    + " rules.swap(근무 바꾸기 묶음: enabled·ownerApproval·lockHours)은 모두에게 있다."
                    + " assignments[]에는 근무 바꾸기가 달린다 — swap {id, kind, status, counterpartId, counterpartName?}는 그 칸에 진행 중인"
                    + " 바꾸기(그 요청의 요청한 사람·상대·모임장에게만, counterpartName은 차단 관계면 빈다), swappedBy {id, kind,"
                    + " requesterId, targetId, appliedAt}는 근무 바꾸기로 바뀐 칸(\"바뀐 칸\" 테두리, 표를 보는 사람 모두에게).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND) · 모임이 보이지 않는다 (TEAM_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "모임장에게 아직 게시 전 (ROSTER_NOT_PUBLISHED)")
    PublishedRosterResponse getPublishedRoster(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "게시된 근무표의 하루 근무",
            description = "근무 시간대마다 그날 근무하는 사람. date를 비우면 근무하는 곳(근무표 시간대)의 오늘. 보는 사람은 게시된 근무표 전체와 같다."
                    + " 사람 줄의 name·photoUrl은 근무할 멤버가 볼 때 차단 관계인 사람(어느 쪽이든)이면 비고 칸·사람 수는 그대로다 — 모임장에게는 늘 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 근무표 (ROSTER_NOT_FOUND)")
    TodayShiftsResponse getRosterDay(
            Jwt accessToken, UUID rosterId, @Parameter(description = "볼 날(yyyy-MM-dd). 비면 오늘") LocalDate date);

    @Operation(
            summary = "내 근무 요약",
            description = "게시된 revision으로 센 내 근무 — 날 수·근무 시간(휴게 제외)·주말 날 수와 근무할 멤버 평균·야간 수, 신청 반영(requestsMet/"
                    + "requestsTotal — 휴무 희망·원해요)과 못 들어준 신청(unmet: date·kind·shiftId(원해요만)·reason — 서버가 만든 한 문장, 수만 말한다)."
                    + " 근무할 멤버만(모임장도 근무하지 않으면 404).")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "없거나 볼 수 없는 근무표, 근무할 멤버가 아니다 (ROSTER_NOT_FOUND)")
    MyRosterSummaryResponse getMyRosterSummary(Jwt accessToken, UUID rosterId);

    @Operation(
            summary = "모임 상세의 근무표 카드",
            description =
                    """
                    이 모임에서 보는 사람이 볼 근무표 카드. 서버가 보는 사람에 맞춰 고른다.
                    모임장: 지우지 않은 근무표 전부 — 만드는 중·다듬기는 openWarnings, 신청 받기는 memberCount·submittedCount·deadline
                    (requestDeadline과 같다),
                    게시됨은 오늘 근무(today)와 pendingSwapApprovals(승인을 기다리는 근무 바꾸기 수 — 0이면 "승인할 근무 바꾸기" 줄이 없다).
                    모임장도 근무하면 myNext·myWorkDays·myWeekendDays가 붙는다. 신청을 닫은 뒤에는 마지막 계산이
                    state를 정한다 — 대안 다섯(FULL) 계산이 대기·실행 중이면 SOLVING("근무표를 만들고 있어요…", 다듬기 중·게시 뒤의 다시 짜기도 —
                    게시된 근무표면 today 등 게시된 칸은 그대로 싣는다; 빈 칸만 채우기·WHAT_IF는 카드를 바꾸지 않는다),
                    대안을 찾았으면 CHOOSING·candidateCount, 못 찾았으면 SOLVE_FAILED·outcome(SHORTAGE·PROVEN_IMPOSSIBLE·TIMED_OUT, 계산이
                    터졌으면 없음).
                    근무할 멤버(떠나지 않은): 줄이 있는 근무표만 — 직접 배정은 게시 전에 보이지 않는다. 신청 받기는 마감 전이면
                    state REQUESTING·deadline(requestDeadline과 같다)·mySubmittedAt(보냈을 때만), 마감 뒤 게시 전이면 id·title·state(PREPARING)만. 게시됨은 myNext(지금 근무 중이면
                    ongoing, positionName 포함)·today·myWorkDays·myWeekendDays. 근무하지 않는 멤버: 빈 목록.
                    기간이 끝난 게시된 근무표는 목록에 없고 pastCount로만 센다. "오늘"은 근무표 시간대의 날이다.
                    today의 사람 줄은 근무할 멤버가 볼 때 차단 관계인 사람이면 name·photoUrl이 비고 headcount는 그대로다 — 모임장에게는 늘 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "모임이 보이지 않는다 (TEAM_NOT_FOUND)")
    RosterCardsResponse listRosterCards(Jwt accessToken, UUID teamId);

    @Operation(
            summary = "근무표 고치기(이름·장소·메모·미리 알림)",
            description =
                    """
                    지우지 않은 근무표면 어느 상태든. 비운 칸은 그대로 둔다 — 장소·메모를 지우려면 빈 글, 미리 알림을 끄려면 빈 목록.
                    title 1~50자, location 100자까지, notes는 일정 메모와 같은 한도(모임장의 요금제), reminderMinutesBefore는 일정 미리
                    알림과 같은 범위(분, 음수는 시작 뒤 — 하루까지). 이미 만든 근무 일정에는 다음 게시가 앞으로 근무에 옮긴다(이름·장소·메모는
                    늘, 미리 알림은 근무표의 미리 알림이 지난 게시와 달라졌을 때만 — 멤버가 자기 근무에서 바꾼 알림을 지킨다).
                    requestDeadline은 신청 받기 근무표가 만드는 중이거나 받는 중(마감 전)일 때만, 만들 때와 같은 검사(받는 중에도 지금보다
                    뒤면 앞당기거나 늦출 수 있다). 지금 모임장만 바꾼다 — 근무하는 멤버·넘긴 뒤의 옛 모임장은 403 TEAM_OWNER_ONLY, 모임 밖은
                    404 TEAM_NOT_FOUND. 상태·마감은 근무표를 잠근 뒤 다시 읽어 본다(마감에 닫는 정기 작업과 엇갈리지 않는다). 받는 중에
                    다른 값으로 옮기면 근무할 멤버(떠나지 않은, 바꾼 사람 빼고 — 이미 낸 사람도) 모두에게 커밋 뒤 한 통: "{모임} {근무표} 신청
                    마감이 11월 27일(금) 18:00로 바뀌었어요."(근무표 시간대), data {type: roster_requests, rosterId, teamId} — 누르면 내
                    신청. 열쇠 team:roster:{id}:requests-deadline:{새 마감 UTC 초}:{바꾼 시각 UTC 마이크로초}:{user} — 바꾸기 하나는 한
                    사람에게 한 번(다시 시도·두 번 커밋을 막는다). 앞서 알린 마감으로 되돌린 것은 다른 바꾸기라 다시 간다(A→B→C→B는 세 통).
                    근무표 알림이라 차단 관계를 보지 않는다. 만드는 중에 옮기거나 같은 값이면 보내지 않는다.
                    마감을 옮기면 "{모임} {근무표} 신청이 내일 마감돼요."는 새 마감 하루 전에 한 번 다시 간다(열쇠
                    team:roster:{id}:requests-due:{마감 UTC}:{user} — 같은 마감으로는 두 번 가지 않는다). 새 마감까지 하루가 안 남았으면
                    보내지 않는다 — 마감 바뀜 알림이 대신 알린다.
                    """
                            + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "고친 근무표 전체")
    @ApiResponse(
            responseCode = "400",
            description =
                    "ROSTER_TITLE_BLANK · ROSTER_TITLE_TOO_LONG · ROSTER_LOCATION_TOO_LONG · ROSTER_NOTES_TOO_LONG ·"
                            + " ROSTER_INVALID_REMINDER · ROSTER_INVALID_DEADLINE · ROSTER_REQUEST_DEADLINE_NOT_ALLOWED")
    @ApiResponse(responseCode = "404", description = "없거나 지운 근무표 (code ROSTER_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "신청 마감을 바꿀 수 없는 상태 (ROSTER_NOT_CHANGEABLE · 마감이 지났다 ROSTER_REQUESTS_CLOSED)")
    RosterResponse updateRoster(Jwt accessToken, UUID rosterId, RosterUpdateRequest request);

    @Operation(
            summary = "근무표에 넣을 수 있는 사람(모임장만)",
            description = "그 모임의 지금 멤버(모임장 포함), 모임장 먼저 그다음 이름 차례. 모임 멤버 목록과 달리 차단 관계인 사람의 이름·사진도"
                    + " 싣는다 — 모임장은 근무를 짜야 한다. blocked는 모임장이 차단한 사람이다(그래도 넣을 수 있다)." + OWNER_ERRORS)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    List<RosterPersonBody> listRosterPeople(Jwt accessToken, UUID teamId);
}

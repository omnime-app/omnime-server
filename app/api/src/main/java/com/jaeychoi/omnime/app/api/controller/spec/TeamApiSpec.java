package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamController.CreateTeamRequest;
import com.jaeychoi.omnime.app.api.controller.TeamController.CreateTeamResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.EditTeamRequest;
import com.jaeychoi.omnime.app.api.controller.TeamController.LeavePreviewResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.LeaveTeamRequest;
import com.jaeychoi.omnime.app.api.controller.TeamController.LeaveTeamResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.MyTeamsResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.RestoreTeamResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.TeamMemberResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.TeamResponse;
import com.jaeychoi.omnime.app.api.controller.TeamController.TransferOwnershipRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Teams", description = "모임 — 만들기·목록·상세·고치기·삭제·되살리기·나가기, 멤버")
public interface TeamApiSpec {

    @Operation(
            summary = "모임 만들기",
            description = "만든 사람이 모임장이 되고 초대 하나(7일)를 바로 만든다. 이름은 앞뒤 공백을 떼고 20자, 설명은 100자까지(화면에 보이는"
                    + " 글자로 센다 — 👨‍👩‍👧·🇰🇷도 한 글자). 공백·보이지 않는 글자만인 이름은 빈 이름. color는 필수, #RRGGBB(대문자로 저장). visibility는 비우면 PRIVATE(지금은 저장만 한다), joinPolicy는 비우면 APPROVAL."
                    + " endsAt·endPolicy는 함께 보내거나 함께 비운다. imageObjectKey는 POST /v1/assets/upload-url이 준 objectKey(내 사진만)."
                    + " 내 모임 수(신청 중 포함)가 한도면 402.")
    @ApiResponse(responseCode = "201", description = "만들었다. 모임 상세와 초대(url·code)")
    @ApiResponse(
            responseCode = "400",
            description = "칸이 규칙에 맞지 않음 (code TEAM_NAME_BLANK · TEAM_NAME_TOO_LONG · TEAM_DESCRIPTION_TOO_LONG ·"
                    + " TEAM_COLOR_INVALID · TEAM_END_INCOMPLETE · TEAM_ENDS_IN_PAST)")
    @ApiResponse(responseCode = "402", description = "내 모임 수가 한도 (code TEAM_LIMIT)")
    @ApiResponse(responseCode = "404", description = "내 사진이 아니거나 없는 objectKey")
    ResponseEntity<CreateTeamResponse> create(Jwt accessToken, CreateTeamRequest request);

    @Operation(
            summary = "내 모임 목록",
            description = "내가 모임장·멤버인 모임(들어온 차례) + 내가 남긴 기다리는 가입 신청 + {maxTeams, used}. 삭제 대기 중인 모임은 모임장에게만"
                    + " 보이고 그 줄에 purgeAt(완전 삭제 시각)이 있다. used는 진행·끝난 모임과 진행 중인 모임에 남긴 신청을 센다."
                    + " 줄마다 nextSchedule은 내 캘린더(내가 만들었거나 멤버인 일정, 기념일 포함)에 든 그 모임 일정 중 아직 끝나지 않은 가장"
                    + " 이른 회차다 — 진행 중인 회차도 들고, 반복은 회차 예외(옮김·지움)와 내가 빠진 회차를 따르며, 숨긴·취소한 일정은 빠진다."
                    + " 지금부터 92일 안에 없으면 null. pendingApplicationCount는 내가 관리하는 그 모임 일정에 기다리는 참여 신청 수다(없으면 0)."
                    + " 둘 다 읽을 때 센다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    MyTeamsResponse list(Jwt accessToken);

    @Operation(
            summary = "모임 상세",
            description = "멤버이면 누구나. 삭제 대기 중인 모임은 모임장만. pendingRequestCount는 모임장에게만 있다. imageUrl은 서버가 만든 만료"
                    + " 주소다(imageUrlExpiresAt까지). nextSchedule·pendingApplicationCount는 목록 줄과 같은 규칙으로 센다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    TeamResponse get(Jwt accessToken, UUID id);

    @Operation(
            summary = "모임 고치기",
            description = "모임장만. version 필수. 비운 칸은 그대로 — 설명은 빈 글로, 사진·끝나는 날은 clearImage·clearEnd로 지운다. 끝나는 날을"
                    + " 앞으로 일정보다 앞당길 수 없다. joinPolicy를 APPROVAL에서 AUTO로 바꾸며 acceptPendingRequests=true면 기다리던 신청을"
                    + " 신청한 차례로 자리가 되는 만큼 받는다.")
    @ApiResponse(responseCode = "200", description = "고친 모임")
    @ApiResponse(responseCode = "400", description = "칸이 규칙에 맞지 않음 (code TEAM_* — 만들기와 같다)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 내 사진이 아님")
    @ApiResponse(
            responseCode = "409",
            description = "그 사이 바뀜 (code TEAM_CHANGED) · 끝나는 날이 앞으로 일정보다 앞 (code TEAM_ENDS_BEFORE_SCHEDULES,"
                    + " details[{latestScheduleEnd, endless}] — 끝없는 반복이면 latestScheduleEnd 없이 endless=true)")
    @ApiResponse(responseCode = "410", description = "끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    TeamResponse edit(Jwt accessToken, UUID id, EditTeamRequest request);

    @Operation(
            summary = "모임 삭제",
            description = "모임장만. 바로 지우지 않고 삭제 대기(PENDING_DELETE)로 보낸다 — purgeAt(7일 뒤)까지 되살릴 수 있다. 기다리던 가입"
                    + " 신청은 거절로 닫힌다. 앞으로 일정이 있으면 409.")
    @ApiResponse(responseCode = "200", description = "삭제 대기가 된 모임(purgeAt 포함)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description =
                    "앞으로 일정이 있음 (code TEAM_HAS_UPCOMING_SCHEDULES, details[{scheduleId, title, startAt, creatorId,"
                            + " mine}])")
    @ApiResponse(responseCode = "410", description = "이미 삭제 대기 (code TEAM_ENDED)")
    TeamResponse delete(Jwt accessToken, UUID id);

    @Operation(
            summary = "모임 되살리기",
            description = "모임장만. 삭제 대기에서 7일 안이면 직전 상태(진행 또는 끝남)로 되돌린다. 그 사이 모임 수가 한도가 된 멤버은 빼고"
                    + " 되살린다(excludedMembers) — 초대로 다시 들어올 수 있다. 모임장 본인이 한도면 402.")
    @ApiResponse(responseCode = "200", description = "되살린 모임과 돌아오지 못한 멤버")
    @ApiResponse(responseCode = "402", description = "모임장의 모임 수가 한도 (code TEAM_LIMIT)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "삭제 대기가 아니거나 7일이 지남 (code TEAM_NOT_RESTORABLE)")
    RestoreTeamResponse restore(Jwt accessToken, UUID id);

    @Operation(
            summary = "모임 나가기",
            description = "멤버은 내가 만든 앞으로 일정마다 새 관리자를 managers로 고른다(고를 일정이 없으면 본문 없이). 빠졌거나 후보가 아니면"
                    + " 409 + 고를 일정·후보. 후보는 그 일정의 참여자다 — 참여자가 없는 앞으로 일정은 고를 것이 없어 나가면 지워지고, 지난 일정은"
                    + " 가장 먼저 참여한 사람에게 넘어간다(없으면 지워진다). 고른 사람에게는 \"관리자가 됐어요\" 알림이 간다. 멤버이 남은 모임장은 나갈 수 없다(모임장을 넘기거나 삭제). 혼자 남은 모임장이 나가면 삭제와 같다"
                    + " (teamDeleted=true, 7일 안에 되살릴 수 있다).")
    @ApiResponse(responseCode = "200", description = "나갔다")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "멤버이 남은 모임장 (code TEAM_OWNER_CANNOT_LEAVE) · 관리자를 골라야 함 (code TEAM_MANAGER_REQUIRED,"
                    + " details[{scheduleId, title, startAt, candidates}])")
    @ApiResponse(responseCode = "410", description = "이미 삭제 대기인 모임의 모임장 (code TEAM_ENDED)")
    LeaveTeamResponse leave(Jwt accessToken, UUID id, LeaveTeamRequest request);

    @Operation(
            summary = "모임 나가기 미리 보기",
            description = "나가기 전 화면(D7·D7c)이 쓴다. 바꾸지 않는다. 멤버이면 내 캘린더에서 사라질 이 모임 일정 수(지난 것 포함),"
                    + " 관리자를 골라야 하는 내 앞으로 일정과 후보(그 일정의 참여자, 이름 포함), 함께하는 사람이 없어 나가면 지워질 내 앞으로 일정,"
                    + " 가장 먼저 참여한 사람에게 저절로 넘어갈 내 지난 일정 수를 준다. 혼자 남은 모임장은 loneOwner=true(나가면 삭제와 같다)."
                    + " 보여 준 뒤 바뀐 것은 나가기의 409 TEAM_MANAGER_REQUIRED가 막는다.")
    @ApiResponse(responseCode = "200", description = "나가면 생길 일")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "멤버이 남은 모임장 (code TEAM_OWNER_CANNOT_LEAVE)")
    @ApiResponse(responseCode = "410", description = "이미 삭제 대기인 모임의 모임장 (code TEAM_ENDED)")
    LeavePreviewResponse leavePreview(Jwt accessToken, UUID id);

    @Operation(summary = "멤버 목록", description = "멤버이면 누구나. 모임장 먼저, 그다음 들어온 차례. 탈퇴·익명화된 사람은 name이 비어 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    List<TeamMemberResponse> members(Jwt accessToken, UUID id);

    @Operation(
            summary = "멤버 내보내기",
            description = "모임장만. 그 사람이 만든 일정은 일정마다 가장 먼저 참여한 사람에게 넘어가고, 그 사람은 지금 초대로는 다시 들어올 수"
                    + " 없다(모임장이 새 초대를 만들면 그것으로는 들어올 수 있다).")
    @ApiResponse(responseCode = "204", description = "내보냈다")
    @ApiResponse(responseCode = "400", description = "모임장 자신을 고름 (code TEAM_TARGET_IS_OWNER)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 그 사람이 멤버이 아님 (code TEAM_MEMBER_NOT_FOUND)")
    @ApiResponse(responseCode = "410", description = "삭제 대기인 모임 (code TEAM_ENDED)")
    ResponseEntity<Void> kick(Jwt accessToken, UUID id, UUID userId);

    @Operation(summary = "모임장 넘기기", description = "모임장만. 두 사람의 자리를 한 번에 바꾼다 — 나는 멤버이 된다.")
    @ApiResponse(responseCode = "204", description = "넘겼다")
    @ApiResponse(responseCode = "400", description = "나 자신에게 넘김 (code TEAM_TARGET_IS_OWNER)")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 넘겨받을 사람이 멤버이 아님 (code TEAM_MEMBER_NOT_FOUND)")
    @ApiResponse(responseCode = "410", description = "삭제 대기인 모임 (code TEAM_ENDED)")
    ResponseEntity<Void> transferOwnership(Jwt accessToken, UUID id, TransferOwnershipRequest request);
}

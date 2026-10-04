package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamInviteController.InviteKeyRequest;
import com.jaeychoi.omnime.app.api.controller.TeamInviteController.JoinTeamResponse;
import com.jaeychoi.omnime.app.api.controller.TeamInviteController.TeamInvitePreviewResponse;
import com.jaeychoi.omnime.app.api.controller.TeamInviteController.TeamInviteResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Team invites", description = "모임 초대 — 링크·QR·코드, 미리보기·들어가기")
public interface TeamInviteApiSpec {

    @Operation(
            summary = "초대 보기",
            description =
                    "모임장만. 모임마다 초대는 하나, 기간은 7일 고정이다. 꺼졌거나 기간이 지났거나 진행 중인 모임이 아니면 live=false이고" + " url·code가 비어 있다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    TeamInviteResponse get(Jwt accessToken, UUID id);

    @Operation(
            summary = "새 초대 만들기",
            description = "모임장만. 같은 자리에서 토큰·코드를 새로 뽑고 기간을 다시 7일로 둔다 — 이전 링크·QR·코드는 그 순간 쓸 수 없다(열면"
                    + " 404). 꺼져 있던 초대도 이것으로 다시 켠다. 지금 초대로 못 들어오던 사람(내보내짐·거절됨)도 새 초대로는 들어올 수 있다.")
    @ApiResponse(responseCode = "200", description = "새 초대")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    @ApiResponse(responseCode = "410", description = "진행 중인 모임이 아님 (code TEAM_ENDED)")
    TeamInviteResponse renew(Jwt accessToken, UUID id);

    @Operation(summary = "초대 끄기", description = "모임장만. 이미 꺼졌어도 204다. 이미 들어온 사람은 그대로다.")
    @ApiResponse(responseCode = "204", description = "껐다")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    ResponseEntity<Void> revoke(Jwt accessToken, UUID id);

    @Operation(
            summary = "초대 열기(미리보기)",
            description = "token(링크·QR) 또는 code(6자리) 중 하나만 본문으로 보낸다. 아무것도 바꾸지 않는다. 들어갈 수 없어도 200이고"
                    + " blockedReason으로 알린다 — INVITE_GONE(꺼졌거나 기간 지남) · TEAM_ENDED · DENIED(이 초대로는 못 들어옴) · TEAM_FULL ·"
                    + " TEAM_LIMIT(내 모임 수). 이미 멤버이면 myState=MEMBER, 신청 중이면 PENDING. 틀린 코드는 사용자마다 10분에 10번까지"
                    + " 세고 넘으면 429(토큰은 세지 않는다).")
    @ApiResponse(responseCode = "200", description = "미리보기")
    @ApiResponse(responseCode = "400", description = "token과 code를 둘 다 보냈거나 둘 다 비움")
    @ApiResponse(responseCode = "404", description = "그런 토큰·코드가 없음 — 새 초대로 바뀐 옛 토큰·코드도 (code TEAM_INVITE_NOT_FOUND)")
    @ApiResponse(responseCode = "429", description = "코드를 너무 많이 틀림 (code TEAM_INVITE_CODE_ATTEMPTS)")
    TeamInvitePreviewResponse resolve(Jwt accessToken, InviteKeyRequest request);

    @Operation(
            summary = "초대로 들어가기",
            description = "token 또는 code 중 하나만. 모임이 AUTO면 바로 들어오고(JOINED), APPROVAL이면 가입 신청을 남긴다(REQUESTED,"
                    + " requestId). 이미 멤버이면 ALREADY_MEMBER, 신청 중이면 ALREADY_REQUESTED — 둘 다 200이고 아무것도 바뀌지 않는다."
                    + " 마지막 자리에 여럿이 동시에 와도 한 명만 들어간다.")
    @ApiResponse(responseCode = "200", description = "들어왔거나 신청했다")
    @ApiResponse(responseCode = "400", description = "token과 code를 둘 다 보냈거나 둘 다 비움")
    @ApiResponse(responseCode = "402", description = "내 모임 수가 한도 (code TEAM_LIMIT)")
    @ApiResponse(responseCode = "403", description = "이 초대로는 들어갈 수 없음 (code TEAM_INVITE_DENIED)")
    @ApiResponse(responseCode = "404", description = "그런 토큰·코드가 없음 (code TEAM_INVITE_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "멤버 자리가 다 참 (code TEAM_FULL)")
    @ApiResponse(
            responseCode = "410",
            description = "초대가 꺼졌거나 기간 지남 (code TEAM_INVITE_GONE) · 끝났거나 삭제 대기인 모임 (code TEAM_ENDED)")
    @ApiResponse(responseCode = "429", description = "코드를 너무 많이 틀림 (code TEAM_INVITE_CODE_ATTEMPTS)")
    JoinTeamResponse join(Jwt accessToken, InviteKeyRequest request);
}

package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.SharingManagementController.ChangeMemberRoleRequest;
import com.jaeychoi.omnime.app.api.controller.SharingManagementController.MySharingPageResponse;
import com.jaeychoi.omnime.app.api.controller.SharingManagementController.RevokedLinksResponse;
import com.jaeychoi.omnime.app.api.controller.SharingManagementController.SharingSummaryResponse;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ListMySharing;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Schedule sharing", description = "일정 초대 링크·공유 화면")
public interface SharingManagementApiSpec {

    @Operation(
            summary = "함께하는 사람의 권한 바꾸기",
            description = "소유자만. role은 공유 화면 limits.shareRoles 중 하나(EDITOR·CHECKER·VIEWER). 그 사람에게 가린 칸은 그대로다.")
    @ApiResponse(responseCode = "204", description = "바꿨다")
    @ApiResponse(responseCode = "402", description = "요금제가 허락하지 않는 권한 (code SHARE_OPTION_LIMIT)")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "일정이 없거나, 그 사람이 함께하고 있지 않음 (code SCHEDULE_MEMBER_NOT_FOUND)")
    ResponseEntity<Void> changeMemberRole(Jwt accessToken, UUID id, UUID userId, ChangeMemberRoleRequest request);

    @Operation(
            summary = "함께하는 사람 빼기",
            description = "소유자만. 그 사람 캘린더에서 이 일정이 사라진다. 이미 빠졌어도 204. 켜진 링크가 있으면 다시 들어올 수 있다.")
    @ApiResponse(responseCode = "204", description = "뺐다")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "일정이 없거나 소유자 자신을 빼려 함 (code SCHEDULE_MEMBER_NOT_FOUND)")
    ResponseEntity<Void> removeMember(Jwt accessToken, UUID id, UUID userId);

    @Operation(
            summary = "공유 멈추기",
            description = "소유자만. 이 일정의 링크를 전부 곧바로 지우고(이미 보낸 링크를 열면 404 SHARE_LINK_NOT_FOUND) 함께하는 사람을"
                    + " 전부 뺀다. 내 일정은 그대로 남고, 공유 중인 일정 수에서 빠진다. 이미 멈췄어도 204.")
    @ApiResponse(responseCode = "204", description = "멈췄다")
    @ApiResponse(responseCode = "403", description = "소유자가 아님 (code SCHEDULE_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "다른 사용자의 일정이거나 존재하지 않음")
    @ApiResponse(responseCode = "409", description = "모임 일정 — 참여자가 모두 빠진다 (code TEAM_SCHEDULE_NOT_SHAREABLE)")
    ResponseEntity<Void> stopSharing(Jwt accessToken, UUID id);

    @Operation(
            summary = "내 공유 목록",
            description = "side=OWNED(내가 공유 중인 일정 — 함께하는 사람이나 켜진 링크가 있는 것) 또는 RECEIVED(공유받은 일정)."
                    + " 시작이 이른 순(startAt, id)이라 이미 지난 일정이 앞에 온다. cursor로 이어 읽는다(limit 기본 5, 최대 50)."
                    + " 공유 관리 화면과 공유 한도 시트가 쓴다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "limit이 범위 밖이거나 커서가 잘못됨")
    MySharingPageResponse mySharing(Jwt accessToken, ListMySharing.Side side, String cursor, int limit);

    @Operation(summary = "내 공유 숫자", description = "공유 관리 머리와 프로필의 \"공유 관리 N개\"가 쓴다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    SharingSummaryResponse summary(Jwt accessToken);

    @Operation(summary = "켜진 링크 모두 끄기", description = "내가 켜 둔 링크 전부. 이미 들어온 사람은 그대로 남는다.")
    @ApiResponse(responseCode = "200", description = "끈 수")
    RevokedLinksResponse revokeAllLinks(Jwt accessToken);
}

package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.app.api.controller.TeamJoinRequestController.TeamJoinRequestResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Team join requests", description = "모임 가입 신청 — 받기·거절·취소")
public interface TeamJoinRequestApiSpec {

    @Operation(summary = "가입 신청 목록", description = "모임장만. 기다리는 신청, 신청한 차례.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(responseCode = "404", description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND)")
    List<TeamJoinRequestResponse> list(Jwt accessToken, UUID id);

    @Operation(summary = "가입 신청 받기", description = "모임장만. 신청한 사람이 멤버이 된다. 자리가 다 찼으면 409이고 신청은 기다리는 채로 남는다.")
    @ApiResponse(responseCode = "204", description = "받았다")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 이 모임에 그 신청이 없음 (code TEAM_JOIN_REQUEST_NOT_FOUND)")
    @ApiResponse(
            responseCode = "409",
            description = "멤버 자리가 다 참 (code TEAM_FULL) · 이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)")
    @ApiResponse(responseCode = "410", description = "진행 중인 모임이 아님 (code TEAM_ENDED)")
    ResponseEntity<Void> accept(Jwt accessToken, UUID id, UUID requestId);

    @Operation(summary = "가입 신청 거절", description = "모임장만. 신청한 사람은 지금 초대로는 다시 들어올 수 없다(모임장이 새 초대를 만들면 그것으로는 들어올 수 있다).")
    @ApiResponse(responseCode = "204", description = "거절했다")
    @ApiResponse(responseCode = "403", description = "모임장이 아님 (code TEAM_OWNER_ONLY)")
    @ApiResponse(
            responseCode = "404",
            description = "멤버이 아니거나 없는 모임 (code TEAM_NOT_FOUND) · 이 모임에 그 신청이 없음 (code TEAM_JOIN_REQUEST_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)")
    ResponseEntity<Void> decline(Jwt accessToken, UUID id, UUID requestId);

    @Operation(summary = "가입 신청 취소", description = "신청한 본인만. 다시 신청할 수 있다.")
    @ApiResponse(responseCode = "204", description = "취소했다")
    @ApiResponse(responseCode = "404", description = "내 신청이 아님 (code TEAM_JOIN_REQUEST_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "이미 정해진 신청 (code TEAM_JOIN_REQUEST_DECIDED)")
    ResponseEntity<Void> cancel(Jwt accessToken, UUID requestId);
}

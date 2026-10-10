package com.jaeychoi.omnime.app.api.controller.spec;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.domain.admin.team.AdminTeamDetail;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamOriginal;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamSummary;
import com.jaeychoi.omnime.domain.admin.team.TeamStats;
import com.jaeychoi.omnime.support.common.PageResult;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminTeamApiSpec {

    @Operation(
            summary = "모임 목록",
            description =
                    """
                    최근에 만든 차례. 모임 id(teamId)·모임장 id(ownerId)로만 찾는다 — 이름은 원문이라 검색하지 않는다. hiddenOnly=true면
                    운영자가 숨긴 모임만. 이름은 가려서(●●●●) 준다. schedulesLast30Days는 최근 30일 안에 만든 모임 일정 수,
                    reportCount는 모임과 그 일정·조율에 들어온 신고 수. page는 0부터, size는 기본 20·최대 50. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람")
    PageResult<AdminTeamSummary> list(Jwt admin, UUID teamId, UUID ownerId, boolean hiddenOnly, int page, Integer size);

    @Operation(
            summary = "모임 상세",
            description =
                    """
                    상태(ACTIVE·ARCHIVED·PENDING_DELETE)·가입 방식·끝나는 날·모임장·멤버 수·기다리는 가입 신청·최근 30일 일정 수·일정
                    조율 결정/전체·신고 수(전체·대기)·숨긴 때. 이름은 가려서 준다. VIEWER 이상, 감사 로그 없음.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "그런 모임이 없다(TEAM_NOT_FOUND)")
    AdminTeamDetail detail(Jwt admin, UUID id);

    @Operation(summary = "모임 원문 보기", description = "이름·설명 원문. OPERATOR 이상, 감사 로그(VIEW_TEAM_ORIGINAL)를 남긴다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "정지된 계정이거나 등급이 모자람(VIEWER는 볼 수 없다)")
    @ApiResponse(responseCode = "404", description = "그런 모임이 없다")
    AdminTeamOriginal original(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "모임 숨기기",
            description =
                    """
                    멤버를 포함한 모두에게서 모임과 그 일정을 가린다 — 앱에서는 없는 모임처럼 보이고(목록·상세·초대·가입 모두 404), 일정은
                    캘린더·목록·상세에서 빠진다. 숨긴 동안 끝나는 날·완전 삭제·일정 조율 마감 같은 정기 작업과 메신저 수집이 멈춘다. 모임장에게
                    "운영 정책에 따라 모임이 가려졌어요." 푸시를 한 번 보낸다. 이미 숨긴 모임이면 아무것도 하지 않는다(알림·감사 로그 없음).
                    삭제는 하지 않는다. 응답은 숨긴 뒤의 상세. OPERATOR 이상, 감사 로그(HIDE_TEAM).
                    """)
    @ApiResponse(responseCode = "200", description = "숨겼거나 이미 숨겨 있다")
    @ApiResponse(responseCode = "404", description = "그런 모임이 없다")
    AdminTeamDetail hide(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "모임 숨김 풀기",
            description =
                    """
                    모임과 일정이 그대로 돌아온다(삭제 대기 중인 모임의 일정은 삭제 대기의 숨김 그대로). 알리지 않는다. 숨겨 있지 않으면 아무것도
                    하지 않는다. OPERATOR 이상, 감사 로그(UNHIDE_TEAM).
                    """)
    @ApiResponse(responseCode = "200", description = "풀었거나 원래 숨겨 있지 않다")
    @ApiResponse(responseCode = "404", description = "그런 모임이 없다")
    AdminTeamDetail unhide(Jwt admin, UUID id, HttpServletRequest request);

    @Operation(
            summary = "모임 현황",
            description =
                    """
                    지금 시점의 모임 표 집계 — 상태별 모임 수(숨긴 모임은 hiddenTeams로만), 진행 중인 모임의 멤버 수 분포(1·2·3-5·6-9·10+),
                    최근 7일 안에 만들었거나 시작한 일정이 있는 진행 중 모임 수, 모임 수가 무료 한도(freeTeamLimit)에 닿은 사람 수(신청
                    중 포함). excludeTestUsers(기본 참)는 시험 계정이 모임장인 모임·시험 계정을 뺀다. VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    TeamStats stats(Jwt admin, boolean excludeTestUsers);
}

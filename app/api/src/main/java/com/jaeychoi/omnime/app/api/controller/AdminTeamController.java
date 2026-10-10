package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminTeamApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamDetail;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamOriginal;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamSummary;
import com.jaeychoi.omnime.domain.admin.team.GetAdminTeam;
import com.jaeychoi.omnime.domain.admin.team.GetTeamStats;
import com.jaeychoi.omnime.domain.admin.team.ListAdminTeams;
import com.jaeychoi.omnime.domain.admin.team.ModerateTeam;
import com.jaeychoi.omnime.domain.admin.team.TeamStats;
import com.jaeychoi.omnime.support.common.PageResult;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 모임 — 목록·상세(가림)는 {@code VIEWER}, 원문 보기와 숨기기·풀기는 {@code OPERATOR} 이상. 원문 보기와 숨기기·풀기는 감사
 * 로그를 남긴다(유스케이스 안). 삭제는 없다(기획 2026-10-08 Q4).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/teams")
public class AdminTeamController implements AdminTeamApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAdminTeams listAdminTeams;
    private final GetAdminTeam getAdminTeam;
    private final ModerateTeam moderateTeam;
    private final GetTeamStats getTeamStats;

    @Override
    @GetMapping
    public PageResult<AdminTeamSummary> list(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) UUID teamId,
            @RequestParam(required = false) UUID ownerId,
            @RequestParam(defaultValue = "false") boolean hiddenOnly,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return listAdminTeams.list(teamId, ownerId, hiddenOnly, new AdminPageRequest(page, size));
    }

    @Override
    @GetMapping("/stats")
    public TeamStats stats(
            @AuthenticationPrincipal Jwt admin, @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getTeamStats.now(excludeTestUsers);
    }

    @Override
    @GetMapping("/{id}")
    public AdminTeamDetail detail(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAdminTeam.detail(id);
    }

    @Override
    @GetMapping("/{id}/original")
    public AdminTeamOriginal original(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        return getAdminTeam.original(adminId, id, ClientIp.of(request));
    }

    @Override
    @PutMapping("/{id}/hidden")
    public AdminTeamDetail hide(@AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        moderateTeam.hide(adminId, id, ClientIp.of(request));
        return getAdminTeam.detail(id);
    }

    @Override
    @DeleteMapping("/{id}/hidden")
    public AdminTeamDetail unhide(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID id, HttpServletRequest request) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        moderateTeam.unhide(adminId, id, ClientIp.of(request));
        return getAdminTeam.detail(id);
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }
}

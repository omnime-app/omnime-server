package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAppVersionApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.appversion.AppVersionPolicy;
import com.jaeychoi.omnime.domain.appversion.ManageAppVersionPolicies;

import lombok.RequiredArgsConstructor;

/**
 * 관리 콘솔의 앱 버전 정책. 저장하면 앱이 다음에 켜지거나 앞으로 돌아올 때 곧바로 적용된다 — 서버를 다시 띄우지 않는다.
 *
 * <p><b>등급이 갈린다.</b> 보기는 {@code VIEWER} 이상, 고치기는 {@code OPERATOR} 이상 — 최소를 올리면 그보다 낮은 앱이
 * 모두 막히는 일이라 테마 고치기와 같은 선이다. 플랫폼을 더하거나 지우는 길은 없다(행은 마이그레이션이 만든다).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/app-versions")
public class AdminAppVersionController implements AdminAppVersionApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ManageAppVersionPolicies manageAppVersionPolicies;

    @Override
    @GetMapping
    public List<AdminAppVersionResponse> list(@AuthenticationPrincipal Jwt admin) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return manageAppVersionPolicies.list().stream()
                .map(AdminAppVersionResponse::from)
                .toList();
    }

    @Override
    @PutMapping("/{platform}")
    public AdminAppVersionResponse edit(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable String platform,
            @Valid @RequestBody AppVersionPolicyBody request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OPERATOR);
        return AdminAppVersionResponse.from(manageAppVersionPolicies.edit(
                adminId, platform, request.minimumVersion(), request.latestVersion(), ClientIp.of(httpRequest)));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** 모양과 순서는 도메인이 본다. 여기서는 비었는지만. */
    public record AppVersionPolicyBody(@NotBlank String minimumVersion, @NotBlank String latestVersion) {}

    public record AdminAppVersionResponse(
            String platform, String minimumVersion, String latestVersion, Instant updatedAt) {

        static AdminAppVersionResponse from(AppVersionPolicy policy) {
            return new AdminAppVersionResponse(
                    policy.platform(), policy.minimumVersion(), policy.latestVersion(), policy.updatedAt());
        }
    }
}

package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAiPromptApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.prompt.ActivateAiPrompt;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPrompt;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptActivation;
import com.jaeychoi.omnime.domain.admin.prompt.AdminAiPromptText;
import com.jaeychoi.omnime.domain.admin.prompt.ListAiPrompts;

import lombok.RequiredArgsConstructor;

/**
 * 운영 콘솔의 AI 지시문 판(2026-10-16). 글은 저장소에서 고치고 배포로 올라온다 — 여기서는 어느 판을 쓸지만 정한다. 켜기·되돌리기는 OWNER만이다
 * (모든 사용자의 AI 답이 바뀐다).
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/ai/prompts")
public class AdminAiPromptController implements AdminAiPromptApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListAiPrompts listAiPrompts;
    private final ActivateAiPrompt activateAiPrompt;

    @Override
    @GetMapping
    public List<AdminAiPrompt> list(@AuthenticationPrincipal Jwt admin) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return listAiPrompts.list();
    }

    @Override
    @GetMapping("/{key}/versions/{version}")
    public AdminAiPromptText text(
            @AuthenticationPrincipal Jwt admin, @PathVariable String key, @PathVariable String version) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return listAiPrompts.text(key, version);
    }

    @Override
    @PostMapping("/{key}/activations")
    public AdminAiPromptActivation activate(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable String key,
            @Valid @RequestBody ActivateAiPromptRequest request,
            HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OWNER);
        return activateAiPrompt.activate(adminId, key, request.version(), ClientIp.of(httpRequest));
    }

    @Override
    @PostMapping("/{key}/rollback")
    public AdminAiPromptActivation rollBack(
            @AuthenticationPrincipal Jwt admin, @PathVariable String key, HttpServletRequest httpRequest) {
        UUID adminId = adminId(admin);
        authorize.require(adminId, AdminRole.OWNER);
        return activateAiPrompt.rollBack(adminId, key, ClientIp.of(httpRequest));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** @param version 켤 판 이름(목록의 versions[].version) */
    public record ActivateAiPromptRequest(@NotBlank @Size(max = 64) String version) {}
}

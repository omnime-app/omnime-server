package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminOpsOperatorApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.ops.LinkOpsOperator;
import com.jaeychoi.omnime.domain.admin.ops.ListOpsOperators;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLink;
import com.jaeychoi.omnime.domain.admin.ops.UnlinkOpsOperator;

import lombok.RequiredArgsConstructor;

/**
 * 콘솔의 운영 채널 화면 — 운영 채널(Discord)에서 버튼을 누를 수 있는 사람을 관리자 계정에 짝짓는다. 셋 다 {@code OPERATOR} 이상이다. 짝 맺기와
 * 풀기는 감사 로그를 남긴다(유스케이스 안). 운영 채널의 봇 토큰·웹훅 같은 설정은 이 API 어디에도 싣지 않는다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/ops/operators")
public class AdminOpsOperatorController implements AdminOpsOperatorApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final ListOpsOperators listOpsOperators;
    private final LinkOpsOperator linkOpsOperator;
    private final UnlinkOpsOperator unlinkOpsOperator;

    @Override
    @GetMapping
    public List<OpsOperatorLink> list(@AuthenticationPrincipal Jwt admin) {
        authorize.require(adminId(admin), AdminRole.OPERATOR);
        return listOpsOperators.list();
    }

    @Override
    @PutMapping("/{adminId}")
    public OpsOperatorLink link(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID adminId,
            @Valid @RequestBody LinkRequest request,
            HttpServletRequest httpRequest) {
        UUID actorId = adminId(admin);
        authorize.require(actorId, AdminRole.OPERATOR);
        return linkOpsOperator.link(actorId, adminId, request.channelUserRef(), ClientIp.of(httpRequest));
    }

    @Override
    @DeleteMapping("/{adminId}")
    public ResponseEntity<Void> unlink(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID adminId, HttpServletRequest httpRequest) {
        UUID actorId = adminId(admin);
        authorize.require(actorId, AdminRole.OPERATOR);
        unlinkOpsOperator.unlink(actorId, adminId, ClientIp.of(httpRequest));
        return ResponseEntity.noContent().build();
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** @param channelUserRef 운영 채널의 사용자 id — 17~20자리 숫자. 모양은 유스케이스가 보고 400 {@code OPS_CHANNEL_USER_INVALID}로 답한다 */
    public record LinkRequest(@NotNull String channelUserRef) {}
}

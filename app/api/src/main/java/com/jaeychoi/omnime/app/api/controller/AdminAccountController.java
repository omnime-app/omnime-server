package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminAccountApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.account.AdminAccount;
import com.jaeychoi.omnime.domain.admin.account.ChangeAdminRole;
import com.jaeychoi.omnime.domain.admin.account.ChangeAdminStatus;
import com.jaeychoi.omnime.domain.admin.account.CreateAdminAccount;
import com.jaeychoi.omnime.domain.admin.account.ListAdminAccounts;

import lombok.RequiredArgsConstructor;

/**
 * 콘솔의 관리자 계정 화면 — 목록·만들기·역할 바꾸기·정지와 풀기. <b>전부 OWNER만</b>이다(목록도 — 관리자 이메일 목록은 그 자체가 표적이다).
 * 막는 규칙(자기 자신, 마지막 OWNER, 동시에 서로 강등)과 감사 로그 {@code MANAGE_ADMIN}은 유스케이스 안에 있다. 응답 어디에도 비밀번호
 * 해시가 없다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/admins")
public class AdminAccountController implements AdminAccountApiSpec {

    private final ListAdminAccounts listAdminAccounts;
    private final CreateAdminAccount createAdminAccount;
    private final ChangeAdminRole changeAdminRole;
    private final ChangeAdminStatus changeAdminStatus;

    @Override
    @RequiresAdminRole(AdminRole.OWNER)
    @GetMapping
    public List<AdminAccountResponse> list() {
        return listAdminAccounts.list().stream().map(AdminAccountResponse::from).toList();
    }

    @Override
    @RequiresAdminRole(AdminRole.OWNER)
    @PostMapping
    public ResponseEntity<AdminAccountResponse> create(
            @AuthenticationPrincipal Jwt admin,
            @Valid @RequestBody CreateRequest request,
            HttpServletRequest httpRequest) {
        AdminAccount created = createAdminAccount.create(
                actorId(admin), request.email(), request.password(), request.role(), ClientIp.of(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(AdminAccountResponse.from(created));
    }

    @Override
    @RequiresAdminRole(AdminRole.OWNER)
    @PutMapping("/{adminId}/role")
    public AdminAccountResponse changeRole(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable UUID adminId,
            @Valid @RequestBody RoleRequest request,
            HttpServletRequest httpRequest) {
        return AdminAccountResponse.from(
                changeAdminRole.change(actorId(admin), adminId, request.role(), ClientIp.of(httpRequest)));
    }

    @Override
    @RequiresAdminRole(AdminRole.OWNER)
    @PutMapping("/{adminId}/suspension")
    public AdminAccountResponse suspend(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID adminId, HttpServletRequest httpRequest) {
        return AdminAccountResponse.from(
                changeAdminStatus.change(actorId(admin), adminId, AdminStatus.SUSPENDED, ClientIp.of(httpRequest)));
    }

    @Override
    @RequiresAdminRole(AdminRole.OWNER)
    @DeleteMapping("/{adminId}/suspension")
    public AdminAccountResponse unsuspend(
            @AuthenticationPrincipal Jwt admin, @PathVariable UUID adminId, HttpServletRequest httpRequest) {
        return AdminAccountResponse.from(
                changeAdminStatus.change(actorId(admin), adminId, AdminStatus.ACTIVE, ClientIp.of(httpRequest)));
    }

    private static UUID actorId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /**
     * @param password 초기 비밀번호 — 12자 이상, 72바이트 이하(길이는 유스케이스가 보고 400 {@code ADMIN_PASSWORD_INVALID}). 해시로만
     *     저장되고 응답·로그·감사 기록에 실리지 않는다
     */
    public record CreateRequest(
            @Email @NotBlank @Size(max = 320) String email, @NotNull String password, @NotNull AdminRole role) {

        /** 요청이 어디선가 문자열로 찍혀도 비밀번호가 따라 나가지 않게 한다. */
        @Override
        public String toString() {
            return "CreateRequest[email=" + email + ", role=" + role + "]";
        }
    }

    public record RoleRequest(@NotNull AdminRole role) {}

    /** 관리자 계정 한 줄. 비밀번호 해시는 싣지 않는다. */
    public record AdminAccountResponse(
            UUID id, String email, AdminRole role, AdminStatus status, Instant lastSignedInAt, Instant createdAt) {

        static AdminAccountResponse from(AdminAccount account) {
            return new AdminAccountResponse(
                    account.id(),
                    account.email(),
                    account.role(),
                    account.status(),
                    account.lastSignedInAt(),
                    account.createdAt());
        }
    }
}

package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.user.ChangeNickname;
import com.jaeychoi.omnime.domain.user.GetUserProfile;
import com.jaeychoi.omnime.domain.user.User;
import com.jaeychoi.omnime.domain.user.WithdrawUser;

@RestController
@RequestMapping("/v1/me")
public class MeController {

    private final GetUserProfile getUserProfile;
    private final ChangeNickname changeNickname;
    private final WithdrawUser withdrawUser;

    public MeController(GetUserProfile getUserProfile, ChangeNickname changeNickname, WithdrawUser withdrawUser) {
        this.getUserProfile = getUserProfile;
        this.changeNickname = changeNickname;
        this.withdrawUser = withdrawUser;
    }

    @GetMapping
    public MeResponse me(@AuthenticationPrincipal Jwt accessToken) {
        User user = getUserProfile.byId(userIdOf(accessToken));
        return new MeResponse(user.id(), user.nickname(), user.timezone().getId());
    }

    @PatchMapping("/nickname")
    public MeResponse changeNickname(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeNicknameRequest request) {
        User user = changeNickname.changeNickname(userIdOf(accessToken), request.nickname());
        return new MeResponse(user.id(), user.nickname(), user.timezone().getId());
    }

    /** 회원 탈퇴. 계정과 그 계정의 모든 리프레시 토큰이 함께 폐기된다. */
    @DeleteMapping
    public ResponseEntity<Void> withdraw(@AuthenticationPrincipal Jwt accessToken) {
        withdrawUser.withdraw(userIdOf(accessToken));
        return ResponseEntity.noContent().build();
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다.
     *
     * <p>{@code aud=access} 검사를 통과했으므로 여기 오는 토큰은 우리가 발급한 액세스 토큰뿐이지만,
     * 형식이 어긋나면 500이 아니라 인증 실패로 다룬다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    public record MeResponse(UUID id, String nickname, String timezone) {}

    public record ChangeNicknameRequest(@NotBlank @Size(max = 50) String nickname) {}
}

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

import com.jaeychoi.omnime.app.api.controller.spec.MeApiSpec;
import com.jaeychoi.omnime.domain.user.account.ChangeNickname;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.UserProfile;
import com.jaeychoi.omnime.domain.user.account.WithdrawUser;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me")
public class MeController implements MeApiSpec {

    private final GetUserProfile getUserProfile;
    private final ChangeNickname changeNickname;
    private final WithdrawUser withdrawUser;

    @Override
    @GetMapping
    public MeResponse me(@AuthenticationPrincipal Jwt accessToken) {
        return MeResponse.from(getUserProfile.byId(userIdOf(accessToken)));
    }

    @Override
    @PatchMapping("/nickname")
    public MeResponse changeNickname(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody ChangeNicknameRequest request) {
        return MeResponse.from(changeNickname.changeNickname(userIdOf(accessToken), request.nickname()));
    }

    @Override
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

    /** {@code email}은 제공자가 주지 않았으면 비어 있다. */
    public record MeResponse(UUID id, String nickname, String timezone, String email, SocialProvider provider) {

        static MeResponse from(UserProfile profile) {
            return new MeResponse(
                    profile.user().id(),
                    profile.user().nickname().value(),
                    profile.user().timezone().getId(),
                    profile.email(),
                    profile.provider());
        }
    }

    public record ChangeNicknameRequest(@NotBlank @Size(max = 50) String nickname) {}
}

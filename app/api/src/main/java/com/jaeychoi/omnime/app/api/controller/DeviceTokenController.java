package com.jaeychoi.omnime.app.api.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.DeviceTokenApiSpec;
import com.jaeychoi.omnime.domain.notification.DevicePlatform;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRegistration;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
import com.jaeychoi.omnime.domain.notification.PushProvider;
import com.jaeychoi.omnime.domain.notification.RegisterDeviceToken;
import com.jaeychoi.omnime.domain.notification.UnregisterDeviceToken;

import lombok.RequiredArgsConstructor;

/**
 * 기기 푸시 토큰 등록·해제.
 *
 * <p>해제가 경로에 토큰을 두지 않고 본문으로 받는 이유는 로그다. 요청 URL은 액세스 로그·프록시·에러
 * 리포트에 그대로 남고, 토큰 하나면 그 기기로 푸시를 보낼 수 있다. 그래서 DELETE에 본문을 쓴다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me/device-tokens")
public class DeviceTokenController implements DeviceTokenApiSpec {

    private final RegisterDeviceToken registerDeviceToken;
    private final UnregisterDeviceToken unregisterDeviceToken;

    @Override
    @PostMapping
    public ResponseEntity<Void> register(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody RegisterDeviceTokenRequest request) {
        registerDeviceToken.register(
                userIdOf(accessToken),
                new DeviceTokenRegistration(
                        request.token(), request.platform(), request.provider(), request.environment()));
        return ResponseEntity.noContent().build();
    }

    @Override
    @DeleteMapping
    public ResponseEntity<Void> unregister(
            @AuthenticationPrincipal Jwt accessToken, @Valid @RequestBody UnregisterDeviceTokenRequest request) {
        unregisterDeviceToken.unregister(userIdOf(accessToken), request.provider(), request.token());
        return ResponseEntity.noContent().build();
    }

    /** 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController}와 같은 방식으로 읽는다. */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    /**
     * 같은 기기가 여러 번 올려도 행은 하나다. 앱은 토큰이 바뀔 때마다 부담 없이 다시 부르면 된다.
     *
     * <p>{@code environment}만 선택이다. 개발 빌드의 토큰인지 배포 빌드의 토큰인지는
     * provisioning profile이 정하는 값이라 앱이 늘 알고 있다고 보기 어렵다 — 비워 두면 서버 설정의
     * 기본 환경을 쓴다. {@code provider}는 필수다. 플랫폼에서 유추하면 FCM으로 중계하는 iOS 기기를
     * 만나는 날 조용히 틀린다.
     */
    public record RegisterDeviceTokenRequest(
            @NotBlank String token,
            @NotNull DevicePlatform platform,
            @NotNull PushProvider provider,
            PushEnvironment environment) {}

    /** 없는 토큰을 해제해도 성공이다. 로그아웃은 다시 시도할 수 없는 지점이라 실패를 만들지 않는다. */
    public record UnregisterDeviceTokenRequest(@NotBlank String token, @NotNull PushProvider provider) {}
}

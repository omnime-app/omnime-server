package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushProvider;

import lombok.RequiredArgsConstructor;

/**
 * 자기 기기로 시험 푸시를 한 통 보낸다. APNs 자격증명과 토큰 환경이 실제로 맞는지 확인하는 자리다.
 *
 * <p><b>{@code SendPushNotification}이 아니라 게이트웨이를 직접 부른다.</b> 수신 설정을 거치면 아무것도
 * 오지 않았을 때 그것이 설정 때문인지 키가 틀려서인지 구별할 수 없다. 여기서 알고 싶은 것은 전송로
 * 하나뿐이라 판정을 건너뛰고, 대신 대상 기기 수를 함께 돌려준다 — 0이면 애초에 토큰이 없다는 뜻이라
 * 앱의 등록부터 봐야 한다.
 *
 * <p>자기 자신에게만 보낼 수 있다. 그래도 운영에서는 켜지 않는다 — 진단용 입구를 열어 둘 이유가 없다.
 */
@ConditionalOnProperty(prefix = "push.test-endpoint", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me/push-test")
public class PushTestController {

    private final PushGateway push;
    private final DeviceTokenRepository deviceTokens;

    @PostMapping
    public PushTestResponse send(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = userIdOf(accessToken);
        List<DeviceToken> tokens = deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS);
        push.send(userId, PushNotification.of("테스트 알림", "APNs가 여기까지 왔어요"));
        return new PushTestResponse(
                tokens.size(),
                tokens.stream()
                        .map(token -> token.environment().name())
                        .distinct()
                        .toList(),
                push.getClass().getSimpleName());
    }

    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    /**
     * 보냈다는 사실이 아니라 <b>무엇을 향해 보냈는지</b>를 돌려준다. APNs는 실패를 조용히 삼키는 구간이
     * 많아서, 알림이 안 왔을 때 이 셋을 보고 어디를 볼지 정할 수 있어야 한다.
     *
     * @param deviceCount 등록된 기기 수. 0이면 앱이 토큰을 올리지 못한 것이다
     * @param environments 그 토큰들이 어느 APNs 환경으로 등록됐는지. 서버 설정과 어긋나면 조용히 버려진다
     * @param gateway 실제로 올라온 어댑터 이름. {@code DisabledPushGateway}면 자격증명이 없는 것이다
     */
    public record PushTestResponse(int deviceCount, List<String> environments, String gateway) {}
}

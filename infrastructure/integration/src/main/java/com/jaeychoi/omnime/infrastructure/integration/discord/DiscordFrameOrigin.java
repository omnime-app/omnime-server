package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;

import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;

/**
 * 이 프레임이 <b>우리가 맺은 Gateway 연결</b>에서 온 것인지.
 *
 * <p>Discord 프레임에는 확인할 서명이 없다. 연결 자체가 인증이기 때문이고, 거기까지는 맞다. 문제는
 * 수신 경로가 {@code POST /v1/integrations/&#123;providerKey&#125;/events} 한 벌이고 인증 없이 열려
 * 있다는 것이다 — provider key만 {@code discord}로 바꾸면 아무나 그 문을 두드릴 수 있다. 서명 검증이
 * 없는 어댑터가 그 요청을 그대로 받으면, <b>길드 id와 채널 id만 아는 사람이 우리 저장소에 아무 문장이나
 * 넣을 수 있다.</b> 길드 id는 그 서버에 있는 사람 누구나 알고, 그렇게 들어온 문장은 그대로 AI 해석으로
 * 넘어간다.
 *
 * <p>그래서 프로세스마다 한 번 만드는 값을 클라이언트가 프레임에 실어 주고 어댑터가 확인한다. 이 값은
 * 프로세스 밖으로 나가지 않으므로 HTTP 요청으로는 만들어 낼 수 없다. 제공자의 비밀값이 아니라 <b>우리
 * 두 조각이 같은 프로세스 안에 있다는 증거</b>이고, 그것이 정확히 여기서 세워야 하는 사실이다.
 *
 * <p>비교는 상수 시간으로 한다. 첫 불일치에서 멈추면 걸린 시간이 "몇 글자까지 맞았는지"를 알려 준다.
 */
final class DiscordFrameOrigin {

    static final String HEADER = "x-omnime-discord-gateway";

    private static final int TOKEN_BYTES = 32;

    private final String token;

    DiscordFrameOrigin(SecureRandom random) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        this.token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 클라이언트가 프레임을 넘길 때 함께 싣는다. */
    Map<String, String> headers() {
        return Map.of(HEADER, token);
    }

    boolean carriedBy(RawInboundEvent event) {
        return event.header(HEADER)
                .map(value -> MessageDigest.isEqual(
                        value.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8)))
                .orElse(false);
    }
}

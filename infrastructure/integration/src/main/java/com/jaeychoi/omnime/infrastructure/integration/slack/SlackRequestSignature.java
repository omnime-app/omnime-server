package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;

/**
 * Slack이 웹훅 요청에 실어 보내는 서명 한 쌍. 이 경로에는 로그인 토큰이 없으므로 요청이 Slack에서 왔다는
 * 근거는 이것뿐이다.
 *
 * <p>타임스탬프를 문자열 그대로 들고 있는다. 서명 대상 문자열이 {@code v0:{timestamp}:{원문 바이트}}라서
 * 헤더에 온 표기를 그대로 다시 써야 하는데, {@link Instant}로 바꿨다가 되돌리면 표기가 달라질 수 있고
 * 그러면 우리가 계산한 HMAC이 Slack의 것과 어긋난다. 시각으로 읽는 것은 리플레이 창을 재는 데만 쓴다.
 *
 * <p>공통 서명 검증 클래스로 빼지 않는다. 알고리즘도(HMAC-SHA256 / HMAC-SHA1) 헤더 이름도 키의 출처도
 * 제공자마다 다르고, 하나로 합치면 어느 쪽도 정확하지 않은 검사가 된다.
 */
record SlackRequestSignature(String signature, String timestamp) {

    private static final String SIGNATURE_HEADER = "X-Slack-Signature";
    private static final String TIMESTAMP_HEADER = "X-Slack-Request-Timestamp";

    /** 문서가 정한 서명 버전. 서명 대상 문자열과 헤더 값의 접두사가 같은 값을 쓴다. */
    private static final String VERSION = "v0";

    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** 문서: "The request timestamp is more than five minutes from local time. It could be a replay attack." */
    private static final Duration REPLAY_WINDOW = Duration.ofMinutes(5);

    /** 두 헤더가 다 있어야 검사가 성립한다. 하나라도 없으면 확인할 방법이 없으므로 통과시키지 않는다. */
    static SlackRequestSignature of(RawInboundEvent event) {
        return new SlackRequestSignature(required(event, SIGNATURE_HEADER), required(event, TIMESTAMP_HEADER));
    }

    /**
     * 서명이 맞고 리플레이 창 안인지 본다.
     *
     * <p>비밀값이 없는 것도 검증 실패다. 우리 설정 문제인 것은 맞지만, 그 차이를 상태 코드로 내보내면
     * 인증 없이 열린 이 문 앞의 익명 호출자가 설정 상태를 알아내는 통로가 된다. 사유는 로그에만 남는다.
     *
     * @throws InboundEventVerificationFailedException 서명이 어긋났거나, 타임스탬프가 5분을 벗어났거나,
     *     확인에 쓸 비밀값이 없다
     */
    void verify(byte[] body, String signingSecret, Instant now) {
        if (signingSecret == null || signingSecret.isBlank()) {
            throw new InboundEventVerificationFailedException(
                    "slack signing secret is not configured; set SLACK_SIGNING_SECRET from the app console "
                            + "(Basic Information) before receiving events");
        }
        requireFreshTimestamp(now);

        // 상수 시간 비교. 문서가 "use an hmac compare function instead of directly comparing the
        // signatures for equality"라고 요구한다 — String.equals는 첫 다른 바이트에서 멈추므로 응답
        // 시간이 맞은 접두사의 길이를 흘린다. MessageDigest.isEqual은 도중에 끊지 않는다.
        byte[] expected = expectedSignature(body, signingSecret).getBytes(StandardCharsets.US_ASCII);
        byte[] presented = signature.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, presented)) {
            throw new InboundEventVerificationFailedException("slack request signature did not match");
        }
    }

    /**
     * 지금과 5분 넘게 떨어진 요청은 거절한다. 미래 쪽도 함께 막는다 — 시계가 앞선 요청을 받아 주면
     * 그만큼 오래 쓸 수 있는 재생 티켓이 되고, 서명은 본문과 타임스탬프만 묶으므로 같은 요청을 몇 번이든
     * 다시 보낼 수 있다.
     */
    private void requireFreshTimestamp(Instant now) {
        Instant sentAt;
        try {
            sentAt = Instant.ofEpochSecond(Long.parseLong(timestamp.trim()));
        } catch (NumberFormatException e) {
            throw new InboundEventVerificationFailedException("slack request timestamp was not a unix timestamp", e);
        }
        if (Duration.between(sentAt, now).abs().compareTo(REPLAY_WINDOW) > 0) {
            throw new InboundEventVerificationFailedException("slack request timestamp was outside the replay window");
        }
    }

    /**
     * {@code v0=} + HMAC-SHA256({signing secret}, {@code v0:{timestamp}:{원문 바이트}})의 hex digest.
     *
     * <p>본문을 문자열로 바꾸지 않고 바이트 그대로 넣는다. 한 번 파싱해 다시 직렬화하면 공백이나 키
     * 순서 하나 차이로 HMAC이 어긋난다.
     */
    private String expectedSignature(byte[] body, String signingSecret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(signingSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            mac.update((VERSION + ":" + timestamp + ":").getBytes(StandardCharsets.UTF_8));
            mac.update(body);
            return VERSION + "=" + HexFormat.of().formatHex(mac.doFinal());
        } catch (GeneralSecurityException e) {
            // 비밀값도 본문도 남기지 않는다. 실패했다는 사실만 올린다.
            throw new IllegalStateException("Failed to compute the slack request signature", e);
        }
    }

    private static String required(RawInboundEvent event, String header) {
        return event.header(header)
                .filter(value -> !value.isBlank())
                .orElseThrow(() ->
                        new InboundEventVerificationFailedException("slack request had no " + header + " header"));
    }
}

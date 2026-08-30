package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.util.Optional;

/**
 * 연결 하나를 굴리는 데 필요한 상태. 소켓도 스케줄러도 모르는 순수한 판단만 담는다 — 하트비트를 보낼
 * 때가 됐는지, 지금 끊긴 세션을 이어 붙일 수 있는지, 이 연결이 좀비인지가 전부 여기서 결정된다.
 *
 * <p>{@link DiscordGatewayClient}에서 떼어 둔 이유는 그 판단이 틀렸을 때 증상이 조용하기 때문이다.
 * 좀비 판정을 놓치면 연결은 살아 있는데 메시지만 오지 않고, RESUME 조건을 잘못 보면 매번 새 세션을
 * 열어 놓친 이벤트를 영영 받지 못한다. 실제 접속 없이 확인할 수 있어야 한다.
 *
 * <p>필드가 {@code volatile}인 것은 쓰는 쪽과 읽는 쪽이 다른 스레드이기 때문이다. 프레임은 WebSocket
 * 스레드가 읽고, 하트비트는 우리 스케줄러가 보낸다.
 */
final class DiscordGatewaySession {

    private volatile Long sequence;
    private volatile String sessionId;
    private volatile String resumeGatewayUrl;
    private volatile boolean awaitingAcknowledgement;

    /** 받은 이벤트의 순번. 하트비트와 RESUME이 "여기까지 받았다"고 말하는 값이다. */
    void recordSequence(long value) {
        sequence = value;
    }

    /**
     * READY가 알려 준 세션. 재접속할 주소를 함께 주는 이유는 이어 붙일 때 처음 붙은 곳이 아니라 그
     * 세션을 들고 있는 서버로 가야 하기 때문이다.
     */
    void ready(String sessionId, String resumeGatewayUrl) {
        this.sessionId = sessionId;
        this.resumeGatewayUrl = resumeGatewayUrl;
    }

    /** 하트비트를 보냈다. 응답이 올 때까지 이 연결은 확인되지 않은 상태다. */
    void heartbeatSent() {
        awaitingAcknowledgement = true;
    }

    void heartbeatAcknowledged() {
        awaitingAcknowledgement = false;
    }

    /**
     * 보낸 하트비트에 응답이 없었다. TCP는 열려 있는데 그 위로 아무것도 오지 않는 상태이고, 그냥 두면
     * 연결은 멀쩡해 보이면서 메시지만 들어오지 않는다. 끊고 다시 붙는 것이 유일한 회복이다.
     */
    boolean isZombie() {
        return awaitingAcknowledgement;
    }

    /**
     * 끊긴 세션을 이어 붙일 수 있는가. 셋이 전부 있어야 한다 — 어느 세션인지({@code session_id}),
     * 어디까지 받았는지({@code s}), 그 세션을 들고 있는 서버가 어디인지({@code resume_gateway_url}).
     * 하나라도 없으면 이어 붙일 수 없고 새 세션을 여는 수밖에 없다.
     */
    boolean canResume() {
        return notBlank(sessionId) && notBlank(resumeGatewayUrl) && sequence != null;
    }

    Optional<String> resumeGatewayUrl() {
        return Optional.ofNullable(notBlank(resumeGatewayUrl) ? resumeGatewayUrl : null);
    }

    Optional<String> sessionId() {
        return Optional.ofNullable(notBlank(sessionId) ? sessionId : null);
    }

    Optional<Long> sequence() {
        return Optional.ofNullable(sequence);
    }

    /**
     * 세션을 버린다. 이어 붙일 수 없다는 통보를 받았을 때 부른다 — 남겨 두면 다음 접속이 죽은 세션으로
     * RESUME을 시도하고 다시 거절당하는 것을 반복한다.
     *
     * <p>하트비트 상태도 함께 지운다. 이전 연결에서 응답을 못 받은 채로 남아 있으면 새 연결의 첫
     * 하트비트가 보내기도 전에 좀비로 판정된다.
     */
    void invalidate() {
        sessionId = null;
        resumeGatewayUrl = null;
        sequence = null;
        awaitingAcknowledgement = false;
    }

    /** 연결만 끊고 세션은 남긴다. 새 소켓의 첫 하트비트가 이전 연결의 미응답을 물려받지 않게 한다. */
    void disconnected() {
        awaitingAcknowledgement = false;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}

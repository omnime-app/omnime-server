package com.jaeychoi.omnime.infrastructure.integration.discord;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Gateway가 보내는 프레임의 겉봉. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>Discord는 웹훅이 아니라 <b>하나의 WebSocket</b>으로 모든 것을 보낸다. 그래서 겉봉이 실어 나르는
 * 것이 두 종류다 — 연결 자체를 굴리는 제어 프레임({@code op} 10 HELLO, 1 하트비트, 11 ACK, 7 재접속
 * 요구, 9 세션 무효)과 실제 이벤트({@code op} 0 dispatch, {@code t}가 이벤트 이름)다.
 *
 * <p>{@code d}를 {@link JsonNode}로 둔다. 같은 자리에 HELLO의 {@code heartbeat_interval}, READY의
 * {@code session_id}, MESSAGE_CREATE의 메시지 객체가 번갈아 들어오므로 하나의 record로 읽으면 어느
 * 프레임에도 맞지 않는 타입이 된다. 메시지만은 {@link DiscordMessage}로 다시 읽는다.
 *
 * <p>{@code s}는 이 연결에서 받은 이벤트의 순번이다. 하트비트에 실어 보내고 RESUME이 "여기까지 받았다"고
 * 말하는 데 쓰므로, dispatch가 아니어도 값이 있으면 기억해 둔다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DiscordGatewayFrame(Integer op, @JsonProperty("s") Long sequence, @JsonProperty("t") String name, JsonNode d) {

    /** 이벤트. {@code t}가 무슨 이벤트인지 말한다. */
    static final int DISPATCH = 0;

    /** 하트비트. 우리가 주기적으로 보내고, Discord가 즉시 하나 보내라고 요구할 때도 이 op로 온다. */
    static final int HEARTBEAT = 1;

    /** IDENTIFY. 봇 토큰과 intent를 밝히고 새 세션을 연다. 우리가 보내기만 한다. */
    static final int IDENTIFY = 2;

    /** RESUME. 끊긴 세션을 이어 받는다. 우리가 보내기만 한다. */
    static final int RESUME = 6;

    /** 재접속하라는 요구. 세션은 살아 있으므로 RESUME으로 이어 붙일 수 있다. */
    static final int RECONNECT = 7;

    /** 세션이 무효다. {@code d}가 {@code true}면 그래도 RESUME을 시도해도 된다는 뜻이다. */
    static final int INVALID_SESSION = 9;

    /** 접속 직후 첫 프레임. {@code heartbeat_interval}을 준다. */
    static final int HELLO = 10;

    /** 우리 하트비트에 대한 응답. 이것이 오지 않으면 좀비 연결이다. */
    static final int HEARTBEAT_ACK = 11;

    static final String READY = "READY";
    static final String RESUMED = "RESUMED";
    static final String MESSAGE_CREATE = "MESSAGE_CREATE";

    boolean isDispatch() {
        return op != null && op == DISPATCH;
    }

    boolean isMessageCreate() {
        return isDispatch() && MESSAGE_CREATE.equals(name);
    }

    /** HELLO가 알려 준 하트비트 주기(밀리초). 값이 없으면 0이고, 그러면 이 연결은 굴릴 수 없다. */
    long heartbeatIntervalMillis() {
        return d == null ? 0L : d.path("heartbeat_interval").asLong(0L);
    }

    /** 세션이 무효라는 통보에 붙어 오는 "그래도 이어 붙일 수 있는가". 없으면 이어 붙일 수 없다고 읽는다. */
    boolean resumable() {
        return d != null && d.asBoolean(false);
    }

    String text(String field) {
        if (d == null) {
            return null;
        }
        JsonNode value = d.path(field);
        return value.isTextual() ? value.asText() : null;
    }
}

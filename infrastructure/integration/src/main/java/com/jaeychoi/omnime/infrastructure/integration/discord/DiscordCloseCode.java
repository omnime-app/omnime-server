package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.util.Arrays;
import java.util.Optional;

/**
 * Discord가 연결을 끊으며 주는 코드. 문서의 Gateway Close Event Codes 표를 그대로 옮긴 것이고, 이
 * 코드가 <b>다시 붙어도 되는지</b>와 <b>세션을 이어 붙일 수 있는지</b>를 정한다.
 *
 * <p>둘을 나누는 것이 이 타입의 이유다. 전부 재접속으로 취급하면 설정이 틀린 채로 영원히 재시도하며
 * 세션 시작 한도를 태우고, 전부 포기로 취급하면 제공자가 잠깐 흔들린 날 수신이 멈춘 채로 남는다.
 *
 * <p>표에 없는 코드는 다시 붙고 이어 붙인다. 우리가 모르는 이유로 끊긴 것을 영구 실패로 읽으면,
 * 실제로는 회복 가능한 상황에서 사람이 서버를 다시 띄우기 전까지 메시지가 들어오지 않는다.
 */
enum DiscordCloseCode {

    /** 우리가 모르는 오류. 이어 붙일 수 있다. */
    UNKNOWN_ERROR(4000, true, true),

    /** 잘못된 opcode를 보냈다. 우리 버그이지만 연결은 다시 열 수 있다. */
    UNKNOWN_OPCODE(4001, true, true),

    /** 우리가 보낸 페이로드를 읽지 못했다. */
    DECODE_ERROR(4002, true, true),

    /** IDENTIFY 전에 다른 것을 보냈다. 세션이 없으므로 새로 연다. */
    NOT_AUTHENTICATED(4003, true, false),

    /** <b>봇 토큰이 틀렸다.</b> 다시 붙어도 같은 답이므로 멈춘다. */
    AUTHENTICATION_FAILED(4004, false, false),

    /** 이미 인증된 연결에 IDENTIFY를 또 보냈다. */
    ALREADY_AUTHENTICATED(4005, true, true),

    /** RESUME에 실은 순번이 맞지 않는다. 새 세션을 연다. */
    INVALID_SEQUENCE(4007, true, false),

    /** 너무 빨리 보냈다. 다시 붙되 서둘러서는 안 된다. */
    RATE_LIMITED(4008, true, true),

    /** 세션이 만료됐다. 이어 붙일 것이 남아 있지 않다. */
    SESSION_TIMED_OUT(4009, true, false),

    /** 샤드 설정이 틀렸다. 설정을 고치기 전에는 같은 답이다. */
    INVALID_SHARD(4010, false, false),

    /** 샤딩이 필요하다. 코드를 고치기 전에는 같은 답이다. */
    SHARDING_REQUIRED(4011, false, false),

    /** Gateway 버전이 틀렸다. 설정을 고치기 전에는 같은 답이다. */
    INVALID_API_VERSION(4012, false, false),

    /** intent 값이 잘못됐다. 설정을 고치기 전에는 같은 답이다. */
    INVALID_INTENTS(4013, false, false),

    /**
     * <b>허용되지 않은 intent를 요청했다.</b> 우리가 {@code MESSAGE_CONTENT}를 요구하는데 앱 콘솔에서
     * 그 privileged intent가 꺼져 있으면 여기로 끊긴다. 콘솔을 고치기 전에는 몇 번을 붙어도 같다.
     */
    DISALLOWED_INTENTS(4014, false, false);

    private final int code;
    private final boolean reconnectable;
    private final boolean resumable;

    DiscordCloseCode(int code, boolean reconnectable, boolean resumable) {
        this.code = code;
        this.reconnectable = reconnectable;
        this.resumable = resumable;
    }

    int code() {
        return code;
    }

    /** 다시 붙어 볼 만한가. 아니면 설정이나 자격 증명을 사람이 고쳐야 한다. */
    boolean isReconnectable() {
        return reconnectable;
    }

    /** 끊긴 세션을 이어 붙일 수 있는가. 아니면 새 세션을 연다. */
    boolean isResumable() {
        return resumable;
    }

    static Optional<DiscordCloseCode> of(int code) {
        return Arrays.stream(values()).filter(known -> known.code == code).findFirst();
    }

    /** 표에 없는 코드는 다시 붙고 이어 붙인다. 모르는 이유를 영구 실패로 읽지 않는다. */
    static boolean reconnectsAfter(int code) {
        return of(code).map(DiscordCloseCode::isReconnectable).orElse(true);
    }

    static boolean resumesAfter(int code) {
        return of(code).map(DiscordCloseCode::isResumable).orElse(true);
    }
}

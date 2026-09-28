package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;

/**
 * Slack Events API가 보내는 요청 본문. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>최상위 {@code type}은 세 가지다. {@code url_verification}은 주소 소유 확인이고,
 * {@code event_callback}이 실제 이벤트를 감싸며, {@code app_rate_limited}는 우리가 이벤트 한도를 넘겨
 * Slack이 전달을 <b>버렸다</b>는 통보다. 모르는 type에 예외를 던지지 않는다 — 2xx를 받지 못한 Slack은
 * 같은 요청을 세 번 다시 보내고, 그런 실패가 쌓이면 이벤트 구독 자체를 꺼 버린다. 우리가 다룰 메시지가
 * 없다는 것과 요청이 잘못됐다는 것은 다른 말이다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record SlackEventPayload(
        String type,
        String challenge,
        @JsonProperty("team_id") String teamId,
        List<Authorization> authorizations,
        Event event) {

    private static final String HANDSHAKE = "url_verification";
    private static final String EVENT_CALLBACK = "event_callback";
    private static final String RATE_LIMITED = "app_rate_limited";

    /**
     * 이 이벤트를 우리에게 오게 만든 <b>설치</b>. 문서: "Installations are defined by a combination of the
     * installing Enterprise org, workspace, and user (represented by {@code enterprise_id},
     * {@code team_id}, and {@code user_id})".
     *
     * <p>메시지를 쓴 사람({@code event.user})이 아니라 이 항목이 연동을 되찾는 열쇠다. 우리는 user
     * 스코프로만 설치하므로 {@code is_bot}은 거짓이지만, 봇 항목이 섞여 오는 설치 형태를 대비해 사람
     * 항목만 고른다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Authorization(
            @JsonProperty("team_id") String teamId,
            @JsonProperty("user_id") String userId,
            @JsonProperty("is_bot") Boolean isBot) {

        boolean isUser() {
            return !Boolean.TRUE.equals(isBot) && notBlank(userId);
        }

        /**
         * {@code IntegrationAccountResponse.subject()}가 {@code auth.test}로 만드는 것과 <b>같은
         * 형식</b>이어야 한다. 어긋나면 연동을 찾지 못해 그 워크스페이스의 모든 메시지가 조용히 버려진다.
         */
        Optional<String> subject(String fallbackTeamId) {
            String team = notBlank(teamId) ? teamId : fallbackTeamId;
            return notBlank(team) ? Optional.of(team + ":" + userId) : Optional.empty();
        }
    }

    /**
     * {@code message} 이벤트 하나.
     *
     * <p>본문이 {@code text}에 인라인으로 실려 온다 — Slack에게는 {@code materialize}가 부를 곳이 없다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Event(
            String type,
            String subtype,
            String channel,
            String user,
            String text,
            String ts,
            @JsonProperty("bot_id") String botId,
            Boolean hidden) {

        private static final String MESSAGE = "message";
        private static final int TIMESTAMP_FRACTION_DIGITS = 6;

        /**
         * 사람이 직접 쓴 새 메시지만 통과시킨다. 우리가 찾는 것은 일정 이야기이고, 그것은 사람이 쓴
         * 본문에 있다.
         *
         * <p>{@code subtype}이 붙은 것은 <b>전부</b> 버린다. 33가지 하위 유형 중 일정이 들어 있을 만한
         * 것이 거의 없다 — {@code channel_join} / {@code channel_leave} / {@code channel_topic} 같은
         * 것은 방 관리 잡음이고, {@code bot_message}는 CI·알림봇이 쏟아내는 양이 사람 대화를 덮는다.
         * {@code message_changed} / {@code message_deleted}는 본문이 최상위 {@code text}에 있지도 않고,
         * 편집본의 {@code ts}는 원본과 같아 중복 제거에 걸려 어차피 저장되지 않는다.
         *
         * <p>스레드 답글은 {@code subtype}이 없고 {@code thread_ts}만 더 붙으므로 그대로 통과한다 —
         * 일정 조율은 스레드에서 오가는 일이 많아 여기서 잘리면 안 된다.
         *
         * <p>좁게 시작한다. 버린 유형은 필요해지면 하나씩 열 수 있지만, 잘못 저장한 메시지는 사용자가
         * 동의한 적 없는 대화가 우리 저장소에 남았다는 뜻이라 되돌리기 어렵다.
         */
        boolean carriesUserText() {
            return MESSAGE.equals(type)
                    && subtype == null
                    && !Boolean.TRUE.equals(hidden)
                    // 하위 유형 없이 bot_id만 달고 오는 앱 메시지가 있다. 사람이 쓴 것이 아니다.
                    && !notBlank(botId)
                    && notBlank(user)
                    && notBlank(channel)
                    && notBlank(ts)
                    && notBlank(text);
        }

        /**
         * 저장할 좌표. 쓸 수 없는 이벤트면 비어 있다.
         *
         * <p>{@code externalMessageId}는 {@code ts}다. 한 채널 안에서 유일하고 편집·삭제 이벤트도 같은
         * 값을 가리키므로 중복 제거의 열쇠로 맞다. 쓴 사람은 {@code user}다 — 방 묶음 안에서 같은 사람인지 가리는 데만 쓴다.
         */
        Optional<InboundMessageRef> toRef(String externalAccountId) {
            if (!carriesUserText()) {
                return Optional.empty();
            }
            return occurredAt().map(at -> new InboundMessageRef(externalAccountId, channel, ts, at, user));
        }

        /**
         * {@code ts}는 {@code "1355517523.000005"} 꼴의 유닉스 시각이다. 소수점 아래는 같은 초 안의
         * 순서를 매기는 값이므로 마이크로초로 읽으면 순서가 보존된다. 읽을 수 없는 값이면 시각을 지어내지
         * 않고 그 메시지를 버린다.
         */
        private Optional<Instant> occurredAt() {
            int dot = ts.indexOf('.');
            try {
                if (dot < 0) {
                    return Optional.of(Instant.ofEpochSecond(Long.parseLong(ts)));
                }
                long seconds = Long.parseLong(ts.substring(0, dot));
                long micros = Long.parseLong(padded(ts.substring(dot + 1)));
                return Optional.of(Instant.ofEpochSecond(seconds, micros * 1_000L));
            } catch (NumberFormatException | ArithmeticException e) {
                return Optional.empty();
            }
        }

        private static String padded(String fraction) {
            if (fraction.length() >= TIMESTAMP_FRACTION_DIGITS) {
                return fraction.substring(0, TIMESTAMP_FRACTION_DIGITS);
            }
            return fraction + "0".repeat(TIMESTAMP_FRACTION_DIGITS - fraction.length());
        }
    }

    /** 값이 있으면 그대로 되돌려 줄 확인 문자열이고, 이 요청에 저장할 메시지는 없다. */
    Optional<String> handshakeChallenge() {
        return HANDSHAKE.equals(type) && notBlank(challenge) ? Optional.of(challenge) : Optional.empty();
    }

    boolean isEventCallback() {
        return EVENT_CALLBACK.equals(type);
    }

    /** Slack이 우리 한도 초과로 이벤트를 버렸다. 저장할 것은 없지만 조용히 지나가면 안 되는 신호다. */
    boolean isRateLimited() {
        return RATE_LIMITED.equals(type);
    }

    /** 이 이벤트가 도달한 우리 설치의 계정 식별자. */
    Optional<String> externalAccountId() {
        if (authorizations == null) {
            return Optional.empty();
        }
        return authorizations.stream()
                .filter(Objects::nonNull)
                .filter(Authorization::isUser)
                .flatMap(authorization -> authorization.subject(teamId).stream())
                .findFirst();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}

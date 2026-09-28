package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;

/**
 * {@code MESSAGE_CREATE}가 실어 오는 메시지 객체. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p>본문이 {@code content}에 인라인으로 실려 온다 — Discord에게는 본문을 다시 물을 곳이 없다. 값이
 * 비어 있으면 첨부만 있는 메시지라는 뜻이다. {@code MESSAGE_CONTENT} intent가 꺼져 있어도 본문이 비지만
 * 그 경우는 접속 자체가 close code 4014로 끊기므로, 여기까지 온 빈 본문은 정말로 글자가 없는 것이다.
 *
 * <p>{@code timestamp}를 문자열로 받아 직접 읽는다. Jackson의 JSR-310 모듈이 등록돼 있는지에 이 DTO의
 * 해석이 달라지면, 어떤 {@code ObjectMapper}가 주입되느냐에 따라 시각이 조용히 달라진다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record DiscordMessage(
        String id,
        @JsonProperty("channel_id") String channelId,
        @JsonProperty("guild_id") String guildId,
        String content,
        String timestamp,
        Integer type,
        @JsonProperty("webhook_id") String webhookId,
        Author author) {

    /**
     * 사람이 방금 친 메시지의 종류. 문서의 Message Types 표에서 {@code DEFAULT}(0)와 {@code REPLY}(19)
     * 둘이다.
     *
     * <p>나머지는 방 관리 잡음이다 — 입장 알림(7), 고정 알림(6), 부스트 알림(8~11), 스레드 시작
     * 알림(18·21) 어디에도 일정 이야기가 들어 있지 않다. 답글은 일정 조율이 실제로 오가는 자리라 반드시
     * 남긴다. 좁게 시작한다. 버린 종류는 필요해지면 열 수 있지만, 잘못 저장한 메시지는 사용자가 동의한
     * 적 없는 대화가 우리 저장소에 남았다는 뜻이라 되돌리기 어렵다.
     */
    private static final Set<Integer> USER_WRITTEN_TYPES = Set.of(0, 19);

    /** 메시지를 쓴 주체. {@code bot}은 봇 계정이 쓴 것에만 붙는다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Author(String id, Boolean bot) {

        boolean isBot() {
            return Boolean.TRUE.equals(bot);
        }
    }

    /**
     * 저장할 좌표. 쓸 수 없는 이벤트면 비어 있다.
     *
     * <p>{@code externalAccountId}는 <b>길드 id</b>다. Discord 연동 하나는 봇이 들어간 서버 하나이고,
     * {@code IntegrationIdentity.installedInto}가 연동 행에 넣는 것도 그 길드 id다. 한 글자라도 다르면
     * 연동을 찾지 못해 모든 메시지가 조용히 버려진다.
     *
     * <p>{@code externalRoomId}는 채널 id다. 방 목록이 {@code GET /guilds/&#123;id&#125;/channels}의
     * {@code id}를 그대로 쓰므로 같은 값이다. 쓴 사람은 {@code author.id}다 — 방 묶음 안에서 같은 사람인지 가리는 데만 쓴다.
     */
    Optional<InboundMessageRef> toRef() {
        if (!carriesUserText()) {
            return Optional.empty();
        }
        return occurredAt().map(at -> new InboundMessageRef(guildId, channelId, id, at, author.id()));
    }

    /**
     * 사람이 길드 채널에 직접 쓴 새 메시지만 통과시킨다.
     *
     * <p>봇이 쓴 것은 버린다. 우리 봇이 보낸 것까지 저장되면 우리가 쓴 글을 우리가 다시 해석하고, 알림봇
     * 하나가 쏟아내는 양이 사람 대화를 덮는다. 웹훅으로 들어온 메시지도 같은 이유로 버린다 — 작성자가
     * 봇으로 표시되지 않는 웹훅 게시물이 있어서 {@code author.bot}만으로는 걸러지지 않는다.
     *
     * <p>{@code guild_id}가 없는 것도 버린다. DM은 어느 연동으로 들어온 것인지 말해 줄 길드가 없고,
     * 길드 없이는 연동을 되찾을 열쇠가 없다.
     */
    private boolean carriesUserText() {
        return notBlank(guildId)
                && notBlank(channelId)
                && notBlank(id)
                && notBlank(content)
                && type != null
                && USER_WRITTEN_TYPES.contains(type)
                && !notBlank(webhookId)
                && author != null
                && !author.isBot()
                && notBlank(author.id());
    }

    /**
     * {@code timestamp}는 오프셋이 붙은 ISO-8601이다({@code 2026-08-30T12:00:00.000000+00:00}). 읽을 수
     * 없으면 시각을 지어내지 않고 그 메시지를 버린다 — 틀린 시각으로 저장된 일정 이야기는 나중에
     * 되돌릴 방법이 없다.
     */
    private Optional<Instant> occurredAt() {
        if (!notBlank(timestamp)) {
            return Optional.empty();
        }
        try {
            return Optional.of(OffsetDateTime.parse(timestamp).toInstant());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}

package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationInstallation;
import com.jaeychoi.omnime.domain.integration.message.InboundEventVerificationFailedException;
import com.jaeychoi.omnime.domain.integration.message.InboundMessage;
import com.jaeychoi.omnime.domain.integration.message.InboundMessageRef;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;

/**
 * Discord 수신 어댑터의 계약.
 *
 * <p>가장 조용한 실패가 식별자다. {@code externalAccountId}가 연동을 저장할 때 쓴 값과 한 글자라도
 * 다르면 {@code reaches}가 그 길드의 연동을 받는 사람에서 빼고 모든 메시지가 소리 없이 버려진다 — 에러도
 * 로그도 남지 않는다.
 *
 * <p>두 번째는 봇 메시지다. 걸러지지 않으면 우리가 보낸 것과 알림봇이 쏟아내는 것이 사람 대화를 덮는다.
 */
class DiscordInboundEventGatewayTest {

    private static final String GUILD_ID = "1405939840653983744";
    private static final String CHANNEL_ID = "1405939841094647922";
    private static final String MESSAGE_ID = "1411000000000000001";
    private static final String AUTHOR_ID = "300000000000000001";

    private final DiscordMessageBodies bodies = new DiscordMessageBodies();
    private final DiscordFrameOrigin origin = new DiscordFrameOrigin(new SecureRandom());
    private final DiscordInboundEventGateway gateway =
            new DiscordInboundEventGateway(new ObjectMapper(), bodies, origin);

    /** 카탈로그의 {@code provider_key}와 같아야 유스케이스가 이 어댑터를 고른다. */
    @Test
    void answersToTheDiscordProviderKey() {
        assertThat(gateway.providerKey()).isEqualTo("discord");
    }

    /** 우리 Gateway 연결에서 읽은 프레임은 통과한다. 서명은 없고 확인할 것은 출처뿐이다. */
    @Test
    void acceptsAFrameThatCameOffTheGatewayConnectionThisProcessHolds() {
        assertThatCode(() -> gateway.verify(frame(messageCreate("내일 3시에 회의")))).doesNotThrowAnyException();
    }

    /**
     * <b>같은 수신 경로가 인증 없이 HTTP로도 열려 있다.</b> {@code POST /v1/integrations/discord/events}에
     * 프레임 모양의 본문을 넣으면 이 어댑터로 이어지므로, 출처를 확인하지 않으면 길드 id와 채널 id만 아는
     * 사람이 우리 저장소에 아무 문장이나 넣을 수 있다 — 그리고 그 문장은 그대로 AI 해석으로 넘어간다.
     */
    @Test
    void rejectsAFrameThatSomebodyPostedToTheOpenHttpEndpointInstead() {
        RawInboundEvent posted =
                new RawInboundEvent("discord", messageCreate("내일 3시에 회의").getBytes(StandardCharsets.UTF_8), Map.of());

        assertThatThrownBy(() -> gateway.verify(posted)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** 표시를 지어내도 통하지 않는다. 그 값은 프로세스 밖으로 나가지 않는다. */
    @Test
    void rejectsAFrameThatGuessedAtTheMarkerWeStampOnOurOwnFrames() {
        RawInboundEvent posted = new RawInboundEvent(
                "discord",
                messageCreate("내일 3시에 회의").getBytes(StandardCharsets.UTF_8),
                Map.of(DiscordFrameOrigin.HEADER, "not-the-token-this-process-made"));

        assertThatThrownBy(() -> gateway.verify(posted)).isInstanceOf(InboundEventVerificationFailedException.class);
    }

    /** Gateway에는 주소 소유 확인이 없다. 되돌려 줄 것이 없다. */
    @Test
    void hasNothingToEchoBackBecauseTheGatewayNeverVerifiesAnAddress() {
        assertThat(gateway.handshake(frame(messageCreate("내일 3시에 회의")))).isEmpty();
    }

    /**
     * <b>연동을 되찾는 유일한 열쇠.</b> Discord 연동 하나는 봇이 들어간 길드 하나이므로
     * {@code IntegrationIdentity.installedInto}가 연동 행에 넣는 것도 길드 id다. 어긋나면 그 서버의
     * 모든 메시지가 조용히 버려진다.
     */
    @Test
    void buildsTheExternalAccountIdInTheSameShapeTheConnectionWasStoredWith() {
        String connected = new IntegrationIdentity(AUTHOR_ID, null, "someone")
                .installedInto(new IntegrationInstallation(GUILD_ID, "HomeServer"))
                .subject();

        List<InboundMessageRef> refs = gateway.parse(frame(messageCreate("내일 3시에 회의")));

        assertThat(refs).singleElement().satisfies(ref -> assertThat(ref.externalAccountId())
                .isEqualTo(connected));
    }

    /**
     * 채널 id와 메시지 id가 좌표다. 채널 id는 방 목록이 {@code externalId}로 쓰는 값과 같아야 "고른
     * 방인지" 검사를 통과하고, 메시지 id는 중복 제거의 열쇠다.
     */
    @Test
    void readsTheChannelAndMessageIdAsTheCoordinates() {
        assertThat(gateway.parse(frame(messageCreate("내일 3시에 회의"))))
                .singleElement()
                .satisfies(ref -> {
                    assertThat(ref.externalRoomId()).isEqualTo(CHANNEL_ID);
                    assertThat(ref.externalMessageId()).isEqualTo(MESSAGE_ID);
                    assertThat(ref.occurredAt()).isEqualTo(Instant.parse("2026-08-30T12:00:00.250Z"));
                    assertThat(ref.externalAuthorId()).as("쓴 사람").isEqualTo(AUTHOR_ID);
                });
    }

    /** 오프셋이 UTC가 아니어도 같은 순간으로 읽는다. 시각이 틀리면 저장된 일정 이야기의 순서가 어긋난다. */
    @Test
    void readsATimestampThatCarriesANonUtcOffset() {
        String body = messageCreate("내일 3시에 회의")
                .replace("2026-08-30T12:00:00.250000+00:00", "2026-08-30T21:00:00.250000+09:00");

        assertThat(gateway.parse(frame(body))).singleElement().satisfies(ref -> assertThat(ref.occurredAt())
                .isEqualTo(Instant.parse("2026-08-30T12:00:00.250Z")));
    }

    /** 본문이 프레임에 실려 오므로 제공자를 다시 부르지 않는다. */
    @Test
    void materializesTheBodyThatArrivedInsideTheFrame() {
        RawInboundEvent event = frame(messageCreate("내일 3시에 회의"));
        InboundMessageRef ref = gateway.parse(event).getFirst();

        InboundMessage message = gateway.materialize(null, ref);

        assertThat(message.text()).isEqualTo("내일 3시에 회의");
        assertThat(message.ref()).isEqualTo(ref);
    }

    /**
     * 좌표만 있고 본문이 없으면 실패한다. 빈 본문을 저장하면 사용자에게는 "내용 없는 메시지"로 남고
     * Gateway에는 다시 물어볼 곳이 없어 그 상태가 그대로 굳는다.
     */
    @Test
    void refusesToMaterializeACoordinateThisThreadNeverParsed() {
        InboundMessageRef never = new InboundMessageRef(
                GUILD_ID, CHANNEL_ID, "9999999999999999999", Instant.parse("2026-08-30T12:00:00Z"), null);

        assertThatThrownBy(() -> gateway.materialize(null, never)).isInstanceOf(IllegalStateException.class);
    }

    /** 이벤트 하나가 끝나면 본문을 비운다. 사용자 본문을 스레드 풀의 스레드에 남겨 두지 않는다. */
    @Test
    void forgetsTheBodyOfThePreviousEventWhenTheNextOneIsParsed() {
        InboundMessageRef first =
                gateway.parse(frame(messageCreate("내일 3시에 회의"))).getFirst();

        gateway.parse(frame(messageCreate("모레 5시로 미뤄요").replace(MESSAGE_ID, "1411000000000000002")));

        assertThatThrownBy(() -> gateway.materialize(null, first)).isInstanceOf(IllegalStateException.class);
    }

    /**
     * 봇이 쓴 것은 버린다. 우리 봇이 보낸 것까지 저장되면 우리가 쓴 글을 우리가 다시 해석하고, 알림봇
     * 하나가 쏟아내는 양이 사람 대화를 덮는다.
     */
    @Test
    void dropsMessagesWrittenByBotsIncludingOurOwn() {
        String body = messageCreate("build failed").replace("\"bot\": false", "\"bot\": true");

        assertThat(gateway.parse(frame(body))).isEmpty();
    }

    /** 웹훅 게시물은 작성자가 봇으로 표시되지 않을 수 있어 {@code webhook_id}로 따로 거른다. */
    @Test
    void dropsMessagesThatCameInThroughAChannelWebhook() {
        String body = messageCreate("alert firing")
                .replace("\"type\": 0", "\"type\": 0, \"webhook_id\": \"1409000000000000001\"");

        assertThat(gateway.parse(frame(body))).isEmpty();
    }

    /** 남이 쓴 메시지도 우리가 고른 방에 있으면 받아야 한다. 우리 계정이 쓴 것만 남기면 연동이 무의미하다. */
    @Test
    void keepsMessagesWrittenBySomeoneElseInTheGuild() {
        String body = messageCreate("그럼 목요일 어때요").replace(AUTHOR_ID, "300000000000000009");

        assertThat(gateway.parse(frame(body))).hasSize(1);
    }

    /** 답글은 일정 조율이 실제로 오가는 자리다. 여기서 잘리면 정작 필요한 메시지가 들어오지 않는다. */
    @Test
    void keepsRepliesBecauseThatIsWhereSchedulingActuallyHappens() {
        String body = messageCreate("그럼 목요일 어때요").replace("\"type\": 0", "\"type\": 19");

        assertThat(gateway.parse(frame(body))).hasSize(1);
    }

    /**
     * 방 관리 잡음은 버린다. 입장 알림·고정 알림·부스트 알림 어디에도 일정 이야기가 없다. 좁게 시작한다 —
     * 버린 종류는 열 수 있지만 잘못 저장한 메시지는 되돌리기 어렵다.
     */
    @Test
    void dropsSystemMessagesThatNobodyTyped() {
        assertThat(gateway.parse(frame(messageCreate("joined").replace("\"type\": 0", "\"type\": 7"))))
                .as("GUILD_MEMBER_JOIN")
                .isEmpty();
        assertThat(gateway.parse(frame(messageCreate("pinned").replace("\"type\": 0", "\"type\": 6"))))
                .as("CHANNEL_PINNED_MESSAGE")
                .isEmpty();
    }

    /**
     * DM에는 {@code guild_id}가 없다. 길드가 없으면 어느 연동으로 들어온 것인지 말해 줄 열쇠가 없고,
     * 계정을 추측해 저장하면 아무도 고른 적 없는 대화가 우리 저장소에 남는다.
     */
    @Test
    void dropsDirectMessagesThatBelongToNoGuild() {
        String body = messageCreate("안녕하세요").replace("\"guild_id\": \"" + GUILD_ID + "\",", "");

        assertThat(gateway.parse(frame(body))).isEmpty();
    }

    /** 첨부만 있는 메시지에는 읽을 글자가 없다. 빈 본문을 일정 이야기로 해석할 것이 없다. */
    @Test
    void dropsAMessageThatCarriesNoText() {
        assertThat(gateway.parse(frame(messageCreate("")))).isEmpty();
    }

    /** 시각을 읽지 못하면 지어내지 않고 그 메시지를 버린다. 틀린 시각의 일정은 되돌릴 방법이 없다. */
    @Test
    void dropsAMessageWhoseTimestampCannotBeRead() {
        String body = messageCreate("내일 3시에 회의").replace("2026-08-30T12:00:00.250000+00:00", "언젠가");

        assertThat(gateway.parse(frame(body))).isEmpty();
    }

    /**
     * 우리가 다루지 않는 dispatch 이벤트는 빈 목록이다. 구독한 intent가 메시지 말고도 여러 가지를 주고,
     * 그것들에 예외를 던지면 프레임 하나가 연결을 흔든다.
     */
    @Test
    void ignoresDispatchEventsOtherThanMessageCreate() {
        assertThat(gateway.parse(frame(messageCreate("고쳤어요").replace("\"MESSAGE_CREATE\"", "\"MESSAGE_UPDATE\""))))
                .as("MESSAGE_UPDATE")
                .isEmpty();
        assertThat(gateway.parse(frame(
                        """
                        {"t":"TYPING_START","s":7,"op":0,"d":{"user_id":"300000000000000001","channel_id":"%s"}}
                        """
                                .formatted(CHANNEL_ID))))
                .as("TYPING_START")
                .isEmpty();
    }

    /** 제어 프레임에는 저장할 메시지가 없다. HELLO는 하트비트 주기를 알려 줄 뿐이다. */
    @Test
    void ignoresControlFramesThatCarryNoEventAtAll() {
        assertThat(gateway.parse(frame("{\"op\":10,\"d\":{\"heartbeat_interval\":41250},\"s\":null,\"t\":null}")))
                .as("HELLO")
                .isEmpty();
        assertThat(gateway.parse(frame("{\"op\":11,\"d\":null,\"s\":null,\"t\":null}")))
                .as("HEARTBEAT ACK")
                .isEmpty();
    }

    /** 클라이언트가 만드는 것과 같은 모양. 우리 연결에서 읽었다는 표시가 함께 실린다. */
    private RawInboundEvent frame(String body) {
        return new RawInboundEvent("discord", body.getBytes(StandardCharsets.UTF_8), origin.headers());
    }

    /** 문서의 MESSAGE_CREATE 예제 모양 그대로. 겉봉이 {@code op} 0 dispatch이고 {@code t}가 이벤트 이름이다. */
    /**
     * 같은 길드의 연동만 받는다. Discord 연동은 길드 단위라, 예전에 이 길드의 연동을 전부 찾아 고른 방으로
     * 거르던 것과 같은 사람들이다.
     */
    @Test
    void reachesSubscribersOfTheSameGuildOnly() {
        InboundMessageRef ref = new InboundMessageRef(GUILD_ID, CHANNEL_ID, MESSAGE_ID, Instant.EPOCH, null);

        assertThat(gateway.reaches(ref, discordConnection(GUILD_ID))).isTrue();
        assertThat(gateway.reaches(ref, discordConnection("another-guild"))).isFalse();
    }

    private static IntegrationConnection discordConnection(String guildId) {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "discord",
                guildId,
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                "access-1",
                "refresh-1",
                null,
                null,
                Instant.EPOCH,
                null,
                null,
                null);
    }

    private static String messageCreate(String content) {
        return """
                {
                  "t": "MESSAGE_CREATE",
                  "s": 3,
                  "op": 0,
                  "d": {
                    "id": "%s",
                    "channel_id": "%s",
                    "guild_id": "%s",
                    "content": "%s",
                    "timestamp": "2026-08-30T12:00:00.250000+00:00",
                    "edited_timestamp": null,
                    "type": 0,
                    "tts": false,
                    "author": {
                      "id": "%s",
                      "username": "somagochi",
                      "global_name": "소마고치",
                      "bot": false
                    },
                    "attachments": [],
                    "embeds": [],
                    "mentions": []
                  }
                }
                """
                .formatted(MESSAGE_ID, CHANNEL_ID, GUILD_ID, content, AUTHOR_ID);
    }
}

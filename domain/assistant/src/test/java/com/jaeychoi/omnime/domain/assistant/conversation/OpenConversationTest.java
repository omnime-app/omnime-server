package com.jaeychoi.omnime.domain.assistant.conversation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

class OpenConversationTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final UUID user = UUID.randomUUID();
    private final List<AgentMessage> stored = new ArrayList<>();
    private AgentConversation latest;
    private int started;

    private final ConversationStore store = new ConversationStore() {
        @Override
        public Optional<AgentConversation> latest(UUID userId, AgentChannel channel) {
            return Optional.ofNullable(latest);
        }

        @Override
        public AgentConversation start(UUID userId, AgentChannel channel, Instant at) {
            started++;
            return new AgentConversation(UUID.randomUUID(), userId, channel, at, at);
        }

        @Override
        public void append(
                UUID conversationId, UUID ownerId, String agentKey, List<AgentMessage> messages, Instant at) {}

        @Override
        public List<AgentMessage> lastMessages(UUID conversationId, UUID ownerId, int limit) {
            return latest != null && conversationId.equals(latest.id()) ? stored : List.of();
        }

        @Override
        public int deleteInactiveSince(Instant before) {
            return 0;
        }
    };

    private OpenConversation at(String instant, int historyChars) {
        return new OpenConversation(
                store,
                Clock.fixed(Instant.parse(instant), ZoneOffset.UTC),
                Duration.ofHours(1),
                historyChars,
                new ToolResultCompaction(300));
    }

    private void lastSpokeAt(String instant) {
        Instant at = Instant.parse(instant);
        latest = new AgentConversation(UUID.randomUUID(), user, AgentChannel.APP, at, at);
    }

    @Test
    void continuesTheSameDaysConversation() {
        lastSpokeAt("2026-10-27T00:30:00Z");

        var opened = at("2026-10-27T12:00:00Z", 1000).open(user, AgentChannel.APP, SEOUL);

        assertThat(opened.conversation()).isEqualTo(latest);
        assertThat(started).isZero();
    }

    @Test
    void continuesAcrossMidnightWithinTheGap() {
        lastSpokeAt("2026-10-27T14:40:00Z");

        var opened = at("2026-10-27T15:10:00Z", 1000).open(user, AgentChannel.APP, SEOUL);

        assertThat(opened.conversation()).isEqualTo(latest);
    }

    @Test
    void startsANewConversationOnAnotherDayAfterTheGap() {
        lastSpokeAt("2026-10-26T10:00:00Z");
        stored.add(AgentMessage.user("어제 말"));

        var opened = at("2026-10-27T03:00:00Z", 1000).open(user, AgentChannel.APP, SEOUL);

        assertThat(opened.conversation()).isNotEqualTo(latest);
        assertThat(opened.history()).isEmpty();
        assertThat(started).isOne();
    }

    @Test
    void clipsHistoryAtAUserTurnSoNoToolResultLosesItsCall() {
        lastSpokeAt("2026-10-27T03:00:00Z");
        stored.addAll(List.of(
                AgentMessage.user("첫 말 ".repeat(20)),
                AgentMessage.assistant("", List.of(new ToolCall("c1", "list", null))),
                AgentMessage.toolResult("c1", "결과 ".repeat(20)),
                AgentMessage.assistant("답", List.of()),
                AgentMessage.user("둘째 말"),
                AgentMessage.assistant("둘째 답", List.of())));

        var opened = at("2026-10-27T03:10:00Z", 40).open(user, AgentChannel.APP, SEOUL);

        assertThat(opened.history()).extracting(AgentMessage::text).containsExactly("둘째 말", "둘째 답");
    }

    @Test
    void aLongEarlierToolResultIsCountedShortSoTheEarlierUserTurnStays() {
        lastSpokeAt("2026-10-27T03:00:00Z");
        String longResult = "{\"count\":40,\"items\":["
                + "{\"kind\":\"schedule\",\"ref\":\"s1\",\"title\":\"치과\",\"location\":\"강남역 3번 출구 앞 건물 5층\"},"
                        .repeat(40)
                + "{\"kind\":\"schedule\",\"ref\":\"s2\",\"title\":\"회의\"}]}";
        stored.addAll(List.of(
                AgentMessage.user("첫 말"),
                AgentMessage.assistant("", List.of(new ToolCall("c1", "list_schedules", null))),
                AgentMessage.toolResult("c1", longResult),
                AgentMessage.assistant("첫 답", List.of()),
                AgentMessage.user("둘째 말"),
                AgentMessage.assistant("둘째 답", List.of())));

        var opened = at("2026-10-27T03:10:00Z", 600).open(user, AgentChannel.APP, SEOUL);

        assertThat(longResult.length()).isGreaterThan(600);
        assertThat(opened.history()).hasSize(6);
        assertThat(opened.history().getFirst().text()).isEqualTo("첫 말");
        assertThat(opened.history().get(2).text()).hasSizeLessThanOrEqualTo(300).contains("s1");
        assertThat(opened.history().get(2).toolCallId()).contains("c1");
    }

    @Test
    void toolCallArgumentsCountAgainstTheBudget() {
        lastSpokeAt("2026-10-27T03:00:00Z");
        var arguments = new com.fasterxml.jackson.databind.ObjectMapper()
                .createObjectNode()
                .put("text", "인자 ".repeat(30));
        stored.addAll(List.of(
                AgentMessage.user("첫 말"),
                AgentMessage.assistant("", List.of(new ToolCall("c1", "propose_memo", arguments))),
                AgentMessage.toolResult("c1", "{\"items\":[]}"),
                AgentMessage.assistant("첫 답", List.of()),
                AgentMessage.user("둘째 말"),
                AgentMessage.assistant("둘째 답", List.of())));

        var opened = at("2026-10-27T03:10:00Z", 60).open(user, AgentChannel.APP, SEOUL);

        assertThat(opened.history()).extracting(AgentMessage::text).containsExactly("둘째 말", "둘째 답");
    }
}

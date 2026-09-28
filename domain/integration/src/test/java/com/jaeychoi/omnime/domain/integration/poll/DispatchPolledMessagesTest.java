package com.jaeychoi.omnime.domain.integration.poll;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningGateway;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/** 보낼 상자에서 선별 대기열로. 실은 것만 지우고, 싣지 못한 것은 남겨 다음 회차가 잇는다. */
class DispatchPolledMessagesTest {

    private static final Instant NOW = Instant.parse("2026-09-26T00:00:00Z");
    private static final UUID CONNECTION_ID = UUID.randomUUID();

    private final InMemoryPolledRooms outbox = new InMemoryPolledRooms();
    private final List<ScreeningCandidate> submitted = new ArrayList<>();

    /**
     * 밴드는 읽어 온 연동 한 사람 몫이다. 읽기가 연동마다 자기 간격·자기 지문으로 돌아 "한 번 받기"가
     * 성립하지 않고, 남이 읽어 온 글을 나눠 받으면 연결하기 전의 글을 가져오지 않는다는 규칙이 깨진다.
     */
    @Test
    void submitsPendingMessagesAsScreeningCandidatesForTheConnectionThatReadThemAndDeletesThem() {
        PolledMessage message = put("p1#0123456789abcdef", "운동회 날짜가 바뀌었어요", NOW);

        int sent = dispatcher(submitted::add).dispatch();

        assertThat(sent).isEqualTo(1);
        assertThat(submitted)
                .containsExactly(new ScreeningCandidate(
                        CONNECTION_ID,
                        List.of(CONNECTION_ID),
                        "band-1",
                        message.externalMessageId(),
                        message.text(),
                        message.occurredAt(),
                        NOW,
                        null));
        assertThat(submitted.getFirst().bundled()).as("밴드 글은 방 묶음에 들어가지 않는다").isFalse();
        assertThat(outbox.outbox).isEmpty();
    }

    /** 대기열이 받지 않으면 거기서 멈춘다. 이미 실은 것만 지우고 나머지는 다음 회차가 싣는다. */
    @Test
    void keepsWhatTheQueueDidNotTake() {
        put("p1#1", "a", NOW);
        put("p2#2", "b", NOW.plusSeconds(1));
        put("p3#3", "c", NOW.plusSeconds(2));
        MessageScreeningGateway flaky = candidate -> {
            if (!submitted.isEmpty()) {
                throw new IllegalStateException("redis down");
            }
            submitted.add(candidate);
        };

        int sent = dispatcher(flaky).dispatch();

        assertThat(sent).isEqualTo(1);
        assertThat(outbox.outbox.values())
                .extracting(PolledMessage::externalMessageId)
                .containsExactly("p2#2", "p3#3");
    }

    private DispatchPolledMessages dispatcher(MessageScreeningGateway gateway) {
        return new DispatchPolledMessages(outbox, gateway, 100);
    }

    private PolledMessage put(String externalMessageId, String text, Instant fetchedAt) {
        PolledMessage message = new PolledMessage(
                UUID.randomUUID(), CONNECTION_ID, "band-1", externalMessageId, text, NOW.minusSeconds(3600), fetchedAt);
        outbox.outbox.put(message.id(), message);
        return message;
    }
}

package com.jaeychoi.omnime.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.RoomSpeaker;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/** 선별 대기열을 지나도 방 단위로 받은 메시지는 방 묶음에 들어갈 표시(제공자·쓴 사람)를 잃지 않고, 밴드 글은 묶이지 않는다. */
class ScreeningCandidatePayloadTest {

    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void keepsTheRoomSpeakerOfARoomSharedMessage() throws Exception {
        ScreeningCandidate candidate = candidate(new RoomSpeaker("slack", "U123"));

        assertThat(roundTrip(candidate)).isEqualTo(candidate);
    }

    @Test
    void keepsAPolledPostUnbundled() throws Exception {
        ScreeningCandidate candidate = candidate(null);

        ScreeningCandidate read = roundTrip(candidate);

        assertThat(read).isEqualTo(candidate);
        assertThat(read.bundled()).isFalse();
    }

    private ScreeningCandidate roundTrip(ScreeningCandidate candidate) throws Exception {
        String json = objectMapper.writeValueAsString(ScreeningCandidatePayload.from(candidate));
        return objectMapper.readValue(json, ScreeningCandidatePayload.class).toDomain();
    }

    private static ScreeningCandidate candidate(RoomSpeaker speaker) {
        UUID connection = UUID.randomUUID();
        return new ScreeningCandidate(connection, List.of(connection), "C1", "m1", "내일 3시", NOW, NOW, speaker);
    }
}

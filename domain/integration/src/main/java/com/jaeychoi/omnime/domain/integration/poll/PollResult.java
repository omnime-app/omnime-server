package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 방 하나를 읽은 결과. <b>한 번에 저장된다</b> — 보낼 글, 본 글의 지문, 다음 차례가 따로 저장되면 그 사이에
 * 죽었을 때 같은 글을 두 번 싣거나 한 번도 싣지 않는다.
 *
 * @param fingerprints 이번에 읽은 글 id → 지문. 처음 본 글과 그대로인 글이 모두 들어간다
 */
public record PollResult(
        UUID connectionId,
        String externalRoomId,
        Instant polledAt,
        Instant nextPollAt,
        Map<String, String> fingerprints,
        List<PolledMessage> fetched) {

    public PollResult {
        fingerprints = Map.copyOf(fingerprints);
        fetched = List.copyOf(fetched);
    }
}

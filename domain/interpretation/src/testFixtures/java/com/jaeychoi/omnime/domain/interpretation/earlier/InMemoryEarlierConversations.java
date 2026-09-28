package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 요청마다의 앞 턴 번호 표. 실제 어댑터처럼 다시 남기면 갈아 끼운다. */
public final class InMemoryEarlierConversations implements EarlierConversationRepository {

    private final Map<UUID, List<EarlierItem>> stored = new HashMap<>();

    @Override
    public synchronized void save(UUID jobId, List<EarlierItem> items) {
        stored.put(jobId, List.copyOf(items));
    }

    @Override
    public synchronized List<EarlierItem> findByJobId(UUID jobId) {
        return stored.getOrDefault(jobId, List.of());
    }
}

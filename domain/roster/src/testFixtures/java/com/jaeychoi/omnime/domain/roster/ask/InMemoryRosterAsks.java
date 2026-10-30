package com.jaeychoi.omnime.domain.roster.ask;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 물어보기 저장소의 인메모리 대역. */
public class InMemoryRosterAsks implements RosterAsks {

    private final Map<UUID, RosterAsk> asks = new LinkedHashMap<>();

    @Override
    public synchronized void insert(RosterAsk ask) {
        asks.put(ask.id(), ask);
    }

    @Override
    public synchronized Optional<RosterAsk> find(UUID askId) {
        return Optional.ofNullable(asks.get(askId));
    }

    @Override
    public synchronized Optional<RosterAsk> pending(UUID rosterId, UUID userId, LocalDate date, String shiftId) {
        return asks.values().stream()
                .filter(ask -> ask.pending()
                        && ask.rosterId().equals(rosterId)
                        && ask.userId().equals(userId)
                        && ask.date().equals(date)
                        && ask.shiftId().equals(shiftId))
                .findFirst();
    }

    @Override
    public synchronized List<RosterAsk> listByRoster(UUID rosterId) {
        return asks.values().stream()
                .filter(ask -> ask.rosterId().equals(rosterId))
                .sorted(Comparator.comparing(RosterAsk::createdAt).reversed())
                .toList();
    }

    @Override
    public synchronized boolean answer(UUID askId, AskStatus status, Instant now) {
        RosterAsk ask = asks.get(askId);
        if (ask == null || !ask.pending()) {
            return false;
        }
        asks.put(askId, ask.answered(status, now));
        return true;
    }
}

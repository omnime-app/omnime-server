package com.jaeychoi.omnime.domain.roster.swap;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;

/** 근무 바꾸기 저장소의 인메모리 대역. 열린 요청의 칸이 겹치면 DB의 부분 고유 색인처럼 넣기를 막는다. */
public class InMemoryRosterSwaps implements RosterSwaps {

    private final InMemoryRosters rosters;
    private final Map<UUID, RosterSwap> swaps = new LinkedHashMap<>();

    /** @param rosters 게시된 칸의 "바뀐 칸" 표시를 읽을 근무표 대역 */
    public InMemoryRosterSwaps(InMemoryRosters rosters) {
        this.rosters = rosters;
    }

    @Override
    public synchronized void insert(RosterSwap swap) {
        boolean taken = swaps.values().stream()
                .filter(other -> other.rosterId().equals(swap.rosterId())
                        && other.status().open())
                .flatMap(other -> other.cells().stream())
                .anyMatch(cell ->
                        swap.cells().stream().anyMatch(mine -> mine.key().equals(cell.key())));
        if (taken) {
            throw new IllegalStateException("an open swap already holds one of these shifts");
        }
        swaps.put(swap.id(), swap);
    }

    @Override
    public synchronized Optional<RosterSwap> find(UUID swapId) {
        return Optional.ofNullable(swaps.get(swapId));
    }

    @Override
    public synchronized List<RosterSwap> listByRoster(UUID rosterId, Set<SwapStatus> statuses) {
        return swaps.values().stream()
                .filter(swap -> swap.rosterId().equals(rosterId))
                .filter(swap -> statuses.isEmpty() || statuses.contains(swap.status()))
                .sorted(Comparator.comparing(RosterSwap::createdAt)
                        .thenComparing(RosterSwap::id)
                        .reversed())
                .toList();
    }

    @Override
    public synchronized Map<UUID, Integer> pendingApprovals(Collection<UUID> rosterIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        swaps.values().stream()
                .filter(swap -> rosterIds.contains(swap.rosterId()) && swap.status() == SwapStatus.PENDING_APPROVAL)
                .forEach(swap -> counts.merge(swap.rosterId(), 1, Integer::sum));
        return counts;
    }

    @Override
    public synchronized boolean replace(RosterSwap next, SwapStatus expected) {
        RosterSwap current = swaps.get(next.id());
        if (current == null || current.status() != expected) {
            return false;
        }
        swaps.put(next.id(), next);
        return true;
    }

    @Override
    public synchronized Map<CellKey, UUID> swappedCells(UUID rosterId) {
        return rosters.swapMarks(rosterId);
    }
}

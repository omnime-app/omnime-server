package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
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
    private final Map<UUID, Map<UUID, SwapInvitee>> invitees = new HashMap<>();
    private final Map<String, Instant> ownerAlerts = new HashMap<>();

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
    public synchronized boolean take(UUID swapId, UUID takerId, Instant at) {
        RosterSwap current = swaps.get(swapId);
        if (current == null || current.status() != SwapStatus.PENDING_ACCEPT || !current.awaitingTaker()) {
            return false;
        }
        swaps.put(swapId, current.takenBy(takerId, at));
        return true;
    }

    @Override
    public synchronized void invite(UUID swapId, Collection<UUID> userIds) {
        Map<UUID, SwapInvitee> asked = invitees.computeIfAbsent(swapId, any -> new LinkedHashMap<>());
        userIds.forEach(userId -> asked.put(userId, SwapInvitee.asked(userId)));
    }

    @Override
    public synchronized Map<UUID, List<SwapInvitee>> invitees(Collection<UUID> swapIds) {
        Map<UUID, List<SwapInvitee>> found = new HashMap<>();
        swapIds.forEach(swapId -> {
            Map<UUID, SwapInvitee> asked = invitees.get(swapId);
            if (asked != null) {
                found.put(swapId, List.copyOf(asked.values()));
            }
        });
        return found;
    }

    @Override
    public synchronized boolean decline(UUID swapId, UUID userId, Instant at) {
        SwapInvitee current = invitees.getOrDefault(swapId, Map.of()).get(userId);
        if (current == null || current.declined()) {
            return false;
        }
        invitees.get(swapId).put(userId, new SwapInvitee(userId, SwapInvitee.Answer.DECLINED, at));
        return true;
    }

    @Override
    public synchronized boolean alertOwner(UUID swapId, Instant at) {
        RosterSwap current = swaps.get(swapId);
        if (current == null
                || !current.awaitingTaker()
                || (current.status() != SwapStatus.DECLINED && current.status() != SwapStatus.EXPIRED)
                || current.ownerAlertedAt() != null) {
            return false;
        }
        swaps.put(swapId, current.ownerAlerted(at));
        return true;
    }

    @Override
    public synchronized Map<CellKey, UUID> swappedCells(UUID rosterId) {
        return rosters.swapMarks(rosterId);
    }

    @Override
    public synchronized List<UUID> rostersWithExpiredSwaps(Instant now, UUID after, int limit) {
        return swaps.values().stream()
                .filter(swap -> swap.status().open() && !now.isBefore(swap.deadline()))
                .map(RosterSwap::rosterId)
                .filter(rosterId -> rosters.find(rosterId).isPresent())
                .filter(rosterId -> after == null || rosterId.compareTo(after) > 0)
                .distinct()
                .sorted()
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized boolean markOwnerAlerted(UUID rosterId, CellKey cell, Instant at) {
        return ownerAlerts.putIfAbsent(alertKey(rosterId, cell), at) == null;
    }

    @Override
    public synchronized Optional<Instant> ownerAlertedAt(UUID rosterId, CellKey cell) {
        return Optional.ofNullable(ownerAlerts.get(alertKey(rosterId, cell)));
    }

    private static String alertKey(UUID rosterId, CellKey cell) {
        return rosterId + "|" + cell.memberId() + "|" + cell.date() + "|" + cell.shiftId();
    }
}

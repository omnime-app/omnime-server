package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 방 묶음 통의 인메모리 대역. Redis 구현과 같은 규칙을 따른다 — 읽을 때는 말을 넣을 때 적고, 내주기는 때가 됐을 때만 한 번,
 * 내준 묶음은 끝을 알릴 때까지 남는다. 수명(TTL)은 흉내 내지 않는다. 그 규칙은 Redis 경계 시험이 본다.
 */
public final class InMemoryRoomBundleBin implements RoomBundleBin {

    private final Map<RoomBundleKey, Open> open = new LinkedHashMap<>();
    private final Map<RoomBundleKey, List<RecentMessage>> recent = new HashMap<>();
    private final Map<UUID, Claimed> claimed = new LinkedHashMap<>();
    private final Map<UUID, List<BundleContextMessage>> contexts = new HashMap<>();

    private record Open(
            UUID id, Instant openedAt, List<BundledMessage> messages, List<RecentMessage> context, Instant due) {}

    private record Claimed(RoomBundle bundle, Instant claimedAt) {}

    @Override
    public synchronized int append(
            RoomBundleKey room, UUID newBundleId, BundledMessage message, Instant now, RoomBundleRules rules) {
        Open bin = open.get(room);
        if (bin == null) {
            bin = new Open(newBundleId, now, new ArrayList<>(), List.copyOf(recentOf(room)), now);
        }
        bin.messages().add(message);
        Instant due = earliest(now.plus(rules.quiet()), bin.openedAt().plus(rules.maxAge()));
        if (bin.messages().size() >= rules.maxMessages()) {
            due = now;
        }
        open.put(room, new Open(bin.id(), bin.openedAt(), bin.messages(), bin.context(), due));
        push(room, message.asRecent(), rules);
        return bin.messages().size();
    }

    @Override
    public synchronized void remember(RoomBundleKey room, RecentMessage message, RoomBundleRules rules) {
        push(room, message, rules);
    }

    @Override
    public synchronized List<RoomBundleKey> dueRooms(Instant now, int limit) {
        return open.entrySet().stream()
                .filter(entry -> !entry.getValue().due().isAfter(now))
                .sorted(Comparator.comparing(entry -> entry.getValue().due()))
                .map(Map.Entry::getKey)
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized Optional<RoomBundle> claim(RoomBundleKey room, Instant now) {
        Open bin = open.get(room);
        if (bin == null || bin.due().isAfter(now)) {
            return Optional.empty();
        }
        open.remove(room);
        RoomBundle bundle = new RoomBundle(bin.id(), room, bin.openedAt(), bin.messages(), bin.context());
        claimed.put(bundle.id(), new Claimed(bundle, now));
        return Optional.of(bundle);
    }

    @Override
    public synchronized List<UUID> stalledClaims(Instant claimedBefore, int limit) {
        return claimed.values().stream()
                .filter(each -> !each.claimedAt().isAfter(claimedBefore))
                .map(each -> each.bundle().id())
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized Optional<RoomBundle> reclaim(UUID bundleId, Instant claimedBefore, Instant now) {
        Claimed stalled = claimed.get(bundleId);
        if (stalled == null || stalled.claimedAt().isAfter(claimedBefore)) {
            return Optional.empty();
        }
        claimed.put(bundleId, new Claimed(stalled.bundle(), now));
        return Optional.of(stalled.bundle());
    }

    @Override
    public synchronized void complete(UUID bundleId) {
        claimed.remove(bundleId);
    }

    @Override
    public synchronized void keepContext(UUID bundleId, List<BundleContextMessage> context, RoomBundleRules rules) {
        contexts.put(bundleId, List.copyOf(context));
    }

    @Override
    public synchronized List<BundleContextMessage> contextOf(UUID bundleId) {
        return contexts.getOrDefault(bundleId, List.of());
    }

    /** 이 방에 열려 있는 통의 말 수. 없으면 0. */
    public synchronized int held(RoomBundleKey room) {
        Open bin = open.get(room);
        return bin == null ? 0 : bin.messages().size();
    }

    /** 이 방의 최근 말. 오래된 것부터. */
    public synchronized List<RecentMessage> recentOf(RoomBundleKey room) {
        return List.copyOf(recent.getOrDefault(room, List.of()));
    }

    /** 내준 뒤 아직 끝을 알리지 않은 묶음 수. */
    public synchronized int claimedCount() {
        return claimed.size();
    }

    private void push(RoomBundleKey room, RecentMessage message, RoomBundleRules rules) {
        List<RecentMessage> ring = new ArrayList<>(recent.getOrDefault(room, List.of()));
        ring.add(message);
        recent.put(room, List.copyOf(ring.subList(Math.max(0, ring.size() - rules.contextMessages()), ring.size())));
    }

    private static Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }
}

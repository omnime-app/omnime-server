package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 읽을 때가 된 방 묶음을 <b>한 번만</b> 집어 내준다. 나눠 주는 쪽({@code app:api})이 집은 묶음을 받는 사람마다 저장하고 해석 잡을
 * 만든 뒤 {@link #complete}로 끝을 알린다.
 *
 * <p>읽을 때는 셋 중 이른 것이다 — 방이 {@code quiet}만큼 조용해졌을 때, 통에 {@code maxMessages}만큼 찼을 때, 통이 열린 지
 * {@code maxAge}가 지났을 때. 판정은 통이 말을 받을 때 적어 둔 시각으로 하므로 여기서는 그 시각이 지났는지만 본다.
 *
 * <p><b>전달은 최소 한 번이다.</b> 집은 뒤 끝을 알리기 전에 서버가 죽으면 {@code claimLease}가 지나 다른 서버가 이어받는다. 이미
 * 나눠 준 사람 몫은 받는 쪽이 튕긴다 — 받아 둔 메시지 유니크와 (묶음, 연동) 유니크가 한 트랜잭션 안에서 함께 지킨다.
 */
@RequiredArgsConstructor
public class ClaimRoomBundles {

    private final RoomBundleBin bin;
    private final RoomBundleRules rules;
    private final Clock clock;
    private final int batchSize;

    /** 읽을 때가 된 방. 하나씩 {@link #claim}한다 — 한꺼번에 집으면 뒤의 것이 나눠 주기를 기다리다 멈춘 묶음으로 보인다. */
    public List<RoomBundleKey> dueRooms() {
        return bin.dueRooms(clock.instant(), batchSize);
    }

    /** 이 방의 묶음을 집는다. 때가 아니거나 남이 먼저 집었으면 빈 값이다. 문맥은 규칙대로 추려 둔다. */
    public Optional<RoomBundle> claim(RoomBundleKey room) {
        return bin.claim(room, clock.instant()).map(this::withContext);
    }

    /** 나눠 주던 서버가 끝을 알리지 않은 묶음. */
    public List<UUID> stalled() {
        return bin.stalledClaims(staleBefore(), batchSize);
    }

    /** 멈춘 묶음을 이어받는다. 남이 먼저 이어받았으면 빈 값이다. */
    public Optional<RoomBundle> reclaim(UUID bundleId) {
        Instant now = clock.instant();
        return bin.reclaim(bundleId, now.minus(rules.claimLease()), now).map(this::withContext);
    }

    /**
     * 묶음의 문맥을 묶음 id로 남긴다. <b>받는 사람마다 잡을 만들기 전에</b> 부른다 — 해석이 그 잡을 읽을 때 문맥이 이미 있어야 한다.
     * 문맥이 없는 묶음은 남길 것이 없다.
     */
    public void keepContext(RoomBundle bundle) {
        List<BundleContextMessage> context = bundle.contextMessages();
        if (!context.isEmpty()) {
            bin.keepContext(bundle.id(), context, rules);
        }
    }

    /** 묶음의 문맥(가명이 붙은 앞 말). 없거나 수명이 지났으면 빈 목록이다. */
    public List<BundleContextMessage> contextOf(UUID bundleId) {
        return bin.contextOf(bundleId);
    }

    /** 나눠 주기를 마쳤다. */
    public void complete(RoomBundle bundle) {
        bin.complete(bundle.id());
    }

    private Instant staleBefore() {
        return clock.instant().minus(rules.claimLease());
    }

    private RoomBundle withContext(RoomBundle bundle) {
        return bundle.withContextWithin(rules.contextMessages(), rules.contextRetention());
    }
}

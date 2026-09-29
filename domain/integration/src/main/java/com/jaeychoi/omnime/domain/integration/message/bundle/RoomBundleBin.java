package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 방 묶음 통 — 방마다 관문을 통과한 말을 모아 두고, 읽을 때가 된 묶음을 <b>한 번만</b> 내준다.
 *
 * <p><b>DB가 아니라 수명이 붙은 저장소에 둔다.</b> 통에 든 것은 아직 누구 몫으로도 저장되지 않은 남의 대화다. 선별 대기열과 같은
 * 자리이고 같은 이유다 — 걸러 낼 말은 한 번도 DB에 쓰지 않는다. 수명({@link RoomBundleRules#retention})이 지나면 스스로 사라진다.
 * 방마다 최근 말({@link RecentMessage})도 여기서 잠깐 든다.
 *
 * <p><b>한 묶음은 한 번만 나간다.</b> 서버가 여러 대여도 같은 묶음을 둘이 나눠 주지 않도록 내주는 일은 원자적이다({@link #claim}).
 * 내준 묶음은 나눠 주기를 마쳤다고 알릴 때({@link #complete})까지 남아 있고, 그 전에 나눠 주던 서버가 죽으면 다른 서버가
 * 이어받는다({@link #reclaim}). 그래서 전달은 <b>최소 한 번</b>이고, 두 번째는 받는 쪽의 유니크가 튕긴다.
 */
public interface RoomBundleBin {

    /**
     * 통에 말 하나를 넣고 통에 든 말 수를 돌려준다. 통이 비어 있었으면 {@code newBundleId}로 새 묶음을 열고, <b>그 순간의 최근
     * 말을 문맥으로 떠 둔다</b> — 묶음의 첫 말 바로 앞의 말들이다. 넣은 말도 최근 말이 된다.
     *
     * <p>읽을 때를 함께 적는다 — 조용해질 때({@code now + quiet})와 너무 길어질 때({@code 열린 때 + maxAge}) 중 이른 쪽, 가득 찼으면
     * 지금. 판정과 기록이 한 걸음이라 동시에 넣는 둘이 서로의 말을 잃지 않는다.
     */
    int append(RoomBundleKey room, UUID newBundleId, BundledMessage message, Instant now, RoomBundleRules rules);

    /** 최근 말로만 남긴다 — 관문에서 떨어진 말이다. 방마다 마지막 {@code contextMessages}개, 수명은 {@code contextRetention}. */
    void remember(RoomBundleKey room, RecentMessage message, RoomBundleRules rules);

    /** 읽을 때가 된 방. 이른 것부터 {@code limit}개. */
    List<RoomBundleKey> dueRooms(Instant now, int limit);

    /**
     * 이 방의 묶음을 <b>읽을 때가 됐으면</b> 내준다. 둘이 동시에 불러도 받는 쪽은 하나다. 때가 아니거나(그사이 다른 서버가 가져가
     * 새 묶음이 열렸다) 통이 비었으면 빈 값이다. 내준 묶음은 {@link #complete}까지 남는다.
     */
    Optional<RoomBundle> claim(RoomBundleKey room, Instant now);

    /** 내준 뒤 {@code claimedBefore}보다 전부터 끝을 알리지 않은 묶음. 나눠 주던 서버가 죽었다고 본다. */
    List<UUID> stalledClaims(Instant claimedBefore, int limit);

    /** 멈춘 묶음을 이어받는다. 여전히 멈춰 있을 때만이고, 둘이 동시에 불러도 받는 쪽은 하나다. */
    Optional<RoomBundle> reclaim(UUID bundleId, Instant claimedBefore, Instant now);

    /** 나눠 주기를 마쳤다. 묶음을 지운다. */
    void complete(UUID bundleId);

    /** 묶음의 문맥을 묶음 id로 남긴다. 수명은 {@code contextRetention}이다 — DB에 남기지 않는 까닭은 {@link BundleContextMessage}. */
    void keepContext(UUID bundleId, List<BundleContextMessage> context, RoomBundleRules rules);

    /** 묶음의 문맥. 없거나 수명이 지났으면 빈 목록이다. */
    List<BundleContextMessage> contextOf(UUID bundleId);
}

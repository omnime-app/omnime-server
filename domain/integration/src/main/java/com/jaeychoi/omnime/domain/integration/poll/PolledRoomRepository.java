package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 주기적으로 읽는 방의 차례와, 그 방에서 본 글의 지문. */
public interface PolledRoomRepository {

    /**
     * 차례가 된 방을 집는다. {@code providerKeys}의 연동 가운데 연결돼 있고 사용자가 고른 방만 오른다.
     * 집은 방은 {@code claimedUntil}까지 다른 서버·다음 회차가 집지 않는다 — 집은 쪽이 죽으면 그 뒤에 다시
     * 오른다.
     *
     * <p>처음 오르는 방(방금 고른 것)은 차례 행이 없으므로 여기서 만들어 곧바로 집는다.
     */
    List<PollTarget> claimDue(Collection<String> providerKeys, Instant now, Instant claimedUntil, int limit);

    /** 이 방에서 본 글 id → 지문. */
    Map<String, String> fingerprints(UUID connectionId, String externalRoomId);

    /** 보낼 글·지문·다음 차례를 한 트랜잭션으로 적고 집은 것을 푼다. */
    void recordPoll(PollResult result);

    /** 읽지 못했다. 지문은 그대로 두고 다음 차례만 민다. */
    void recordFailure(UUID connectionId, String externalRoomId, int failures, Instant nextPollAt);

    /** 읽지 않고 놓아준다(연동이 다시 연결을 기다리는 중 등). 차례는 그대로라 다음 회차에 다시 오른다. */
    void release(UUID connectionId, String externalRoomId);

    /**
     * 고른 방이 바뀌었다. 목록에 없는 방의 차례·지문·보내지 않은 글을 지운다 — 뺀 방의 글은 더 받지 않고,
     * 다시 고르면 처음 보는 방으로 돌아가 그 사이의 글을 가져오지 않는다.
     */
    void retainOnly(UUID connectionId, Collection<String> externalRoomIds);

    /** 오래 본 적 없는 글의 지문을 지운다. 그 뒤에 그 글을 고치면 새 글로 온다. */
    int forgetSeenBefore(Instant cutoff);
}

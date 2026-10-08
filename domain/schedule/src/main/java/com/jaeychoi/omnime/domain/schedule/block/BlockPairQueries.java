package com.jaeychoi.omnime.domain.schedule.block;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** 차단하는 두 사람 사이의 일정·조율을 찾고 닫는 저장소 질의. 차단하기의 트랜잭션 안에서 부른다. */
public interface BlockPairQueries {

    /**
     * {@code owner}가 주인이고 {@code member}가 함께하는 사람(참석 확정)인 일정 — 모임 일정·공유 일정 모두. 숨긴(삭제 대기 모임·운영자가
     * 가린 모임) 일정과 취소된 일정은 빠진다. 앞으로인지는 부르는 쪽이 회차로 가린다.
     */
    List<UUID> sharedSchedules(UUID owner, UUID member);

    /**
     * 둘 사이의 기다리는 모임 일정 참여 요청·신청 — 한 사람이 주인인 일정에 다른 사람이 받은 요청이나 남긴 신청 — 을 취소로 닫는다. 다시
     * 묻기는 그대로다(참석자에게만 있고, 남긴 일정은 그대로 두기로 했다).
     *
     * @return 닫은 수
     */
    int closePendingRequestsBetween(UUID a, UUID b, Instant at);

    /** {@code creator}가 만들고 {@code member}가 물어본 사람인 모으는 중·마감(정하기 전) 투표. */
    List<UUID> livePollsAsking(UUID creator, UUID member);
}

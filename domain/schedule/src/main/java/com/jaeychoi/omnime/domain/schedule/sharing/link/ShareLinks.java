package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * 초대 링크 저장소. 링크·자리·만료는 전부 DB 한 곳이다 — 자리 세기와 참여 추가가 한 트랜잭션이어야 동시에 들어오는 사람이
 * 한도를 넘지 않는다.
 */
public interface ShareLinks {

    Optional<ShareLink> findByTokenHash(byte[] tokenHash);

    /** 켜진 링크, 만든 순. 소유자에게 주소를 다시 보여 주려고 토큰을 풀어 함께 준다. */
    List<IssuedShareLink> liveLinksOf(UUID scheduleId, Instant now);

    /**
     * 이 일정의 링크·자리 변경을 <b>일정 행 잠금으로 줄 세워</b> 한 트랜잭션에서 한다. 잠금은 {@code @Version}을 올리지
     * 않는다 — 누가 들어왔다고 편집 중인 사람이 충돌하지 않는다. 일정이 없으면 빈 값이다.
     */
    <T> Optional<T> locked(UUID scheduleId, Function<LockedSharing, T> work);

    /** 끝나거나 꺼진 지 {@code before}보다 오래된 링크를 지운다. 지운 수. */
    int deleteEndedBefore(Instant before);
}

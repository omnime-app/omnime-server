package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleProposalRepository {

    ScheduleProposal save(ScheduleProposal proposal);

    /** 소유자까지 함께 확인한다. 다른 사용자의 제안이면 빈 값이다. */
    Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId);

    /** 해당 상태의 제안을 최신순으로 반환한다. */
    List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status);

    /**
     * 주어진 제안들과 <b>같은 묶음에 속한 제안 전부</b>. 주어진 제안 자신도 포함한다.
     *
     * <p>기록이 요청 하나가 낳은 제안을 모두 보여주기 위한 것이다. 잡은 결과를 하나만 가리키므로
     * (컬럼이 하나다) 거기서 묶음으로 넓히지 않으면 사진 한 장에서 나온 다섯 건 중 한 건만 보인다.
     *
     * <p>묶음 id가 없는 제안은 자기 자신만 돌아온다 — 한 건짜리 해석에는 묶을 것이 없다.
     */
    List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids);

    /**
     * 주어진 제안이 속한 묶음의 크기. 키는 준 id 그대로다.
     *
     * <p>목록이 "일정 몇 건" 한 줄만 보여주는데 제안 본문과 근거 자산까지 읽으면, 사용자가 열어 보지도
     * 않을 것을 페이지마다 통째로 나른다. 세는 데 필요한 것은 개수뿐이다.
     */
    Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids);
}

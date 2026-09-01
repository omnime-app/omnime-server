package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 이 제안을 낳은 요청. 인박스에서 <b>다시 보내려면</b> 필요하다 — 재시도는 제안이 아니라 요청에 걸고,
 * 제안은 자기가 어느 요청에서 나왔는지 모른다.
 *
 * <p>{@link ProposalOriginLookup}이 이미 그 조회를 하고 있어 구현은 그쪽이 겸한다. 인터페이스를 따로
 * 두는 이유는 <b>부르는 쪽이 필요한 것이 이 한 가지</b>이기 때문이다 — 컨트롤러가 잡·메시지·방
 * 저장소까지 아는 타입에 묶이면 그 컨트롤러를 세우는 데 저장소 넷을 흉내내야 한다.
 */
@FunctionalInterface
public interface ProposalRequestLookup {

    Optional<UUID> requestIdOf(ScheduleProposal proposal);
}

package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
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
 *
 * <p>메서드가 둘인 것은 <b>묻는 자리가 둘</b>이기 때문이다. 수락은 제안 하나를 두고 묻고, 목록은 한
 * 페이지분을 한 번에 묻는다 — 목록에서 제안마다 물으면 그 화면 한 번이 N+1이 된다.
 */
public interface ProposalRequestLookup {

    Optional<UUID> requestIdOf(ScheduleProposal proposal);

    /**
     * 목록 한 페이지분의 요청 상태를 제안 id로 찾을 수 있게 돌려준다. 요청을 찾지 못한 제안은 키가
     * 없다 — 다시 보낼 수단이 없다는 뜻이고, 앱은 그때도 버튼을 그리지 않는다.
     */
    Map<UUID, ProposalRequestState> requestStatesByProposal(UUID userId, List<ScheduleProposal> proposals);

    /**
     * 모임의 "AI가 찾은 일정" 목록용 — 그 제안을 낳은 요청 id를 <b>요청한 사람(메신저를 연동한 사람)에게만</b> 준다. 기록
     * 상세도 그 사람에게만 열리므로({@code GET /v1/schedule-interpretations/{id}/detail}) 다른 멤버에게 id를 줘도 열 수
     * 없다. 키가 없는 제안은 요청자가 아니거나 요청을 찾지 못한 것이다.
     */
    default Map<UUID, UUID> ownRequestIdsByProposal(UUID userId, List<ScheduleProposal> proposals) {
        return Map.of();
    }
}

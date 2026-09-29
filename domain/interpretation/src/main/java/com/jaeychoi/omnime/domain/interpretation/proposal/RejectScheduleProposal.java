package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 제안을 버린다.
 *
 * <p><b>되풀이해도 되는 요청이 아니다.</b> 이미 결정된 제안에 다시 거절이 오면 204가 아니라 409를
 * 준다 — 인박스는 사용자가 <b>결정</b>을 내리는 화면이고, 수락된 제안에 거절이 닿았을 때 조용히
 * 성공으로 두면 화면은 "버렸다"를 그리는데 달력에는 그 일정이 남는다. 같은 이유로 이미 거절된
 * 제안에도 409다 — 경합에서는 재전송과 두 번째 결정을 가릴 수 없고, 갈리지 않는다면 더 많이
 * 말해 주는 쪽이 낫다.
 */
@RequiredArgsConstructor
public class RejectScheduleProposal {

    private final ScheduleProposalRepository proposals;

    public void reject(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        // rejected()가 이미 처리된 제안을 먼저 걸러 낸다 -- 그쪽 예외는 어떤 상태였는지까지 말해 준다.
        // 다만 그 판정은 방금 읽은 값을 보는 것이라 동시에 온 둘을 모두 통과시키므로, 마지막 판정은
        // 조건부 UPDATE가 한다.
        proposal.rejected();
        // 거절은 상태만 뒤집는다. 링크는 제안이 만들어질 때 정해지고 그 뒤로 바뀌지 않아 다시 쓸
        // 것이 없으므로, 행 전체를 저장하는 대신 상태 한 칸을 조건부로 옮긴다.
        if (!proposals.compareAndSetStatus(proposalId, userId, ProposalStatus.PENDING, ProposalStatus.REJECTED)) {
            throw new ScheduleProposalAlreadyResolvedException(proposalId);
        }
    }

    /**
     * 대화에서 "그거 넣지 마"로 대기 카드를 닫는다. 결과는 사용자가 "무시"를 누른 것과 같은 {@link ProposalStatus#REJECTED}이고, 어느
     * 요청(턴)이 닫았는지를 함께 적는다 — 대화 화면이 그 턴에 "넣지 않았어요"를 그린다.
     *
     * <p>{@link #reject}와 달리 <b>이미 정해진 카드에 409를 주지 않는다.</b> 사용자가 누른 것이 아니라 해석이 가리킨 것이라, 그사이
     * 수락·무시했으면 닫지 않고 거짓을 돌려줄 뿐이다 — 그 카드는 이 턴이 닫은 것이 아니다. 거절과 링크는 조건부 UPDATE 하나라 한쪽만
     * 남지 않는다.
     *
     * @param requestId 닫은 요청(잡) id
     * @return 이 요청이 실제로 닫았는지
     */
    public boolean dismiss(UUID userId, UUID proposalId, UUID requestId) {
        return proposals.markDismissed(proposalId, userId, requestId);
    }
}

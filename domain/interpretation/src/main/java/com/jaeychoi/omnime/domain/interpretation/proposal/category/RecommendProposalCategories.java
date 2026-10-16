package com.jaeychoi.omnime.domain.interpretation.proposal.category;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 새 일정 제안마다 사용자의 어느 종류에 미리 골라 둘지 정해 적어 둔다(2026-10-16 결정). <b>제안이 만들어질 때 한 번</b>이고, 그 뒤로는
 * 적어 둔 것을 그대로 보여 준다 — 다시 고르지 않는다. 종류는 {@code domain:category}가 아는 것이라 바깥(앱 조립)이 채운다.
 *
 * <p>실패해도 해석을 막지 않는다 — 추천이 비어 있을 뿐이다.
 */
public interface RecommendProposalCategories {

    RecommendProposalCategories NONE = (userId, proposals, automatic) -> {};

    /**
     * @param proposals 이 잡이 낸 제안. 대기 중인 새 일정 제안만 본다
     * @param automatic 사용자가 직접 보낸 요청이 아니다(메신저) — 사용량 장부의 구분
     */
    void recommendFor(UUID userId, List<ScheduleProposal> proposals, boolean automatic);
}

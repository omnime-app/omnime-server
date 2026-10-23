package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * <b>요청을 아는 자리</b>에서 그 요청들이 낳은 제안을 응답으로 그린다 — 기록에서 요청 하나를 열 때
 * ({@code GET /v1/interpretation-jobs/{id}/proposals})와 AI 대화 한 페이지({@code GET /v1/ai-conversation}). 두 화면의 제안
 * 카드는 같은 모양이어야 하므로 그리는 곳도 하나다.
 *
 * <p><b>요청이 몇 개든 조회는 한 벌이다.</b> 근거 자산·후보와 대상·만들어진 일정·요청 상태·추천 카테고리를 모든 요청의 제안을
 * 합쳐 한 번씩 묻는다 — 요청마다 물으면 대화 한 페이지가 N+1이다.
 *
 * <p>요청 id는 부르는 쪽이 이미 안다(경로이거나, 제안을 요청별로 나눠 왔다). 배치 조회에서 가져오는 것은 <b>다시 보낼 수
 * 있는지</b>와 보낸 앱이 새 칸을 그리는지뿐이고, 그 판정을 인박스와 같은 자리에서 하는 것이 요점이다 — 갈라 두면 같은 요청이
 * 화면에 따라 다시 보내지고 안 되는 상태로 돌아간다.
 */
@Component
@RequiredArgsConstructor
class RequestProposalResponses {

    private final InterpretationProvenanceLookup provenance;
    private final ProposalTargetCandidateLookup targetCandidates;
    private final ScheduleRepository schedules;
    private final ProposalRequestLookup requests;
    private final ProposalCategoryRecommender categoryRecommender;
    private final AskedTeamTags askedTeamTags;
    private final InviteCards inviteCards;

    /** 요청 id → 그 요청의 제안 응답. 준 요청은 모두 키로 있고, 한 요청 안의 차례는 준 차례 그대로다. */
    Map<UUID, List<ScheduleProposalResponse>> byRequest(UUID userId, Map<UUID, List<ScheduleProposal>> proposals) {
        List<ScheduleProposal> all =
                proposals.values().stream().flatMap(List::stream).toList();
        Map<UUID, List<Asset>> sourceAssets = provenance.assetsByProposal(userId, all);
        Map<UUID, Targets> targets = targetCandidates.targetsByProposal(userId, all);
        Map<UUID, UUID> scheduleIds = all.isEmpty()
                ? Map.of()
                : schedules.findIdsByInterpretationIds(
                        userId, all.stream().map(ScheduleProposal::id).toList());
        Map<UUID, ProposalRequestState> requestStates = requests.requestStatesByProposal(userId, all);
        Map<UUID, UUID> recommended = categoryRecommender.byProposal(userId, all);
        Map<UUID, ScheduleProposalResponse.TeamTagResponse> teams = askedTeamTags.of(userId, all);
        Set<UUID> recalled = new java.util.HashSet<>(askedTeamTags.recalled(userId, all));
        recalled.addAll(inviteCards.recalled(userId, all));
        Map<UUID, List<ScheduleProposalResponse.InviteRefResponse>> invites = inviteCards.of(userId, all);
        return proposals.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, request -> request.getValue().stream()
                        .filter(proposal -> !recalled.contains(proposal.id()))
                        .map(proposal -> ScheduleProposalResponse.from(
                                proposal,
                                sourceAssets.getOrDefault(proposal.id(), List.of()),
                                targets.getOrDefault(proposal.id(), Targets.NONE),
                                stateOf(request.getKey(), requestStates.get(proposal.id())),
                                scheduleIds.get(proposal.id()),
                                recommended.get(proposal.id()),
                                teams.get(proposal.id()),
                                invites.get(proposal.id())))
                        .toList()));
    }

    private static ProposalRequestState stateOf(UUID requestId, ProposalRequestState found) {
        return new ProposalRequestState(
                requestId, found != null && found.retryable(), found != null && found.acceptsRenames());
    }
}

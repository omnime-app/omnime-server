package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.app.api.controller.spec.InterpretationJobApiSpec;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.ListInterpretationHistory;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.RetryInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 접수한 해석이 어떻게 됐는지 되묻는 자리. SSE({@code GET /v1/events})가 있어도 이 경로는 남는다 —
 * pub/sub은 구독하고 있는 동안만 전달하므로 끊겨 있던 사이의 결과는 여기서만 확인된다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/interpretation-jobs")
public class InterpretationJobController implements InterpretationJobApiSpec {

    private final GetInterpretationJob getInterpretationJob;
    private final GetInterpretationHistoryEntry getInterpretationHistoryEntry;
    private final ListInterpretationHistory listInterpretationHistory;
    private final RetryInterpretationJob retryInterpretationJob;
    private final ListRequestProposals listRequestProposals;
    private final InterpretationProvenanceLookup provenance;
    private final ProposalTargetCandidateLookup targetCandidates;
    private final ScheduleRepository schedules;
    private final ProposalRequestLookup requests;
    private final ProposalCategoryRecommender categoryRecommender;

    /**
     * "내가 AI에게 무엇을 시켰나"의 기록. 사용자가 직접 넣은 요청은 결과와 무관하게 전부, 연동
     * 메신저에서 자동으로 읽은 것은 일정을 찾은 것만 나온다 — 무엇이 걸러지는지는
     * {@link ListInterpretationHistory}에 적혀 있다.
     */
    @Override
    @GetMapping
    public CursorPage<InterpretationHistoryResponse> history(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(required = false) String cursor) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        CursorPage<InterpretationHistoryEntry> page = listInterpretationHistory.list(userId, cursor);
        List<InterpretationHistoryResponse> content = page.content().stream()
                .map(entry -> InterpretationHistoryResponse.from(
                        entry,
                        provenance.assetsOfObjectKeys(userId, entry.request().inputObjectKeys())))
                .toList();
        return new CursorPage<>(content, page.nextCursor(), page.hasNext());
    }

    /**
     * 그 요청이 낳은 제안들. 기록에서 요청 하나를 열었을 때만 부른다 — 목록이 제안을 통째로 나르면
     * 사용자가 열어 보지도 않을 것을 페이지마다 실어 보내게 된다.
     */
    @Override
    @GetMapping("/{id}/proposals")
    public List<ScheduleProposalResponse> proposals(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<ScheduleProposal> found = listRequestProposals.list(userId, id);
        Map<UUID, List<Asset>> sourceAssets = provenance.assetsByProposal(userId, found);
        Map<UUID, Targets> targets = targetCandidates.targetsByProposal(userId, found);
        Map<UUID, UUID> scheduleIds = schedules.findIdsByInterpretationIds(
                userId, found.stream().map(ScheduleProposal::id).toList());
        // 여기서는 요청 id를 이미 안다(경로가 그것이다). 배치 조회에서 가져오는 것은 **다시 보낼 수
        // 있는지** 하나뿐이고, 그 판정을 인박스와 같은 자리에서 하는 것이 요점이다 — 갈라 두면 같은
        // 요청이 화면에 따라 다시 보내지고 안 되는 상태로 돌아간다.
        Map<UUID, ProposalRequestState> requestStates = requests.requestStatesByProposal(userId, found);
        Map<UUID, UUID> recommended = categoryRecommender.byProposal(userId, found);
        return found.stream()
                .map(proposal -> ScheduleProposalResponse.from(
                        proposal,
                        sourceAssets.getOrDefault(proposal.id(), List.of()),
                        targets.getOrDefault(proposal.id(), Targets.NONE),
                        new ProposalRequestState(
                                id,
                                requestStates.containsKey(proposal.id())
                                        && requestStates.get(proposal.id()).retryable(),
                                requestStates.containsKey(proposal.id())
                                        && requestStates.get(proposal.id()).acceptsRenames()),
                        scheduleIds.get(proposal.id()),
                        recommended.get(proposal.id())))
                .toList();
    }

    /**
     * 끝난 요청을 다시 보낸다. 새 잡이 만들어지므로 기록에는 두 줄이 남는다 — 원래 그 요청과, 사용자가
     * 다시 시도한 요청.
     *
     * <p>본문은 선택이다. 보충 설명을 주면 원문 뒤에 덧붙여 AI에 보낸다 — 같은 입력을 그대로 다시
     * 보내면 대체로 같은 답이 온다.
     */
    @Override
    @PostMapping("/{id}/retry")
    public InterpretationJobResponse retry(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestBody(required = false) @Valid RetryInterpretationRequest request) {
        String additionalText = request == null ? null : request.additionalText();
        return InterpretationJobResponse.from(
                retryInterpretationJob.retry(AuthenticatedUserId.of(accessToken), id, additionalText));
    }

    /**
     * 다시 보내며 덧붙이는 한 줄. 본문 자체가 선택이라 아무것도 보태지 않은 재시도는 본문 없이 온다 —
     * 본문을 필수로 만들면 이미 나가 있는 클라이언트의 재시도가 전부 깨진다.
     */
    public record RetryInterpretationRequest(@Size(max = MAX_ADDITIONAL_TEXT) String additionalText) {}

    /**
     * 보충 설명의 길이 상한. 여기 들어가는 것은 "이건 다음 주 회의야" 정도의 한 줄이지 새 입력이
     * 아니다 — 긴 글을 다시 넣고 싶으면 원문으로 새 요청을 보내는 것이 맞다.
     */
    static final int MAX_ADDITIONAL_TEXT = 100;

    @Override
    @GetMapping("/{id}")
    public InterpretationJobResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return InterpretationJobResponse.from(getInterpretationJob.get(AuthenticatedUserId.of(accessToken), id));
    }

    /**
     * 기록 한 줄을 id 하나로. <b>목록을 거치지 않고 상세를 여는 길이다</b> — 제안 카드처럼
     * {@code requestId}만 들고 있는 자리에서도 같은 화면을 세울 수 있어야 한다.
     *
     * <p>{@code GET /{id}}에 얹지 않고 따로 낸 이유는 그쪽이 <b>업로드 직후의 폴링</b>이기 때문이다.
     * 상태 넷만 읽는 자리에 개수 세기와 재시도 판정을 딸려 붙이면 폴링 한 번마다 질의가 는다.
     */
    @Override
    @GetMapping("/{id}/detail")
    public InterpretationHistoryResponse detail(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        InterpretationHistoryEntry entry = getInterpretationHistoryEntry.get(userId, id);
        return InterpretationHistoryResponse.from(
                entry, provenance.assetsOfObjectKeys(userId, entry.request().inputObjectKeys()));
    }
}

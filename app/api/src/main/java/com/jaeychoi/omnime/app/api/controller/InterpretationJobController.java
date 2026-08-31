package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.controller.spec.InterpretationJobApiSpec;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.ListInterpretationHistory;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.RetryInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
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
    private final ListInterpretationHistory listInterpretationHistory;
    private final RetryInterpretationJob retryInterpretationJob;
    private final ListRequestProposals listRequestProposals;
    private final InterpretationProvenanceLookup provenance;

    /**
     * "내가 AI에게 무엇을 시켰나"의 기록. 사용자가 직접 넣은 요청은 결과와 무관하게 전부, 연동
     * 메신저에서 자동으로 읽은 것은 일정을 찾은 것만 나온다 — 무엇이 걸러지는지는
     * {@link ListInterpretationHistory}에 적혀 있다.
     */
    @Override
    @GetMapping
    public CursorPage<InterpretationHistoryResponse> history(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(required = false) String cursor) {
        UUID userId = userIdOf(accessToken);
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
        UUID userId = userIdOf(accessToken);
        List<ScheduleProposal> found = listRequestProposals.list(userId, id);
        Map<UUID, List<Asset>> sourceAssets = provenance.assetsByProposal(userId, found);
        return found.stream()
                .map(proposal ->
                        ScheduleProposalResponse.from(proposal, sourceAssets.getOrDefault(proposal.id(), List.of())))
                .toList();
    }

    /**
     * 실패한 요청을 같은 입력으로 다시 보낸다. 새 잡이 만들어지므로 기록에는 두 줄이 남는다 —
     * 실패한 그 요청과, 사용자가 다시 시도한 요청.
     */
    @Override
    @PostMapping("/{id}/retry")
    public InterpretationJobResponse retry(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return InterpretationJobResponse.from(retryInterpretationJob.retry(userIdOf(accessToken), id));
    }

    @Override
    @GetMapping("/{id}")
    public InterpretationJobResponse get(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        return InterpretationJobResponse.from(getInterpretationJob.get(userIdOf(accessToken), id));
    }

    /** {@code MeController.userIdOf}와 같은 방식이다. */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }
}

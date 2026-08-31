package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.controller.spec.InterpretationJobApiSpec;
import com.jaeychoi.omnime.domain.interpretation.job.GetInterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.ListInterpretationHistory;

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
    private final InterpretationProvenanceLookup provenance;

    /**
     * "내가 AI에게 무엇을 시켰나"의 기록. 사용자가 직접 넣은 요청은 결과와 무관하게 전부, 연동
     * 메신저에서 자동으로 읽은 것은 일정을 찾은 것만 나온다 — 무엇이 걸러지는지는
     * {@link ListInterpretationHistory}에 적혀 있다.
     */
    @Override
    @GetMapping
    public List<InterpretationHistoryResponse> history(@AuthenticationPrincipal Jwt accessToken) {
        UUID userId = userIdOf(accessToken);
        List<InterpretationHistoryEntry> entries = listInterpretationHistory.list(userId);
        // 근거 자산은 기록 전체분을 한 번에 읽는다. 인박스 목록이 그러는 것과 같은 이유다.
        var sourceAssets = provenance.assetsByProposal(userId, InterpretationHistoryResponse.proposalsOf(entries));
        return entries.stream()
                .map(entry -> InterpretationHistoryResponse.from(entry, sourceAssets))
                .toList();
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

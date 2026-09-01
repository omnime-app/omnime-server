package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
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
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleProposalApiSpec;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;

import lombok.RequiredArgsConstructor;

/** AI Inbox. AI가 찾아낸 일정 제안을 사용자가 확인해 확정하거나 버린다. */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/schedule-proposals")
public class ScheduleProposalController implements ScheduleProposalApiSpec {

    private final ListScheduleProposals listScheduleProposals;
    private final AcceptScheduleProposal acceptScheduleProposal;
    private final RejectScheduleProposal rejectScheduleProposal;
    private final GetSchedule getSchedule;
    private final InterpretationProvenanceLookup provenance;
    private final ProposalTargetCandidateLookup targetCandidates;
    private final ProposalRequestLookup requests;

    @Override
    @GetMapping
    public List<ScheduleProposalResponse> list(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(defaultValue = "PENDING") ProposalStatus status) {
        UUID userId = userIdOf(accessToken);
        List<ScheduleProposal> found = listScheduleProposals.list(userId, status);
        // 근거 자산은 목록 전체분을 한 번에 읽는다. 사진 한 장에서 나온 다섯 건이 질의 다섯 개가
        // 되지 않게 하려는 것이다.
        Map<UUID, List<Asset>> sourceAssets = provenance.assetsByProposal(userId, found);
        // 고를 후보도 목록 전체분을 한 번에 읽는다. 이유는 근거 자산과 같다.
        Map<UUID, List<Schedule>> candidates = targetCandidates.candidatesByProposal(userId, found);
        return found.stream()
                .map(proposal -> ScheduleProposalResponse.from(
                        proposal,
                        sourceAssets.getOrDefault(proposal.id(), List.of()),
                        candidates.getOrDefault(proposal.id(), List.of()),
                        requests.requestIdOf(proposal).orElse(null)))
                .toList();
    }

    @Override
    @PostMapping("/{id}/accept")
    public ScheduleResponse accept(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID id,
            @RequestBody(required = false) AcceptScheduleProposalRequest request) {
        UUID userId = userIdOf(accessToken);
        UUID scheduleId = acceptScheduleProposal.accept(userId, id, choicesOf(request));
        // 수락 응답은 확정된 일정이고, 그 일정도 자기가 무엇에서 나왔는지를 함께 든다 — 수락 직후
        // 화면에서 원본 사진을 그대로 보여 줄 수 있어야 한다.
        return ScheduleResponse.from(
                getSchedule.byIdForUser(userId, scheduleId),
                provenance.ofInterpretation(userId, id).orElse(null));
    }

    @Override
    @PostMapping("/{id}/reject")
    public ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        rejectScheduleProposal.reject(userIdOf(accessToken), id);
        return ResponseEntity.noContent().build();
    }

    /**
     * 수락하며 고르는 카테고리와 미리 알림. 본문 자체가 선택이라 아무것도 고르지 않은 수락은 본문
     * 없이 온다 — 본문을 필수로 만들면 이미 나가 있는 클라이언트의 수락이 전부 깨진다.
     *
     * <p>{@code reminderMinutesBefore}는 시작 몇 분 전에 알릴지를 담은 목록이고, 0은 시작 시각이다.
     * 필드를 보내지 않은 예전 클라이언트는 알림 없는 일정을 만든다.
     *
     * <p>{@code targetScheduleId}는 <b>서버가 대상을 정하지 못한 변경·취소</b>에서 사용자가 후보 중
     * 고른 일정이다. 제안이 내놓은 후보 안에서만 고를 수 있다 — 그 밖의 id는 거절한다.
     */
    public record AcceptScheduleProposalRequest(
            UUID categoryId, List<Integer> reminderMinutesBefore, UUID targetScheduleId) {}

    private static ScheduleAcceptChoices choicesOf(AcceptScheduleProposalRequest request) {
        return request == null
                ? ScheduleAcceptChoices.none()
                : new ScheduleAcceptChoices(
                        request.categoryId(), request.reminderMinutesBefore(), request.targetScheduleId());
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController}와 같은 방식으로 읽는다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }
}

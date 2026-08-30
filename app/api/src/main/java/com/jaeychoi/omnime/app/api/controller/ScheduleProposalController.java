package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.ScheduleController.ScheduleResponse;
import com.jaeychoi.omnime.app.api.controller.spec.ScheduleProposalApiSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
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

    @Override
    @GetMapping
    public List<ScheduleProposalResponse> list(
            @AuthenticationPrincipal Jwt accessToken, @RequestParam(defaultValue = "PENDING") ProposalStatus status) {
        return listScheduleProposals.list(userIdOf(accessToken), status).stream()
                .map(ScheduleProposalResponse::from)
                .toList();
    }

    @Override
    @PostMapping("/{id}/accept")
    public ScheduleResponse accept(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        UUID userId = userIdOf(accessToken);
        UUID scheduleId = acceptScheduleProposal.accept(userId, id);
        return ScheduleResponse.from(getSchedule.byIdForUser(userId, scheduleId));
    }

    @Override
    @PostMapping("/{id}/reject")
    public ResponseEntity<Void> reject(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID id) {
        rejectScheduleProposal.reject(userIdOf(accessToken), id);
        return ResponseEntity.noContent().build();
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

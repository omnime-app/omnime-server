package com.jaeychoi.omnime.app.api.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup.Targets;
import com.jaeychoi.omnime.app.api.config.TeamProposalDecisions;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.CreateTeamScheduleRequest;
import com.jaeychoi.omnime.app.api.controller.TeamScheduleController.TeamScheduleRowResponse;
import com.jaeychoi.omnime.app.api.controller.spec.TeamProposalApiSpec;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;

import lombok.RequiredArgsConstructor;

/**
 * 모임의 "AI가 찾은 일정"(2026-10-05 연동 모임 서버 설계 6·9절). 모임에 연동한 메신저에서 찾은 새 일정 제안을 멤버 누구나 보고 처리한다
 * — "모임 일정으로"(채워진 폼을 저장)나 "무시". 누가 처리하면 모두에게서 사라진다. 같은 제안은 AI 탭 목록({@code GET
 * /v1/schedule-proposals?status=PENDING})에도 모임 꼬리표와 함께 온다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/teams/{teamId}/proposals")
public class TeamProposalController implements TeamProposalApiSpec {

    private final TeamProposalDecisions decisions;
    private final TeamDirectory teams;
    private final ListTeamSchedules listTeamSchedules;
    private final ScheduleNotes scheduleNotes;
    private final PeoplePhotos photos;
    private final VisibleTextGuard guard;
    private final BlockLenses lenses;
    private final ProposalRequestLookup requests;

    @Override
    @GetMapping
    public List<ScheduleProposalResponse> list(@AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        List<ScheduleProposal> found = decisions.pending(userId, teamId);
        TeamCard card = teams.cardsOf(List.of(teamId)).get(teamId);
        TeamTagResponse tag = card == null ? null : new TeamTagResponse(card.teamId(), card.name(), card.color());
        // 기록(요청) id는 그 요청을 보낸 사람(연동한 사람)에게만 싣는다 — 앱은 카드를 눌러 기록을 연다. 다시 보내기·새 칸은 이
        // 목록에서 쓰지 않아 지금처럼 끈다.
        Map<UUID, UUID> requestIds = requests.ownRequestIdsByProposal(userId, found);
        return found.stream()
                .map(proposal -> {
                    UUID requestId = requestIds.get(proposal.id());
                    ProposalRequestState request =
                            requestId == null ? null : new ProposalRequestState(requestId, false, false);
                    return ScheduleProposalResponse.from(proposal, List.of(), Targets.NONE, request, null, null, tag);
                })
                .toList();
    }

    /** 몸통은 모임 일정 만들기({@code POST /v1/teams/{teamId}/schedules})와 같고 응답도 같다. 만든 사람은 누른 멤버다. */
    @Override
    @PostMapping("/{id}/accept")
    public ResponseEntity<TeamScheduleRowResponse> accept(
            @AuthenticationPrincipal Jwt accessToken,
            @PathVariable UUID teamId,
            @PathVariable UUID id,
            @Valid @RequestBody CreateTeamScheduleRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        guard.require("title", request.title());
        Schedule created = decisions.accept(
                userId,
                teamId,
                id,
                request.toNewTeamSchedule(scheduleNotes.accepted(userId, request.description(), false)),
                request.courseStopDrafts());
        TeamScheduleRow row = listTeamSchedules.rowsOf(userId, List.of(created)).getFirst();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(TeamScheduleRowResponse.from(
                        row,
                        null,
                        photos.of(TeamScheduleRowResponse.previewUserIdsOf(List.of(row))),
                        lenses.of(userId)));
    }

    @Override
    @PostMapping("/{id}/dismiss")
    public ResponseEntity<Void> dismiss(
            @AuthenticationPrincipal Jwt accessToken, @PathVariable UUID teamId, @PathVariable UUID id) {
        decisions.dismiss(AuthenticatedUserId.of(accessToken), teamId, id);
        return ResponseEntity.noContent().build();
    }
}

package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.InviteRefResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * 참여 답 카드({@link ProposalType#ANSWER_INVITE})가 가리키는 참여 요청 — 카드에 보일 제목·때와 모임 꼬리표. 대기 중인 카드는 지금
 * 열린 요청에서 읽고, 처리한 카드는 그때 본 제목·때다(요청은 이미 닫혔다).
 *
 * <p><b>더는 답할 수 없는 대기 카드는 거둔다</b>(설계 5, Q6) — 다른 데서 이미 답했거나, 일정이 시작했거나 지워졌거나, 모임을 나갔다.
 * 고르기 카드는 아직 열린 후보만 보이고, 하나도 없으면 거둔다. 줄은 지우지 않는다.
 */
@RequiredArgsConstructor
public final class InviteCards {

    /** 참여 답을 모르는 조립(시험). */
    public static final InviteCards NONE = new InviteCards(userId -> List.of());

    private final OpenInvites openInvites;

    /** 카드마다 참여 요청. 참여 답 카드가 없으면 요청을 읽지 않는다. */
    Map<UUID, List<InviteRefResponse>> of(UUID userId, Collection<ScheduleProposal> proposals) {
        List<ScheduleProposal> cards = answerCards(proposals);
        if (cards.isEmpty()) {
            return Map.of();
        }
        Map<UUID, OpenInvites.Invite> open = openOf(userId);
        return cards.stream()
                .collect(Collectors.toMap(ScheduleProposal::id, card -> refsOf(card, open), (left, right) -> left));
    }

    /** 대기 중인데 가리키는 요청 중 열린 것이 하나도 없는 카드. */
    Set<UUID> recalled(UUID userId, Collection<ScheduleProposal> proposals) {
        List<ScheduleProposal> waiting = answerCards(proposals).stream()
                .filter(card -> card.status() == ProposalStatus.PENDING)
                .toList();
        if (waiting.isEmpty()) {
            return Set.of();
        }
        Set<UUID> open = openOf(userId).keySet();
        return waiting.stream()
                .filter(card -> pointedAt(card).stream().noneMatch(open::contains))
                .map(ScheduleProposal::id)
                .collect(Collectors.toSet());
    }

    private static List<ScheduleProposal> answerCards(Collection<ScheduleProposal> proposals) {
        return proposals.stream()
                .filter(proposal -> proposal.type() == ProposalType.ANSWER_INVITE)
                .toList();
    }

    private Map<UUID, OpenInvites.Invite> openOf(UUID userId) {
        return openInvites.of(userId).stream()
                .collect(Collectors.toMap(OpenInvites.Invite::scheduleId, Function.identity(), (left, right) -> left));
    }

    /** 정해진 대상, 없으면 고를 후보. */
    private static List<UUID> pointedAt(ScheduleProposal card) {
        return card.targetScheduleIds().isEmpty() ? card.targetCandidateIds() : card.targetScheduleIds();
    }

    private static List<InviteRefResponse> refsOf(ScheduleProposal card, Map<UUID, OpenInvites.Invite> open) {
        if (card.status() != ProposalStatus.PENDING) {
            // 처리한 카드 — 요청은 닫혔다. 그때 본 제목·때로 그린다.
            return card.targetScheduleIds().stream()
                    .map(id -> new InviteRefResponse(
                            id,
                            card.proposedSchedule().title(),
                            card.proposedSchedule().startAt(),
                            Boolean.TRUE.equals(card.proposedSchedule().allDay()),
                            null))
                    .toList();
        }
        return pointedAt(card).stream()
                .filter(open::containsKey)
                .map(id -> refOf(open.get(id)))
                .toList();
    }

    private static InviteRefResponse refOf(OpenInvites.Invite invite) {
        return new InviteRefResponse(
                invite.scheduleId(),
                invite.title(),
                invite.startAt(),
                invite.allDay(),
                invite.teamId() == null
                        ? null
                        : new TeamTagResponse(invite.teamId(), invite.teamName(), invite.teamColor()));
    }
}

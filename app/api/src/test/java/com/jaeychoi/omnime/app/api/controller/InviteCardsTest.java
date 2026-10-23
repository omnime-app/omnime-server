package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.InviteRefResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 참여 답 카드가 가리키는 요청 — 대기 카드는 지금 열린 요청에서 읽고, 더는 답할 수 없는 대기 카드는 거둔다(설계 5, Q6). 처리한 카드는 그때
 * 본 제목·때다. 응답에는 만들 일정({@code proposedSchedule})이 없다 — 옛 앱은 그 카드를 그리지 않는다.
 */
class InviteCardsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TEAM_ID = UUID.randomUUID();
    private static final OffsetDateTime RUN_AT = OffsetDateTime.parse("2026-10-25T07:00:00+09:00");

    private final OpenInvites.Invite run = invite("한강 10km", RUN_AT);
    private final OpenInvites.Invite party = invite("송년회", OffsetDateTime.parse("2026-10-31T20:00:00+09:00"));

    @Test
    void aWaitingCardShowsTheOpenInviteWithItsTeam() {
        InviteCards cards = new InviteCards(userId -> List.of(run, party));
        ScheduleProposal card = answering(List.of(run.scheduleId()), List.of());

        assertThat(cards.of(USER_ID, List.of(card)).get(card.id()))
                .containsExactly(new InviteRefResponse(
                        run.scheduleId(), "한강 10km", RUN_AT, false, new TeamTagResponse(TEAM_ID, "러닝 크루", "#FF8A00")));
    }

    /** 고르기 카드는 아직 열린 후보만 보인다. */
    @Test
    void aPickingCardShowsOnlyTheCandidatesStillOpen() {
        InviteCards cards = new InviteCards(userId -> List.of(party));
        ScheduleProposal card = answering(List.of(), List.of(run.scheduleId(), party.scheduleId()));

        assertThat(cards.of(USER_ID, List.of(card)).get(card.id()))
                .extracting(InviteRefResponse::scheduleId)
                .containsExactly(party.scheduleId());
    }

    /** 다른 데서 답했거나 일정이 시작했거나 모임을 나갔으면 열린 요청이 아니다 — 대기 카드를 거둔다. 처리한 카드는 기록이라 남는다. */
    @Test
    void recallsWaitingCardsWhoseInvitesAreNoLongerOpen() {
        InviteCards cards = new InviteCards(userId -> List.of(party));
        ScheduleProposal stays = answering(List.of(party.scheduleId()), List.of());
        ScheduleProposal answeredElsewhere = answering(List.of(run.scheduleId()), List.of());
        ScheduleProposal nothingLeft = answering(List.of(), List.of(run.scheduleId()));
        ScheduleProposal handled =
                answering(List.of(run.scheduleId()), List.of()).accepted();

        assertThat(cards.recalled(USER_ID, List.of(stays, answeredElsewhere, nothingLeft, handled)))
                .containsExactlyInAnyOrder(answeredElsewhere.id(), nothingLeft.id());
    }

    /** 처리한 카드는 요청이 닫혔으니 그때 본 제목·때로 그린다. */
    @Test
    void aHandledCardShowsWhatItShowedThen() {
        InviteCards cards = new InviteCards(userId -> List.of());
        ScheduleProposal handled =
                answering(List.of(run.scheduleId()), List.of()).accepted();

        assertThat(cards.of(USER_ID, List.of(handled)).get(handled.id()))
                .containsExactly(new InviteRefResponse(run.scheduleId(), "한강 10km", RUN_AT, false, null));
    }

    @Test
    void doesNotReadInvitesWithoutAnswerCards() {
        InviteCards cards = new InviteCards(userId -> {
            throw new AssertionError("참여 답 카드가 없는데 요청을 읽었다");
        });

        assertThat(cards.of(USER_ID, List.of())).isEmpty();
        assertThat(cards.recalled(USER_ID, List.of())).isEmpty();
    }

    /** 응답에는 만들 일정이 없고, 읽은 답과 요청이 실린다. */
    @Test
    void theResponseCarriesTheAnswerAndInvitesButNoScheduleToMake() {
        ScheduleProposal card = answering(List.of(run.scheduleId()), List.of());
        List<InviteRefResponse> refs = new InviteCards(userId -> List.of(run))
                .of(USER_ID, List.of(card))
                .get(card.id());

        ScheduleProposalResponse response =
                ScheduleProposalResponse.from(card, List.of(), null, null, null, null, null, refs);

        assertThat(response.proposedSchedule()).isNull();
        assertThat(response.inviteAnswer()).isEqualTo("JOIN");
        assertThat(response.invites()).isEqualTo(refs);
    }

    private ScheduleProposal answering(List<UUID> targets, List<UUID> candidates) {
        return ScheduleProposal.answeringInvite(
                USER_ID,
                null,
                targets,
                candidates,
                "JOIN",
                targets.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : ProposalReviewReason.AUTOMATION_MODE,
                0.95,
                "토요일 러닝 갈게",
                new ScheduleDraft(
                        targets.isEmpty() ? null : "한강 10km",
                        targets.isEmpty() ? null : RUN_AT,
                        null,
                        null,
                        null,
                        null,
                        targets.isEmpty() ? null : false,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }

    private static OpenInvites.Invite invite(String title, OffsetDateTime startAt) {
        return new OpenInvites.Invite(UUID.randomUUID(), title, startAt, false, TEAM_ID, "러닝 크루", "#FF8A00");
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalTeam;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

/**
 * AI 대화에서 모임을 골라 요청한 제안의 꼬리표 — 지금 멤버인 모임이면 이름·색, 그사이 나간 모임이면 이름은 빈 글이다(옛 앱은 이름을
 * 꼭 있는 값으로 읽어 {@code null}이면 목록 전체를 읽지 못한다). 요청한 모임 제안이 아니면 싣지 않는다.
 */
class AskedTeamTagsTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    void tagsAskedProposalsAndLeavesTheNameEmptyForATeamThatIsGone() {
        UUID running = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        AskedTeamTags tags = new AskedTeamTags(
                userId -> Map.of(running, new TeamCard(running, "러닝 크루", "#FF8A00")), people -> Map.of());
        ScheduleProposal mine = proposal().forTeam(ProposalTeam.asked(running));
        ScheduleProposal left = proposal().forTeam(ProposalTeam.asked(gone));
        ScheduleProposal personal = proposal();

        Map<UUID, TeamTagResponse> found = tags.of(USER_ID, List.of(mine, left, personal));

        assertThat(found)
                .containsEntry(mine.id(), new TeamTagResponse(running, "러닝 크루", "#FF8A00"))
                .containsEntry(left.id(), new TeamTagResponse(gone, "", null))
                .doesNotContainKey(personal.id());
    }

    /** 고른 멤버는 지금 별명으로, 못 맞춘 이름은 그대로 — 카드가 보여 주고, 못 맞춘 이름이 있으면 [보내기]를 막는다. */
    @Test
    void carriesTheAskedSettingsWithTheMembersCurrentNames() {
        UUID running = UUID.randomUUID();
        UUID minsu = UUID.randomUUID();
        AskedTeamTags tags = new AskedTeamTags(
                userId -> Map.of(running, new TeamCard(running, "러닝 크루", "#FF8A00")),
                people -> people.contains(minsu) ? Map.of(minsu, "민수") : Map.of());
        ScheduleProposal mine = proposal()
                .forTeam(ProposalTeam.asked(
                        running, new AskedTeamSettings("PLAIN", false, List.of(minsu), List.of("철수"), true, false)));

        ScheduleProposalResponse.AskedTeamSettingsResponse settings =
                tags.of(USER_ID, List.of(mine)).get(mine.id()).settings();

        assertThat(settings.audience()).isEqualTo("SELECTED");
        assertThat(settings.members()).containsExactly(new ScheduleProposalResponse.MemberRef(minsu, "민수"));
        assertThat(settings.unmatchedNames()).containsExactly("철수");
        assertThat(settings.applyOpen()).isTrue();
        assertThat(settings.sendable()).isFalse();
    }

    /** 대기 중인데 더는 만들 수 없는 모임의 제안은 거둔다(Q6) — 받아들인 제안은 기록이라 남는다. */
    @Test
    void recallsWaitingProposalsOfATeamThatIsGone() {
        UUID running = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        AskedTeamTags tags = new AskedTeamTags(
                userId -> Map.of(running, new TeamCard(running, "러닝 크루", "#FF8A00")), people -> Map.of());
        ScheduleProposal stays = proposal().forTeam(ProposalTeam.asked(running));
        ScheduleProposal waiting = proposal().forTeam(ProposalTeam.asked(gone));
        ScheduleProposal handled = proposal().forTeam(ProposalTeam.asked(gone)).accepted();

        assertThat(tags.recalled(USER_ID, List.of(stays, waiting, handled))).containsExactly(waiting.id());
    }

    @Test
    void doesNotLookUpTeamsWithoutAskedProposals() {
        AskedTeamTags tags = new AskedTeamTags(
                userId -> {
                    throw new AssertionError("요청한 모임 제안이 없는데 모임을 읽었다");
                },
                people -> {
                    throw new AssertionError("요청한 모임 제안이 없는데 이름을 읽었다");
                });

        assertThat(tags.of(USER_ID, List.of(proposal()))).isEmpty();
    }

    private static ScheduleProposal proposal() {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                null,
                0.95,
                false,
                "토요일 7시 송년회",
                List.of(),
                new ScheduleDraft(
                        "송년회",
                        OffsetDateTime.parse("2026-10-24T19:00+09:00"),
                        null,
                        null,
                        null,
                        OffsetDateTime.parse("2026-10-24T21:00+09:00"),
                        false,
                        null,
                        null,
                        null,
                        DraftCategoryKind.PLAIN,
                        DraftRecurrence.NONE,
                        null,
                        null,
                        null),
                InterpretationTrace.unknown());
    }
}

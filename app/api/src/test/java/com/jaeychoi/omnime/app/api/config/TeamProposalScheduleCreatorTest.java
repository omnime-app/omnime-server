package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/** 모임 일정의 성격은 AI가 읽은 것으로 고른다 — 모임 일정에는 개인 종류가 없다(2026-10-05 서버 설계 8절). */
class TeamProposalScheduleCreatorTest {

    @Test
    void mapsWhatTheModelReadToTheTeamScheduleType() {
        assertThat(TeamProposalScheduleCreator.typeOf(DraftCategoryKind.TODO)).isEqualTo(TeamCategoryType.TODO);
        assertThat(TeamProposalScheduleCreator.typeOf(DraftCategoryKind.ANNIVERSARY))
                .isEqualTo(TeamCategoryType.ANNIVERSARY);
        assertThat(TeamProposalScheduleCreator.typeOf(DraftCategoryKind.ITINERARY))
                .isEqualTo(TeamCategoryType.ITINERARY);
        assertThat(TeamProposalScheduleCreator.typeOf(DraftCategoryKind.CHALLENGE))
                .isEqualTo(TeamCategoryType.CHALLENGE);
        assertThat(TeamProposalScheduleCreator.typeOf(DraftCategoryKind.PLAIN)).isEqualTo(TeamCategoryType.PLAIN);
        assertThat(TeamProposalScheduleCreator.typeOf(null)).isEqualTo(TeamCategoryType.PLAIN);
    }
}

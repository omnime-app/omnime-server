package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.ProposedScheduleResponse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/** 변경 카드의 설정 칸 — 요청 표시와 상관없이, 바꾸는 것이 있을 때만 오고, 빈 칸은 싣지 않는다. */
class ProposedSettingsResponseTest {

    private static ScheduleDraft draft(DraftSettings settings) {
        return new ScheduleDraft(
                "헬스",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftCourse.none(),
                settings);
    }

    @Test
    void carriesWhatChangesAndWhatGoes() {
        DraftSettings settings = new DraftSettings(
                List.of(),
                "등 운동",
                null,
                "#E64545",
                null,
                true,
                false,
                null,
                null,
                DraftCategoryKind.TODO,
                null,
                List.of("STEPS"));

        ScheduleProposalResponse.ProposedSettingsResponse shown = ProposedScheduleResponse.from(
                        ProposalType.UPDATE, draft(settings), true)
                .settings();

        assertThat(shown.reminderMinutesBeforeList()).isEmpty();
        assertThat(shown.notesAppend()).isEqualTo("등 운동");
        assertThat(shown.color()).isEqualTo("#E64545");
        assertThat(shown.clearCategory()).isTrue();
        assertThat(shown.clearRecurrenceEndAt()).isNull();
        assertThat(shown.teamCategoryType()).isEqualTo(DraftCategoryKind.TODO);
        assertThat(shown.drops()).containsExactly("STEPS");
    }

    @Test
    void nothingToShowIsNull() {
        assertThat(ProposedScheduleResponse.from(ProposalType.UPDATE, draft(DraftSettings.none()), true)
                        .settings())
                .isNull();
        DraftSettings color =
                new DraftSettings(null, null, null, "#E64545", null, false, false, null, null, null, null, null);
        assertThat(ProposedScheduleResponse.from(ProposalType.CREATE, draft(color), true)
                        .settings())
                .as("새 일정")
                .isNull();
    }

    @Test
    void settingsComeWithoutTheRenamesFlag() {
        DraftSettings color =
                new DraftSettings(null, null, null, "#E64545", null, false, false, null, null, null, null, null);

        ProposedScheduleResponse shown = ProposedScheduleResponse.from(ProposalType.UPDATE, draft(color), false);

        assertThat(shown.settings().color()).isEqualTo("#E64545");
    }
}

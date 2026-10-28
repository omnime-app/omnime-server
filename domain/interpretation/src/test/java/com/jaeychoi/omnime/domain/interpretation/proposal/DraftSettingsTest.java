package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 메모 붙이기·갈기와 빈 설정. */
class DraftSettingsTest {

    private static DraftSettings notes(String append, String replace) {
        return new DraftSettings(null, append, replace, null, null, false, false, null, null, null, null, null);
    }

    @Test
    void appendsOnANewLine() {
        assertThat(notes("보험증 챙기기", null).notesAfter("2층 데스크  ")).isEqualTo("2층 데스크\n보험증 챙기기");
    }

    @Test
    void appendingToNoNotesIsJustTheText() {
        assertThat(notes("보험증 챙기기", null).notesAfter(null)).isEqualTo("보험증 챙기기");
        assertThat(notes("보험증 챙기기", null).notesAfter(" ")).isEqualTo("보험증 챙기기");
    }

    @Test
    void replacesThenAppends() {
        assertThat(notes("둘째 줄", "첫 줄").notesAfter("옛 메모")).isEqualTo("첫 줄\n둘째 줄");
        assertThat(notes(null, "새 메모").notesAfter("옛 메모")).isEqualTo("새 메모");
    }

    @Test
    void untouchedNotesStayAsTheyAre() {
        assertThat(DraftSettings.none().notesAfter("옛 메모")).isNull();
        assertThat(notes(" ", " ").changesNotes()).isFalse();
    }

    @Test
    void warningsAreNotChanges() {
        DraftSettings drops =
                new DraftSettings(null, null, null, null, null, false, false, null, null, null, null, List.of("STEPS"));

        assertThat(drops.isEmpty()).isTrue();
        assertThat(DraftSettings.none().isEmpty()).isTrue();
    }

    @Test
    void groupFieldsAreNotScheduleWrites() {
        DraftSettings team = new DraftSettings(
                null, null, null, null, null, false, false, null, null, DraftCategoryKind.TODO, true, null);

        assertThat(team.isEmpty()).isFalse();
        assertThat(team.writesSchedule()).isFalse();
    }
}

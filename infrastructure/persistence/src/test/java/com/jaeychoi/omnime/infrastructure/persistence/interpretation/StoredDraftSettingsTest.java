package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;

/** 변경 제안의 설정이 저장했다 읽어도 같은지 — 빈 설정은 칸을 비우고, 못 읽는 값은 설정 없음이다. */
class StoredDraftSettingsTest {

    @Test
    void roundTrips() {
        DraftSettings settings = new DraftSettings(
                List.of(),
                "보험증",
                "새 메모",
                "#E64545",
                "America/New_York",
                true,
                true,
                2019,
                List.of(100, 1000),
                DraftCategoryKind.CHALLENGE,
                false,
                List.of("STEPS", "COURSE_HIDDEN"));

        assertThat(StoredDraftSettings.read(StoredDraftSettings.write(settings)))
                .isEqualTo(settings);
    }

    @Test
    void anEmptyReminderListIsKeptApartFromNoReminders() {
        DraftSettings off =
                new DraftSettings(List.of(), null, null, null, null, false, false, null, null, null, null, null);

        assertThat(StoredDraftSettings.read(StoredDraftSettings.write(off)).reminders())
                .isNotNull()
                .isEmpty();
    }

    @Test
    void nothingToKeepLeavesTheColumnEmpty() {
        assertThat(StoredDraftSettings.write(DraftSettings.none())).isNull();
        assertThat(StoredDraftSettings.read(null)).isEqualTo(DraftSettings.none());
        assertThat(StoredDraftSettings.read("{broken")).isEqualTo(DraftSettings.none());
    }

    /** 개인 일정의 종류 바꾸기는 사라지는 것만 든다 — 그것도 남긴다. */
    @Test
    void keepsWarningsAlone() {
        DraftSettings drops =
                new DraftSettings(null, null, null, null, null, false, false, null, null, null, null, List.of("STEPS"));

        assertThat(StoredDraftSettings.read(StoredDraftSettings.write(drops)).drops())
                .containsExactly("STEPS");
    }
}

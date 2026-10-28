package com.jaeychoi.omnime.domain.support.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseDecision;

/** 버튼 글자는 짧고(채널 상한 100자), 되읽히고, 지어낸 글자는 무엇도 하지 않는다. */
class ButtonIdsTest {

    @Test
    void roundTripsAndStaysShort() {
        UUID id = UUID.randomUUID();
        String button = ButtonIds.button(id, CaseDecision.PROGRESS_NOTE, 12);

        assertThat(button.length()).isLessThanOrEqualTo(100);
        assertThat(ButtonIds.parse(button)).contains(new ButtonIds.Pressed(id, CaseDecision.PROGRESS_NOTE, 12, false));
        assertThat(ButtonIds.parse(ButtonIds.modal(id, CaseDecision.REPLY, 3)))
                .contains(new ButtonIds.Pressed(id, CaseDecision.REPLY, 3, true));
    }

    @Test
    void ignoresAnythingItDidNotMake() {
        assertThat(ButtonIds.parse(null)).isEmpty();
        assertThat(ButtonIds.parse("b:not-a-uuid:CONFIRM:1")).isEmpty();
        assertThat(ButtonIds.parse("b:" + UUID.randomUUID() + ":SUSPEND_EVERYONE:1"))
                .isEmpty();
        assertThat(ButtonIds.parse("x:" + UUID.randomUUID() + ":CONFIRM:1")).isEmpty();
    }
}

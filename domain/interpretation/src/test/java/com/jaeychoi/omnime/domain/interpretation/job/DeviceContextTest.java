package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** 기기 문맥은 앱 설정 화면이 고를 수 있는 값만 든다. 실은 몫이 없는 기기 문맥은 말에 남지 않는다. */
class DeviceContextTest {

    private static DeviceContext.Settings settings(
            String themeId, int textStep, DayOfWeek weekStart, Set<DayOfWeek> weekends) {
        return new DeviceContext.Settings(themeId, textStep, weekStart, weekends, true, true);
    }

    @Test
    void takesOnlyValuesTheSettingsScreenOffers() {
        assertThat(settings(" latte ", 0, DayOfWeek.SUNDAY, null).themeId()).isEqualTo("latte");
        assertThat(settings("latte", 6, DayOfWeek.MONDAY, Set.of()).coloredWeekends())
                .isEmpty();

        assertThat(settings("latte", 3, DayOfWeek.SATURDAY, Set.of()).weekStart())
                .isEqualTo(DayOfWeek.SATURDAY);

        assertThatThrownBy(() -> settings("", 3, DayOfWeek.MONDAY, Set.of()))
                .isInstanceOf(InvalidDeviceContextException.class);
        assertThatThrownBy(() -> settings("a".repeat(65), 3, DayOfWeek.MONDAY, Set.of()))
                .isInstanceOf(InvalidDeviceContextException.class);
        assertThatThrownBy(() -> settings("latte", 7, DayOfWeek.MONDAY, Set.of()))
                .isInstanceOf(InvalidDeviceContextException.class);
        assertThatThrownBy(() -> settings("latte", -1, DayOfWeek.MONDAY, Set.of()))
                .isInstanceOf(InvalidDeviceContextException.class);
        assertThatThrownBy(() -> settings("latte", 3, DayOfWeek.TUESDAY, Set.of()))
                .isInstanceOf(InvalidDeviceContextException.class);
        assertThatThrownBy(() -> settings("latte", 3, DayOfWeek.MONDAY, Set.of(DayOfWeek.FRIDAY)))
                .isInstanceOf(InvalidDeviceContextException.class);
    }

    @Test
    void aMessageKeepsItsDeviceContextAndDropsAnEmptyOne() {
        DeviceContext device = DeviceContext.of(settings("latte", 3, DayOfWeek.MONDAY, Set.of(DayOfWeek.SUNDAY)));
        Instant now = Instant.parse("2026-10-29T03:00:00Z");

        InterpretationMessage with = new InterpretationMessage(
                null, "글자 크게", List.of(), List.of(), now, null, List.of(), Optional.of(device));
        InterpretationMessage empty = new InterpretationMessage(
                null, "테마", List.of(), List.of(), now, null, List.of(), Optional.of(DeviceContext.of(null)));

        assertThat(with.device()).contains(device);
        assertThat(with.resent().device()).contains(device);
        assertThat(empty.device()).isEmpty();
        assertThat(InterpretationMessage.ofText("메신저 글", now).device()).isEmpty();
    }
}

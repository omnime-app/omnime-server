package com.jaeychoi.omnime.domain.roster.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;

/**
 * 시각 규칙을 {@code ShiftClock}으로 옮긴 뒤에도 모임 근무 시간대의 답이 같은가. 옮기기 전의 계산을 그대로 적어 두고 15분 간격의
 * 모든 시작·끝 짝(96 × 96)에서 길이·야간 자동 판정·끝나는 시각을 견준다.
 */
class ShiftTypeClockParityTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 3);

    @Test
    void answersExactlyAsBeforeTheClockMovedForEveryQuarterHourPair() {
        int compared = 0;
        for (int s = 0; s < 96; s++) {
            for (int e = 0; e < 96; e++) {
                LocalTime start = LocalTime.ofSecondOfDay(s * 15L * 60);
                LocalTime end = LocalTime.ofSecondOfDay(e * 15L * 60);
                assertThat(ShiftType.autoNight(start, end))
                        .as("night %s~%s", start, end)
                        .isEqualTo(Before.autoNight(start, end));
                if (start.equals(end)) {
                    continue;
                }
                ShiftType shift = ShiftType.of("s", "근무", "D", start, end, 0, null, null);
                assertThat(shift.lengthMinutes()).isEqualTo(Before.lengthMinutes(start, end));
                assertThat(shift.night()).isEqualTo(Before.autoNight(start, end));
                assertThat(shift.endOn(DAY)).isEqualTo(DAY.atTime(start).plusMinutes(Before.lengthMinutes(start, end)));
                assertThat(shift.startOn(DAY)).isEqualTo(DAY.atTime(start));
                compared++;
            }
        }
        assertThat(compared).isEqualTo(96 * 96 - 96);
    }

    /** 옮기기 전 {@code ShiftType} 안에 있던 계산 그대로(2026-10-31 develop). */
    private static final class Before {

        private static final LocalTime NIGHT_START = LocalTime.of(22, 0);
        private static final int NIGHT_LENGTH_MINUTES = 8 * 60;

        static boolean autoNight(LocalTime start, LocalTime end) {
            if (start.equals(end)) {
                return false;
            }
            int from = start.toSecondOfDay() / 60;
            int to = from + lengthMinutes(start, end);
            int overlap = 0;
            for (int nightFrom = NIGHT_START.toSecondOfDay() / 60 - 24 * 60;
                    nightFrom <= 48 * 60;
                    nightFrom += 24 * 60) {
                int nightTo = nightFrom + NIGHT_LENGTH_MINUTES;
                overlap += Math.max(0, Math.min(to, nightTo) - Math.max(from, nightFrom));
            }
            return overlap >= 3 * 60;
        }

        static int lengthMinutes(LocalTime start, LocalTime end) {
            int minutes = (end.toSecondOfDay() - start.toSecondOfDay()) / 60;
            return minutes > 0 ? minutes : minutes + 24 * 60;
        }
    }
}

package com.jaeychoi.omnime.domain.roster.solve;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;

/**
 * 부딪힌 조건의 이름은 사용자에게 그대로 간다 — 앱의 조건 이름과 같은 정식 용어로, 값에는 단위를 붙인다(2026-10-30 근무표 문구 개정).
 * 종류를 하나 더하면 이 표도 함께 채워야 한다.
 */
class ConflictLabelsTest {

    @Test
    void namesEveryConditionTheWayTheAppNamesIt() {
        Map<ConditionType, String> expected = new EnumMap<>(ConditionType.class);
        expected.put(ConditionType.WEEKLY_MAX_DAYS, "주간 최대 근무 5일");
        expected.put(ConditionType.WEEKLY_MIN_DAYS, "주간 최소 근무 2일");
        expected.put(ConditionType.MAX_CONSECUTIVE_DAYS, "최대 연속 근무일수 5일");
        expected.put(ConditionType.MIN_REST_HOURS, "근무 간 최소 휴식 11시간");
        expected.put(ConditionType.WEEKLY_MAX_HOURS, "주간 최대 근무 52시간");
        expected.put(ConditionType.MAX_CONSECUTIVE_NIGHTS, "최대 연속 야간 근무일수 3일");
        expected.put(ConditionType.REST_AFTER_NIGHTS, "야간 근무 후 최소 휴식 48시간");
        expected.put(ConditionType.MONTHLY_MAX_NIGHTS, "월간 최대 야간 근무일수 14일");
        expected.put(ConditionType.NO_NIGHT_OFF_DAY, "야간→휴무→데이 근무 금지");
        expected.put(ConditionType.ONE_SHIFT_PER_DAY, "하루 최대 한 근무");
        expected.put(ConditionType.NO_CLOSE_THEN_OPEN, "마감 다음 날 오픈 근무 금지");
        expected.put(ConditionType.EVEN_WEEKENDS, "주말 근무 횟수 균등 배분");
        expected.put(ConditionType.EVEN_COUNTS, "근무 횟수 균등 배분");
        expected.put(ConditionType.CARRY_OVER_COUNTS, "이전 근무표 반영");
        expected.put(ConditionType.MAX_OFF_WISHES, "멤버별 ‘휴무 희망’ 최대 횟수 4일");
        expected.put(ConditionType.MAX_UNAVAILABLE, "‘안 돼요’ 최대 횟수");
        assertThat(expected).as("모든 종류의 이름을 본다").hasSize(ConditionType.values().length);

        for (Condition condition : ConditionType.defaults()) {
            assertThat(ConflictLabels.conditionOf(condition).label())
                    .as(condition.type().name())
                    .isEqualTo(expected.get(condition.type()));
        }
    }
}

package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;

class ScheduleReferenceTest {

    @Test
    void 이름만_있는_전부는_한_건으로_읽는다() {
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ALL, "주간 회의", null, null, null, null, null, null);

        assertThat(reference.scope()).isEqualTo(ReferenceScope.ONE);
        assertThat(reference.describesTarget()).isTrue();
    }

    @Test
    void 기간이_있는_전부는_그대로다() {
        OffsetDateTime from = OffsetDateTime.parse("2026-09-25T00:00+09:00");
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ALL, "회의", from, from.plusDays(1), null, null, null, null);

        assertThat(reference.scope()).isEqualTo(ReferenceScope.ALL);
    }

    @Test
    void 이름도_기간도_없는_전부는_그대로_성립하지_않는다() {
        ScheduleReference reference =
                new ScheduleReference(ReferenceScope.ALL, null, null, null, null, null, null, null);

        assertThat(reference.scope()).isEqualTo(ReferenceScope.ALL);
        assertThat(reference.describesTarget()).isFalse();
    }

    @Test
    void 이름을_말했으면_최근_표시를_지운다() {
        ScheduleReference named = new ScheduleReference(ReferenceScope.ONE, "치과", null, null, null, null, true, null);
        ScheduleReference pointed = new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, true, null);

        assertThat(named.recent()).isNull();
        assertThat(pointed.recent()).isTrue();
    }
}

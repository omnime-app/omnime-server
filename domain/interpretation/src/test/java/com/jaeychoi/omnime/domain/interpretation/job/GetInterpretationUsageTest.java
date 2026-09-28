package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;

class GetInterpretationUsageTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final Instant NOW = seoul(2026, 9, 20);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryQuotaResets resets = new InMemoryQuotaResets();
    private final InterpretationQuota quota = new InterpretationQuota(
            jobs,
            new ResettableQuotaPeriods(
                    new CalendarMonthQuotaPeriods(userId -> SEOUL, Clock.fixed(NOW, ZoneOffset.UTC)), resets),
            30);
    private final GetInterpretationUsage getUsage = new GetInterpretationUsage(quota, resets);

    @Test
    void reportsTheCountAndThePeriodTheGuardUses() {
        submit(seoul(2026, 9, 3));
        submit(seoul(2026, 9, 10));

        InterpretationUsage usage = getUsage.of(USER_ID);

        assertThat(usage).isEqualTo(new InterpretationUsage(2, 30, seoul(2026, 9, 1), seoul(2026, 10, 1), null));
    }

    @Test
    void showsAResetMadeWithinThisMonth() {
        submit(seoul(2026, 9, 3));
        resets.record(USER_ID, ADMIN_ID, seoul(2026, 9, 15));

        InterpretationUsage usage = getUsage.of(USER_ID);

        assertThat(usage)
                .isEqualTo(new InterpretationUsage(0, 30, seoul(2026, 9, 15), seoul(2026, 10, 1), seoul(2026, 9, 15)));
    }

    /** 지난달의 초기화는 이번 달 숫자와 상관이 없다. 보여 주면 "이번 달에 누가 풀어 줬나"로 읽힌다. */
    @Test
    void hidesAResetFromAnEarlierMonth() {
        resets.record(USER_ID, ADMIN_ID, seoul(2026, 8, 25));

        assertThat(getUsage.of(USER_ID).lastResetAt()).isNull();
    }

    private void submit(Instant at) {
        jobs.save(InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시 회의", List.of(), List.of(), at, null),
                false,
                false));
    }

    private static Instant seoul(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(SEOUL).toInstant();
    }
}

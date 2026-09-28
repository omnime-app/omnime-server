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

/** 관리자 초기화가 한도 구간의 시작만 당기고, 세는 쪽 전부가 그 구간 하나를 보는지를 고정한다. */
class ResettableQuotaPeriodsTest {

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
            2);

    @Test
    void countsOnlyWhatCameAfterTheResetWithinThisMonth() {
        submit(seoul(2026, 9, 3));
        submit(seoul(2026, 9, 10));
        assertThat(quota.hasRemaining(USER_ID)).as("초기화 전에는 다 썼다").isFalse();

        resets.record(USER_ID, ADMIN_ID, seoul(2026, 9, 15));

        assertThat(quota.used(USER_ID)).isZero();
        assertThat(quota.hasRemaining(USER_ID)).isTrue();

        submit(seoul(2026, 9, 16));
        assertThat(quota.used(USER_ID)).as("초기화 뒤에 쓴 것은 다시 센다").isEqualTo(1);
    }

    /** 초기화는 이번 구간의 셈을 비울 뿐 구간을 옮기지 않는다. 다음 달 1일에는 원래대로 새로 찬다. */
    @Test
    void keepsTheNextResetWhereTheCalendarPutsIt() {
        resets.record(USER_ID, ADMIN_ID, seoul(2026, 9, 15));

        assertThat(quota.periodOf(USER_ID).startsAt()).isEqualTo(seoul(2026, 9, 15));
        assertThat(quota.resetsAt(USER_ID)).isEqualTo(seoul(2026, 10, 1));
    }

    /** 지난달의 초기화로 시작을 당기면 지난달 것까지 세게 된다. */
    @Test
    void ignoresAResetFromAnEarlierMonth() {
        resets.record(USER_ID, ADMIN_ID, seoul(2026, 8, 25));

        assertThat(quota.periodOf(USER_ID).startsAt()).isEqualTo(seoul(2026, 9, 1));
    }

    /** 막는 쪽도 같은 구간을 본다. 표시만 0이 되고 상한 판정이 그대로면 "초기화했는데 막힘"이 난다. */
    @Test
    void theGuardedSaveSeesTheResetToo() {
        submit(seoul(2026, 9, 3));
        submit(seoul(2026, 9, 10));
        assertThat(quota.saveIfRemaining(USER_ID, job(NOW))).isEmpty();

        resets.record(USER_ID, ADMIN_ID, seoul(2026, 9, 15));

        assertThat(quota.saveIfRemaining(USER_ID, job(NOW))).isPresent();
    }

    private void submit(Instant at) {
        jobs.save(job(at));
    }

    private static InterpretationJob job(Instant at) {
        return InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시 회의", List.of(), List.of(), at, null),
                false,
                false);
    }

    private static Instant seoul(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(SEOUL).toInstant();
    }
}

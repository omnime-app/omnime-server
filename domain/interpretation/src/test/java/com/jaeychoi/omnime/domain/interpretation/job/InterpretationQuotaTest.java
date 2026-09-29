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
import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;

/** 한도를 세는 구간이 어디서 오는지를 고정한다. 구독이 들어오면 바뀌는 것은 이 구간 하나여야 한다. */
class InterpretationQuotaTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();

    /**
     * <b>세는 시작과 알려 주는 끝이 같은 곳에서 나온다.</b> 둘을 따로 계산하면 앵커가 사람마다
     * 달라지는 날 한쪽만 고쳐 어긋나고, 사용자는 "초기화됐다고 했는데 여전히 막힘"을 만난다.
     */
    @Test
    void countsFromTheStartOfTheSamePeriodItPromisesToResetAt() {
        Instant midMonth = seoul(2026, 9, 15);
        InterpretationQuota quota = quotaAt(midMonth, 60);

        assertThat(quota.resetsAt(USER_ID)).isEqualTo(seoul(2026, 10, 1));

        submit(seoul(2026, 8, 31));
        assertThat(quota.used(USER_ID)).as("지난 구간의 것은 넘어오지 않는다").isZero();

        submit(seoul(2026, 9, 1));
        assertThat(quota.used(USER_ID)).as("구간이 열린 그 순간부터 센다").isEqualTo(1);
    }

    /** 경계는 사용자의 시간대다. 서울에서 10월 1일 아침에 연 사람에게 아직 9월이라고 말하면 안 된다. */
    @Test
    void putsTheBoundaryWhereTheUserSeesIt() {
        // 서울은 이미 10월 1일 아침, UTC로는 아직 9월 30일 밤이다.
        InterpretationQuota quota = quotaAt(Instant.parse("2026-09-30T22:00:00Z"), 60);
        submit(seoul(2026, 9, 20));

        assertThat(quota.used(USER_ID)).as("사용자가 보는 달이 바뀌었으므로 지난달 것은 세지 않는다").isZero();
        assertThat(quota.resetsAt(USER_ID)).isEqualTo(seoul(2026, 11, 1));
    }

    /**
     * <b>구간이 달력에 매여 있지 않다.</b> 구독이 들어오면 1일에 결제한 사람과 15일에 결제한 사람의
     * "이번 달"이 달라진다 — 그때 바뀌는 것은 구간을 주는 쪽 하나이고, 세는 쪽도 화면도 그대로다.
     *
     * <p>여기서 결제일 앵커를 흉내내 그 약속을 고정한다. 15일에 결제한 사람은 <b>지난 15일부터</b>
     * 세고, 다음 15일에 다시 찬다.
     */
    @Test
    void letsThePeriodBeAnchoredToSomethingOtherThanTheCalendar() {
        QuotaPeriods billedOnTheFifteenth = userId -> new QuotaPeriod(seoul(2026, 9, 15), seoul(2026, 10, 15));
        InterpretationQuota quota = new InterpretationQuota(jobs, billedOnTheFifteenth, 60);

        submit(seoul(2026, 9, 10));
        assertThat(quota.used(USER_ID)).as("결제 구간이 열리기 전의 것은 세지 않는다").isZero();

        submit(seoul(2026, 9, 20));
        assertThat(quota.used(USER_ID)).isEqualTo(1);
        assertThat(quota.resetsAt(USER_ID)).isEqualTo(seoul(2026, 10, 15));
    }

    private InterpretationQuota quotaAt(Instant now, int limit) {
        return new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(userId -> SEOUL, Clock.fixed(now, ZoneOffset.UTC)), limit);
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

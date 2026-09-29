package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;

/**
 * 구간의 <b>가장자리</b>만 본다. 한도를 세는 규칙은 {@code charged_at >= startsAt} 하나이고, 그 하나가
 * 어긋나는 순간 사용자는 달이 바뀌었는데도 막히거나 지난달 것을 이번 달에 또 낸다.
 *
 * <p>가장자리가 <b>사용자의 시간대</b>에 있다는 것이 이 파일의 두 번째 주제다. 서버 시간대로 세면
 * 지구 반대편의 사용자에게는 달이 하루 일찍 또는 늦게 바뀐다.
 */
class MonthlyQuotaPeriodBoundaryTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** UTC보다 뒤진 시간대이면서 서머타임이 있는 곳. 달의 길이가 24시간의 배수가 아니게 되는 자리다. */
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    /** 정시가 아닌 오프셋(+05:45). 경계를 "시" 단위로 계산하는 실수를 드러낸다. */
    private static final ZoneId KATHMANDU = ZoneId.of("Asia/Kathmandu");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();

    /**
     * <b>구간이 열리는 그 순간에 깎인 잡은 이번 구간의 것이다.</b> 비교가 {@code >}가 되면 매달 1일
     * 자정 정각에 낸 요청 하나가 어느 달에도 세어지지 않고 사라진다.
     */
    @Test
    void countsAJobChargedAtTheVeryInstantThePeriodOpens() {
        QuotaPeriods periods = calendarMonths(seoul(2026, 9, 15), SEOUL);
        InterpretationQuota quota = new InterpretationQuota(jobs, periods, 60);

        charge(periods.of(USER_ID).startsAt());

        assertThat(quota.used(USER_ID)).as("시작 정각은 이번 구간에 든다").isEqualTo(1);
    }

    /**
     * 반대쪽 한 칸. 실제 컬럼은 마이크로초까지만 담지만, 여기서 고정하는 것은 정밀도가 아니라
     * <b>시작 직전은 지난 구간</b>이라는 방향이다.
     */
    @Test
    void doesNotCountAJobChargedOneNanosecondBeforeThePeriodOpens() {
        QuotaPeriods periods = calendarMonths(seoul(2026, 9, 15), SEOUL);
        InterpretationQuota quota = new InterpretationQuota(jobs, periods, 60);

        charge(periods.of(USER_ID).startsAt().minusNanos(1));

        assertThat(quota.used(USER_ID)).as("시작 직전은 지난 구간의 것이다").isZero();
    }

    /**
     * {@code resetsAt}은 이 구간의 마지막 순간이 아니라 <b>다음 구간의 첫 순간</b>이다. 그래서 초기화
     * 정각에 깎인 잡은 다음 구간의 첫 건이 된다 — 경계에 빈틈이 없다.
     */
    @Test
    void countsAJobChargedAtTheResetInstantAsTheFirstOfTheNextPeriod() {
        QuotaPeriods september = calendarMonths(seoul(2026, 9, 15), SEOUL);

        charge(september.of(USER_ID).resetsAt());

        assertThat(new InterpretationQuota(jobs, calendarMonths(seoul(2026, 10, 5), SEOUL), 60).used(USER_ID))
                .as("초기화 정각에 깎인 것은 다음 구간의 첫 건이다")
                .isEqualTo(1);
    }

    /**
     * <b>세는 구간에는 양쪽 끝이 다 있다.</b> 한때 아래쪽만 있었다 — {@code countChargedSince}는
     * {@code charged_at >= startsAt}만 보고 {@code resetsAt}을 보지 않는다. 지금은 안전하다:
     * {@link CalendarMonthQuotaPeriods}가 구간을 <b>지금</b>에서 만들므로 {@code chargedAt}이
     * {@code resetsAt}을 넘길 수 없다.
     *
     * <p>그 안전은 구현 하나에 얹혀 있고, {@link QuotaPeriods}는 <b>구간이 지금에서 나오지 않을
     * 것</b>을 이미 예고한다 — 구독 구간은 계산이 아니라 영수증이 준 만료 시각을 읽어서 삼는다.
     * 갱신 영수증이 늦게 닿아 {@code resetsAt}이 과거인 동안, 그 뒤에 깎인 잡이 <b>이미 닫힌 구간</b>에
     * 함께 세어진다 — 사용자는 새 결제 주기가 시작됐는데도 지난 주기의 사용량에 막힌다.
     *
     * <p>여기서는 그 상황을 앵커를 직접 넣어 재현한다. 고칠 자리는 세는 질의에 위쪽 경계를 더하는
     * 것이다.
     */
    @Test
    void doesNotCountAJobChargedAfterThePeriodItBelongsToHasClosed() {
        Instant startsAt = seoul(2026, 9, 15);
        Instant resetsAt = seoul(2026, 10, 15);
        InterpretationQuota quota = new InterpretationQuota(jobs, userId -> new QuotaPeriod(startsAt, resetsAt), 60);

        charge(resetsAt);
        charge(resetsAt.plusSeconds(86_400));

        assertThat(quota.used(USER_ID)).as("닫힌 구간은 그 뒤에 깎인 것을 세지 않는다").isZero();
    }

    /**
     * <b>같은 UTC 순간이 사람마다 다른 달에 놓인다.</b> 서울이 10월로 넘어간 뒤에도 뉴욕은 아직
     * 9월이고, 그 네 시간 사이에 낸 요청은 서울 사용자에게는 10월 몫, 뉴욕 사용자에게는 9월 몫이다.
     */
    @Test
    void putsTheSameInstantInDifferentMonthsForUsersAheadOfAndBehindUtc() {
        // 서울은 10월 1일 11시, 뉴욕은 9월 30일 22시(EDT)인 순간.
        Instant charged = Instant.parse("2026-10-01T02:00:00Z");
        Instant now = Instant.parse("2026-10-01T06:00:00Z");
        charge(charged);

        assertThat(new InterpretationQuota(jobs, calendarMonths(now, SEOUL), 60).used(USER_ID))
                .as("서울에서는 이미 10월에 낸 것이다")
                .isEqualTo(1);
        assertThat(new InterpretationQuota(jobs, calendarMonths(now, NEW_YORK), 60).used(USER_ID))
                .as("뉴욕에서는 9월에 낸 것이라 10월 몫을 깎지 않는다")
                .isZero();
    }

    /**
     * 서머타임이 걸린 달에도 구간은 <b>그 지역의 자정</b>에서 열린다. UTC 자정이나 고정 오프셋으로
     * 계산하면 전환이 있는 달에만 경계가 한 시간 어긋나 그 틈의 요청이 잘못된 달에 앉는다.
     */
    @Test
    void opensAndClosesTheDaylightSavingMonthAtLocalMidnight() {
        QuotaPeriod november = calendarMonths(newYork(2026, 11, 10), NEW_YORK).of(USER_ID);

        assertThat(november.startsAt())
                .as("11월 1일 자정은 아직 서머타임(UTC-4)이다")
                .isEqualTo(Instant.parse("2026-11-01T04:00:00Z"));
        assertThat(november.resetsAt())
                .as("12월 1일 자정은 표준시(UTC-5)로 돌아온 뒤다")
                .isEqualTo(Instant.parse("2026-12-01T05:00:00Z"));
    }

    /**
     * <b>달의 길이가 24시간의 배수가 아니다.</b> "구간은 30일"처럼 길이로 다음 경계를 만들면 서머타임이
     * 바뀌는 달마다 한 시간씩 밀리고, 그 밀림은 해마다 쌓인다. 경계는 길이가 아니라 날짜에서 나온다.
     */
    @Test
    void makesDaylightSavingMonthsAnHourLongerOrShorterThanTheCalendarSuggests() {
        QuotaPeriod november = calendarMonths(newYork(2026, 11, 10), NEW_YORK).of(USER_ID);
        QuotaPeriod march = calendarMonths(newYork(2026, 3, 10), NEW_YORK).of(USER_ID);

        assertThat(Duration.between(november.startsAt(), november.resetsAt()))
                .as("시계를 되돌리는 달은 한 시간 길다")
                .isEqualTo(Duration.ofDays(30).plusHours(1));
        assertThat(Duration.between(march.startsAt(), march.resetsAt()))
                .as("시계를 당기는 달은 한 시간 짧다")
                .isEqualTo(Duration.ofDays(31).minusHours(1));
    }

    /** 달 길이는 달마다 다르고 2월은 해마다 다르다. 경계를 날짜로 잡으면 셋 다 저절로 맞는다. */
    @Test
    void followsTheLengthOfEachCalendarMonth() {
        assertThat(lengthOf(seoul(2026, 2, 10))).as("평년 2월은 28일이다").isEqualTo(Duration.ofDays(28));
        assertThat(lengthOf(seoul(2028, 2, 10))).as("윤년 2월은 29일이다").isEqualTo(Duration.ofDays(29));
        assertThat(lengthOf(seoul(2026, 4, 10))).as("30일인 달은 5월 1일에 닫힌다").isEqualTo(Duration.ofDays(30));
    }

    /** 12월의 다음은 13월이 아니다. 달만 더하는 계산은 여기서 터진다. */
    @Test
    void rollsTheDecemberPeriodOverIntoJanuaryOfTheNextYear() {
        InterpretationQuota december = new InterpretationQuota(jobs, calendarMonths(seoul(2026, 12, 20), SEOUL), 60);
        InterpretationQuota january = new InterpretationQuota(jobs, calendarMonths(seoul(2027, 1, 5), SEOUL), 60);

        assertThat(december.resetsAt(USER_ID)).as("해를 넘겨 1월 1일에 찬다").isEqualTo(seoul(2027, 1, 1));

        charge(seoul(2027, 1, 1).minusNanos(1));
        assertThat(december.used(USER_ID)).as("한 해의 마지막 순간은 12월 몫이다").isEqualTo(1);
        assertThat(january.used(USER_ID)).as("그 한 건은 새해로 넘어오지 않는다").isZero();

        charge(seoul(2027, 1, 1));
        assertThat(january.used(USER_ID)).as("새해 첫 순간부터 1월 몫이다").isEqualTo(1);
    }

    /**
     * <b>사용자가 서쪽으로 이동하면 같은 잡이 두 달에 걸린다.</b> 시간대를 서울에서 뉴욕으로 바꾼
     * 순간, 방금 서울의 9월 몫으로 세어진 잡이 뉴욕의 8월 몫으로도 세어지고 초기화 시각은 한 달
     * 앞으로 당겨진다 — 사용량이 아니라 <b>보는 창</b>이 움직인 것이다.
     *
     * <p>지금은 이것을 막지 않는다. 이 테스트는 그 사실을 아는 채로 두기 위한 것이다. 시간대를 잡에
     * 함께 적어 두는 식으로 고치게 되면 여기가 먼저 깨진다.
     */
    @Test
    void movesJobsBetweenPeriodsWhenTheUserChangesTimezoneMidMonth() {
        // 서울로는 9월 1일 00시 30분, 뉴욕으로는 아직 8월 31일 11시 30분인 순간.
        charge(Instant.parse("2026-08-31T15:30:00Z"));
        Instant now = Instant.parse("2026-08-31T16:00:00Z");
        MovableTimezone timezone = new MovableTimezone(SEOUL);
        InterpretationQuota quota = new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(timezone, Clock.fixed(now, ZoneOffset.UTC)), 60);

        assertThat(quota.used(USER_ID)).as("서울에서는 9월의 첫 건이다").isEqualTo(1);
        assertThat(quota.resetsAt(USER_ID)).isEqualTo(seoul(2026, 10, 1));

        timezone.zone = NEW_YORK;

        assertThat(quota.used(USER_ID)).as("뉴욕에서는 같은 잡이 8월의 건으로 다시 세어진다").isEqualTo(1);
        assertThat(quota.resetsAt(USER_ID)).as("초기화 시각이 한 달 앞으로 당겨진다").isEqualTo(Instant.parse("2026-09-01T04:00:00Z"));
    }

    /** 정시가 아닌 오프셋에서도 경계는 그 지역의 자정이다. "시" 단위로 더해 만들면 45분이 사라진다. */
    @Test
    void keepsTheBoundaryAtLocalMidnightInAZoneWithAFractionalOffset() {
        QuotaPeriod september =
                calendarMonths(Instant.parse("2026-09-15T00:00:00Z"), KATHMANDU).of(USER_ID);

        assertThat(september.startsAt()).isEqualTo(Instant.parse("2026-08-31T18:15:00Z"));
        assertThat(september.resetsAt()).isEqualTo(Instant.parse("2026-09-30T18:15:00Z"));
    }

    /**
     * <b>구간이 달력에 매여 있지 않다.</b> 결제일에 걸린 구간을 넣어도 세는 쪽은 그대로여야 한다 —
     * 달력의 15일은 어떤 달 경계도 아니므로, 여기가 통과한다는 것은 세는 쪽이 달을 전혀 모른다는 뜻이다.
     *
     * <p>닫히는 쪽 가장자리는 지금 지켜지지 않는다 —
     * {@link #doesNotCountAJobChargedAfterThePeriodItBelongsToHasClosed}에 적어 뒀다.
     */
    @Test
    void honoursTheExactEdgesOfAnAnchorThatIgnoresTheCalendar() {
        Instant startsAt = seoul(2026, 9, 15);
        Instant resetsAt = seoul(2026, 10, 15);
        QuotaPeriods billedOnTheFifteenth = userId -> new QuotaPeriod(startsAt, resetsAt);
        InterpretationQuota quota = new InterpretationQuota(jobs, billedOnTheFifteenth, 60);

        charge(startsAt.minusNanos(1));
        assertThat(quota.used(USER_ID)).as("결제 구간이 열리기 직전은 지난 구간이다").isZero();
        assertThat(quota.resetsAt(USER_ID)).as("초기화 시각도 같은 구간에서 나온다").isEqualTo(resetsAt);

        charge(startsAt);
        charge(resetsAt.minusNanos(1));
        assertThat(quota.used(USER_ID)).as("여는 정각부터 닫히기 직전까지가 이번 구간이다").isEqualTo(2);
    }

    private Duration lengthOf(Instant someInstantInTheMonth) {
        QuotaPeriod period = calendarMonths(someInstantInTheMonth, SEOUL).of(USER_ID);
        return Duration.between(period.startsAt(), period.resetsAt());
    }

    private QuotaPeriods calendarMonths(Instant now, ZoneId timezone) {
        return new CalendarMonthQuotaPeriods(userId -> timezone, Clock.fixed(now, ZoneOffset.UTC));
    }

    private void charge(Instant at) {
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

    private static Instant newYork(int year, int month, int day) {
        return LocalDate.of(year, month, day).atStartOfDay(NEW_YORK).toInstant();
    }

    /** 한 달 안에 이사한 사용자. 같은 사용자에게 시간대를 두 번 다르게 답한다. */
    private static final class MovableTimezone implements UserTimezoneResolver {

        private ZoneId zone;

        private MovableTimezone(ZoneId zone) {
            this.zone = zone;
        }

        @Override
        public ZoneId timezoneOf(UUID userId) {
            return zone;
        }
    }
}

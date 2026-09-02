package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;

import lombok.RequiredArgsConstructor;

/**
 * 무료 사용자의 구간 — <b>달력의 달</b>이다. 앵커가 없으므로 모두의 경계가 같다.
 *
 * <p>경계는 <b>사용자의 시간대</b>에서 센다. "이번 달"은 사용자가 보는 달이어야 한다 — 서울에서
 * 10월 1일 아침에 앱을 연 사람에게 아직 9월이라고 말하면 안 된다.
 *
 * <p>구독이 들어오면 이 구현 옆에 결제일에 걸린 구현이 하나 더 생긴다. 그때 주의할 것은 <b>말일</b>
 * 앵커다 — 31일에 결제한 사람의 다음 구간은 2월 31일이 아니라 그 달의 마지막 날이어야 하고,
 * {@code plusMonths}는 그 자르기를 해 주지만 직접 날짜를 조립하면 해 주지 않는다.
 */
@RequiredArgsConstructor
public class CalendarMonthQuotaPeriods implements QuotaPeriods {

    private final UserTimezoneResolver timezones;
    private final Clock clock;

    @Override
    public QuotaPeriod of(UUID userId) {
        ZoneId timezone = timezones.timezoneOf(userId);
        YearMonth thisMonth = YearMonth.now(clock.withZone(timezone));
        return new QuotaPeriod(
                thisMonth.atDay(1).atStartOfDay(timezone).toInstant(),
                thisMonth.plusMonths(1).atDay(1).atStartOfDay(timezone).toInstant());
    }
}

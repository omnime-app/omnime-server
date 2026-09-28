package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 지시문에 적는 일정 한 줄의 <b>때</b> — {@code 2026-09-24 15:00-16:00}, {@code 2026-09-29 all day}. 분석 지시문의 ITEM 줄과 대화의
 * 앞 턴(EARLIER) 줄이 같은 모양을 쓴다 — 모델이 두 모양을 따로 배우지 않게.
 *
 * <p>사용자 시간대로 적는다. 종일은 날짜만(여러 날이면 {@code ..}로 잇는다), 같은 날이면 끝은 시각만, 끝이 없거나 시작보다 늦지
 * 않으면 시작만이다.
 */
public record ItemWhen(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** {@code zone}에서 읽은 때. 시작을 모르면 빈 글이다. */
    public String in(ZoneId zone) {
        if (startAt == null) {
            return "";
        }
        ZonedDateTime start = startAt.atZoneSameInstant(zone);
        if (allDay) {
            ZonedDateTime lastDay =
                    endAt == null ? start : endAt.atZoneSameInstant(zone).minusDays(1);
            return lastDay.toLocalDate().isAfter(start.toLocalDate())
                    ? DAY.format(start) + ".." + DAY.format(lastDay) + " all day"
                    : DAY.format(start) + " all day";
        }
        if (endAt == null || !endAt.isAfter(startAt)) {
            return DAY_TIME.format(start);
        }
        ZonedDateTime end = endAt.atZoneSameInstant(zone);
        return end.toLocalDate().equals(start.toLocalDate())
                ? DAY_TIME.format(start) + "-" + TIME.format(end)
                : DAY_TIME.format(start) + " - " + DAY_TIME.format(end);
    }

    /** 날짜만 — 종일인 할 일의 마감처럼 시각이 뜻이 없을 때. */
    public String dayIn(ZoneId zone) {
        return startAt == null ? "" : DAY.format(startAt.atZoneSameInstant(zone));
    }

    /** 시작 시각 하나 — 할 일의 마감({@code due 2026-10-06 18:00}). */
    public String startIn(ZoneId zone) {
        return startAt == null ? "" : DAY_TIME.format(startAt.atZoneSameInstant(zone));
    }
}

package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Optional;

/**
 * 반복 계열의 회차 하나에 둔 예외 — 이 회차는 없다(지움), 다른 시각에 있다(옮김), 이름·장소가 다르다.
 *
 * <p><b>키는 원래 날짜다</b>({@code date}, 사용자 시간대). 옮겨도 같은 회차이고, 완료 기록과 하위 작업 체크도 이 날짜로
 * 남는다. 계열 행({@code schedules})은 그대로 두고 예외만 따로 든다 — 회차로 펼치는 일은 {@link ScheduleOccurrences}가
 * 예외를 받아 한다.
 *
 * <p>모양은 DB의 CHECK 넷과 같다. 지운 회차는 다른 칸을 갖지 않고, 지우지 않은 예외는 무엇이든 하나는 바꾸며, 시각은
 * 짝으로 온다(시작·종일은 함께, 끝은 시작이 있을 때만, 종일이 아니면 끝이 있고, 끝은 시작보다 앞서지 않는다). 사용자
 * 입력의 검사는 부르는 쪽이 먼저 하고 여기서는 모양이 어긋난 것을 막기만 한다.
 *
 * @param startAt 옮긴 회차의 시작(순간). 비었으면 옮기지 않았다
 * @param endAt 옮긴 회차의 끝. 종일로 옮긴 회차는 저장할 때 채운다
 * @param allDay 옮긴 회차가 종일인가. {@code startAt}과 짝이다
 * @param title 이 회차만의 이름. 비었으면 계열의 것이다
 * @param location 이 회차만의 장소. 비었으면 계열의 것이고, 빈 글이면 "이 회차는 장소 없음"이다
 */
public record OccurrenceOverride(
        LocalDate date,
        boolean cancelled,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String title,
        String location) {

    public OccurrenceOverride {
        if (date == null) {
            throw new IllegalArgumentException("an occurrence override needs its original date");
        }
        if (cancelled && (startAt != null || endAt != null || allDay != null || title != null || location != null)) {
            throw new IllegalArgumentException("a cancelled occurrence carries nothing else");
        }
        if (!cancelled && startAt == null && title == null && location == null) {
            throw new IllegalArgumentException("an occurrence override must change something");
        }
        if ((startAt == null) != (allDay == null)
                || (endAt != null && startAt == null)
                || (startAt != null && !allDay && endAt == null)
                || (endAt != null && endAt.isBefore(startAt))) {
            throw new IllegalArgumentException("a moved occurrence needs a consistent start, end and all-day flag");
        }
    }

    /** 이 회차를 지운다. */
    public static OccurrenceOverride cancelled(LocalDate date) {
        return new OccurrenceOverride(date, true, null, null, null, null, null);
    }

    /** 옮기거나 이름·장소를 바꾼 회차. 바꾼 것이 하나도 없으면 예외가 아니라 빈 값이어야 한다 — {@link #changed}. */
    public static OccurrenceOverride of(
            LocalDate date,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String title,
            String location) {
        return new OccurrenceOverride(date, false, startAt, endAt, allDay, title, location);
    }

    /** 바꾼 것이 있으면 예외 하나, 없으면 빈 값(= 원래대로). */
    public static Optional<OccurrenceOverride> changed(
            LocalDate date,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String title,
            String location) {
        if (startAt == null && title == null && location == null) {
            return Optional.empty();
        }
        return Optional.of(of(date, startAt, endAt, allDay, title, location));
    }

    /**
     * 같은 예외인가 — 시각은 순간으로 견준다. 저장했다 읽은 값은 오프셋이 UTC로 돌아오므로, 레코드의 {@code equals}로 견주면
     * 같은 요청을 두 번 보낸 것도 바뀐 것으로 보인다.
     */
    public boolean sameAs(OccurrenceOverride other) {
        return other != null
                && date.equals(other.date)
                && cancelled == other.cancelled
                && sameInstant(startAt, other.startAt)
                && sameInstant(endAt, other.endAt)
                && Objects.equals(allDay, other.allDay)
                && Objects.equals(title, other.title)
                && Objects.equals(location, other.location);
    }

    /** 두 "있을 수도 없을 수도 있는" 예외가 같은가. 둘 다 없으면 같다. */
    public static boolean same(Optional<OccurrenceOverride> left, Optional<OccurrenceOverride> right) {
        return left.isEmpty()
                ? right.isEmpty()
                : right.isPresent() && left.get().sameAs(right.get());
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }

    /**
     * 같은 날 수만큼 옮긴 예외 — 계열을 날짜째 옮길 때 예외가 따라간다({@link OccurrenceOverrides#reconciled}). 키(원래 날짜)와, 옮긴
     * 회차면 그 시각도 {@code zone}의 벽시계 그대로 옮긴다. 지움·이름·장소는 그대로다.
     */
    public OccurrenceOverride shiftedBy(long days, ZoneId zone) {
        return new OccurrenceOverride(
                date.plusDays(days),
                cancelled,
                shifted(startAt, days, zone),
                shifted(endAt, days, zone),
                allDay,
                title,
                location);
    }

    private static OffsetDateTime shifted(OffsetDateTime at, long days, ZoneId zone) {
        return at == null ? null : at.atZoneSameInstant(zone).plusDays(days).toOffsetDateTime();
    }

    /** 다른 시각으로 옮긴 회차인가. */
    public boolean moved() {
        return startAt != null;
    }

    /** 옮긴 칸을 비운 모양. 이름·장소가 남으면 그것만 든 예외, 아무것도 남지 않으면 빈 값이다. */
    public Optional<OccurrenceOverride> withoutMove() {
        return changed(date, null, null, null, title, location);
    }
}

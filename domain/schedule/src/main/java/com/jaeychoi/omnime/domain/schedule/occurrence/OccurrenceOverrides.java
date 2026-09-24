package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 한 계열의 회차 예외 전부, 원래 날짜 순. 날짜 하나에 예외는 하나다(DB의 기본 키와 같다).
 *
 * <p><b>계열 하나에 {@value #MAX_PER_SERIES}개까지다.</b> 목록 응답이 계열의 예외를 기간과 상관없이 전부 싣기 때문에
 * 상한이 있어야 한다 — 매일 반복을 2년 동안 주말마다 빼도 200개다.
 */
public record OccurrenceOverrides(List<OccurrenceOverride> all) {

    public static final int MAX_PER_SERIES = 500;

    private static final OccurrenceOverrides NONE = new OccurrenceOverrides(List.of());

    public OccurrenceOverrides {
        all = all == null
                ? List.of()
                : all.stream()
                        .sorted(Comparator.comparing(OccurrenceOverride::date))
                        .toList();
        for (int index = 1; index < all.size(); index++) {
            if (all.get(index).date().equals(all.get(index - 1).date())) {
                throw new IllegalArgumentException("one override per occurrence date");
            }
        }
    }

    public static OccurrenceOverrides none() {
        return NONE;
    }

    public static OccurrenceOverrides of(List<OccurrenceOverride> overrides) {
        return overrides == null || overrides.isEmpty() ? NONE : new OccurrenceOverrides(overrides);
    }

    public boolean isEmpty() {
        return all.isEmpty();
    }

    public int size() {
        return all.size();
    }

    public Optional<OccurrenceOverride> on(LocalDate date) {
        return all.stream().filter(override -> override.date().equals(date)).findFirst();
    }

    /** 다른 시각으로 옮긴 회차들. */
    public List<OccurrenceOverride> moved() {
        return all.stream().filter(OccurrenceOverride::moved).toList();
    }

    /**
     * 그 날짜에 예외를 새로 둘 자리가 있는지 본다. 이미 예외가 있는 날짜를 고치는 것은 수가 늘지 않아 언제나 된다.
     */
    public void requireRoomFor(UUID scheduleId, LocalDate date) {
        if (on(date).isEmpty() && all.size() >= MAX_PER_SERIES) {
            throw new TooManyOccurrenceOverridesException(scheduleId);
        }
    }

    /** 그 날짜의 예외를 {@code next}로 바꾼 모양. 빈 값이면 그 날짜의 예외를 없앤다. */
    public OccurrenceOverrides replacing(LocalDate date, Optional<OccurrenceOverride> next) {
        List<OccurrenceOverride> kept = new ArrayList<>(
                all.stream().filter(override -> !override.date().equals(date)).toList());
        next.ifPresent(kept::add);
        return of(kept);
    }

    /** 원래 날짜가 {@code day}이거나 그 뒤인 예외. 계열을 쪼갤 때 새 계열로 옮겨 가는 몫이다. */
    public OccurrenceOverrides onOrAfter(LocalDate day) {
        return of(
                all.stream().filter(override -> !override.date().isBefore(day)).toList());
    }

    /**
     * 계열이 {@code before}에서 {@code after}로 바뀐 뒤 남길 예외. 날은 {@code zone}(사용자 시간대)에서 센다.
     *
     * <ul>
     *   <li>반복을 껐으면 전부 없앤다.
     *   <li>회차를 정하는 칸(시각·길이·종일·시간대·주기·요일·끝·처음 해)이 그대로면 아무것도 바꾸지 않는다 — 옛 앱이 같은
     *       값을 다시 실어 보내는 저장이 예외를 건드리지 않게, 견주기는 순간으로 한다.
     *   <li>바뀌었으면 키 날짜가 새 규칙에서도 회차인 것만 남긴다(나머지는 고아). 지운 회차·옮긴 회차·이름만 바꾼 회차
     *       모두 같은 규칙이다. 옮긴 회차는 사용자가 정한 순간을 지키되, 새 규칙의 원래 회차와 같아졌으면 옮김 칸만 비운다.
     * </ul>
     *
     * <p>고아를 남기지 않는 까닭: 월요일 회의를 수요일로 옮긴 계열에서 "이번 주 것만 화요일로" 해 둔 예외는 키(월요일)가
     * 더는 회차가 아니다. 남기면 규칙에 없는 회차가 떠돌고, 앱과 서버가 그것을 다르게 그리기 쉽다.
     */
    public OccurrenceOverrides reconciled(Schedule before, Schedule after, ZoneId zone) {
        if (all.isEmpty() || sameRule(before, after)) {
            return this;
        }
        if (after.recurrence() == ScheduleRecurrence.NONE) {
            return NONE;
        }
        ScheduleOccurrences rule = ScheduleOccurrences.of(after, zone);
        List<OccurrenceOverride> kept = new ArrayList<>();
        for (OccurrenceOverride override : all) {
            if (!rule.startsOn(override.date())) {
                continue;
            }
            if (override.moved() && rule.sameAsOriginal(override)) {
                override.withoutMove().ifPresent(kept::add);
            } else {
                kept.add(override);
            }
        }
        return of(kept);
    }

    /** 새 규칙에서 사라질 예외 수. 새 앱이 저장 전에 "따로 바꾼 회차 N개가 원래대로 돌아가요"를 보여 줄 수 있다. */
    public int droppedBy(Schedule before, Schedule after, ZoneId zone) {
        OccurrenceOverrides next = reconciled(before, after, zone);
        return (int) all.stream()
                .filter(override -> next.on(override.date()).isEmpty())
                .count();
    }

    /**
     * 회차를 정하는 칸이 같은가. 제목·설명·장소·색·종류·알림·외부 짝은 회차를 정하지 않는다. 며칠째 회차 목록은 반복이
     * 아닌 일정에만 있어 예외와 상관없다.
     */
    public static boolean sameRule(Schedule before, Schedule after) {
        return sameInstant(before.startAt(), after.startAt())
                && sameInstant(before.endAt(), after.endAt())
                && before.allDay() == after.allDay()
                && Objects.equals(before.timezone(), after.timezone())
                && before.recurrence() == after.recurrence()
                && Objects.equals(before.recurrenceWeekdays(), after.recurrenceWeekdays())
                && sameInstant(before.recurrenceEndAt(), after.recurrenceEndAt())
                && Objects.equals(before.anniversarySinceYear(), after.anniversarySinceYear());
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }
}

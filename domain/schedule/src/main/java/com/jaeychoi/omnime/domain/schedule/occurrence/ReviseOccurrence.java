package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 반복 계열의 회차 하나를 바꾼다 — 편집 화면의 "이 일정만"(PUT /v1/schedules/{id}/occurrences/{date}).
 *
 * <p>본문은 <b>그 회차의 모습 전체</b>다. 계열에서 나오는 원래 회차와 견줘 다른 칸만 예외로 남기고, 전부 같으면 예외를
 * 없앤다(= 원래대로). 이미 지운 회차에 오면 되살리며 고친다. 같은 요청을 두 번 보내도 결과가 같다(덮어쓰기).
 *
 * <p>검사 순서: 소유(404) → 읽기 전용(409) → 반복인가(422) → 날짜가 회차인가(404) → 시각 모양(400) → 366일(422) →
 * 제목(400) → 계열당 500개(422). 날은 사용자 시간대로 센다.
 */
@RequiredArgsConstructor
public class ReviseOccurrence {

    private final ScheduleOccurrenceOverrides overrides;

    public OccurrenceState revise(UUID userId, UUID scheduleId, LocalDate date, Change change, ZoneId zone) {
        return OccurrenceState.of(write(userId, scheduleId, date, change, zone), date, zone);
    }

    /** {@link #revise}와 같고 쓴 결과 그대로를 돌려준다 — 쓰기 전 예외까지 있어 모임 일정의 다시 묻기가 앞뒤를 견준다. */
    public ScheduleOccurrenceOverrides.Written write(
            UUID userId, UUID scheduleId, LocalDate date, Change change, ZoneId zone) {
        return overrides
                .write(scheduleId, userId, date, (schedule, current) -> {
                    ScheduleOccurrences occurrences =
                            ScheduleOccurrences.of(schedule, zone, current).requireEditable(date);
                    String location = change.keepLocation()
                            ? current.on(date).map(OccurrenceOverride::location).orElse(null)
                            : change.location();
                    Optional<OccurrenceOverride> next = occurrences.revision(
                            date, change.startAt(), change.endAt(), change.allDay(), change.title(), location);
                    next.ifPresent(override -> {
                        occurrences.requireWithinReach(override);
                        current.requireRoomFor(scheduleId, date);
                    });
                    return next;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /**
     * 그 회차의 모습. {@code startAt}이 비면 시각은 그대로, {@code allDay}가 비면 계열의 것, {@code title}·{@code location}이
     * 비면 계열의 것이다. {@code location}이 빈 글이면 "이 회차는 장소 없음"이다. {@code keepLocation}이면 {@code location}은
     * 보지 않고 이 회차의 지금 장소를 둔다.
     */
    public record Change(
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String title,
            String location,
            boolean keepLocation) {

        public Change(OffsetDateTime startAt, OffsetDateTime endAt, Boolean allDay, String title, String location) {
            this(startAt, endAt, allDay, title, location, false);
        }

        /**
         * 장소는 이 회차의 지금 것 그대로 — 장소를 가린 사람의 수정이다. 그 사람의 앱은 이 회차의 장소를 모르므로 비워 보내는데,
         * 비움은 "계열의 것"이라 소유자가 이 회차에만 적은 장소가 지워진다.
         */
        public Change keepingLocation() {
            return new Change(startAt, endAt, allDay, title, null, true);
        }
    }
}

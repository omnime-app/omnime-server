package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * 대상을 찾을 때 그 일정의 시각. 제안이 인박스에서 기다리는 동안 사용자가 그 일정을 옮겼을 수 있다 — "3시 회의
 * 4시로"를 수락하기 전에 이미 4시로 옮겼다면 수락은 아무것도 바꾸지 않거나, "하루 미뤄"는 또 하루를 더한다.
 * 수락할 때 지금 값과 견줘 달라졌으면 한 번 묻는다.
 *
 * <p>시각만 남긴다. 제목·장소가 바뀐 것은 이 제안이 가리키는 일정이 여전히 그것인지와 상관이 없다.
 *
 * <p><b>반복 계열이면 가리킨 회차도 남긴다</b>({@code occurrence*}). 회차는 읽을 때마다 "지금"으로 다시 계산하면 일요일에
 * 받은 "회의 취소"를 화요일에 수락할 때 다음 주 회차를 가리키게 된다 — "이번 회차만" 반영은 찾을 때 고정한 이 날짜를 쓴다.
 * 이 칸이 생기기 전의 제안이나 반복이 아닌 대상은 비어 있다.
 *
 * @param occurrenceDate 가리킨 회차의 원래 날짜(사용자 시간대)
 * @param occurrenceStartAt 그 회차의 시작(회차 예외 반영)
 * @param occurrenceEndAt 그 회차의 끝
 * @param occurrenceAllDay 그 회차가 종일인가
 */
public record TargetSnapshot(
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        LocalDate occurrenceDate,
        OffsetDateTime occurrenceStartAt,
        OffsetDateTime occurrenceEndAt,
        Boolean occurrenceAllDay) {

    /** 회차를 고정하지 않은 대상(반복이 아니거나 이 칸이 생기기 전). */
    public TargetSnapshot(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        this(startAt, endAt, allDay, null, null, null, null);
    }

    /** 계열의 시각을 순간으로 견준다. 같은 시각이 다른 오프셋으로 읽혀 온 것은 바뀐 것이 아니다. */
    public boolean sameAs(TargetSnapshot other) {
        return other != null
                && allDay == other.allDay
                && sameInstant(startAt, other.startAt)
                && sameInstant(endAt, other.endAt);
    }

    /** 찾을 때 고정한 회차의 원래 날짜. */
    public Optional<LocalDate> pinnedOccurrence() {
        return Optional.ofNullable(occurrenceDate);
    }

    /** 고정한 회차의 시각만 떼어 낸 모양. 회차 단위로 "그사이 바뀌었나"를 견줄 때 쓴다. */
    public Optional<TargetSnapshot> occurrence() {
        return occurrenceDate == null || occurrenceStartAt == null
                ? Optional.empty()
                : Optional.of(
                        new TargetSnapshot(occurrenceStartAt, occurrenceEndAt, Boolean.TRUE.equals(occurrenceAllDay)));
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }
}

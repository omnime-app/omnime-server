package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.OffsetDateTime;

/**
 * 대상을 찾을 때 그 일정의 시각. 제안이 인박스에서 기다리는 동안 사용자가 그 일정을 옮겼을 수 있다 — "3시 회의
 * 4시로"를 수락하기 전에 이미 4시로 옮겼다면 수락은 아무것도 바꾸지 않거나, "하루 미뤄"는 또 하루를 더한다.
 * 수락할 때 지금 값과 견줘 달라졌으면 한 번 묻는다.
 *
 * <p>시각만 남긴다. 제목·장소가 바뀐 것은 이 제안이 가리키는 일정이 여전히 그것인지와 상관이 없다.
 */
public record TargetSnapshot(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {

    /** 순간으로 견준다. 같은 시각이 다른 오프셋으로 읽혀 온 것은 바뀐 것이 아니다. */
    public boolean sameAs(TargetSnapshot other) {
        return other != null
                && allDay == other.allDay
                && sameInstant(startAt, other.startAt)
                && sameInstant(endAt, other.endAt);
    }

    private static boolean sameInstant(OffsetDateTime left, OffsetDateTime right) {
        return left == null ? right == null : right != null && left.isEqual(right);
    }
}

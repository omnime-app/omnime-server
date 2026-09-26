package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Duration;
import java.util.List;

/**
 * 한 소유자에게 허락된 공유의 상한. 요금제가 정하지만 이 도메인은 요금제를 모른다 — {@code app:api}가 요금제에서 꺼내 넘긴다.
 * 받는 사람의 요금제는 보지 않는다.
 *
 * @param sharedSchedules 동시에 공유 중일 수 있는 일정 수(함께하는 사람이나 켜진 링크가 있는 일정)
 * @param membersPerSchedule 일정 하나에 함께할 수 있는 사람 수(소유자 제외)
 * @param shareDurations 공유(QR·링크)를 만들 때 고를 수 있는 기간. 첫 값이 기본이다
 * @param activeSharePerSchedule 일정 하나에 동시에 켜 둘 수 있는 공유(QR·링크) 수
 */
public record SharingAllowance(
        int sharedSchedules, int membersPerSchedule, List<Duration> shareDurations, int activeSharePerSchedule) {

    public SharingAllowance {
        shareDurations = List.copyOf(shareDurations);
        if (shareDurations.isEmpty()) {
            throw new IllegalArgumentException("at least one link duration is required");
        }
    }

    public Duration defaultDuration() {
        return shareDurations.getFirst();
    }
}

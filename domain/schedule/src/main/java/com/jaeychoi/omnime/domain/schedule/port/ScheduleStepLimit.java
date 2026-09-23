package com.jaeychoi.omnime.domain.schedule.port;

import java.util.UUID;

/**
 * 한 일정이 담을 수 있는 하위 작업 수. 요금제마다 다를 수 있다.
 *
 * <p>요금제를 도메인이 알면 안 되므로 포트로 둔다. 무엇이 이 수를 정하는지는 {@code app:api}가 맡는다 —
 * 카테고리 수({@code CategoryLimit})와 같은 꼴이다.
 */
public interface ScheduleStepLimit {

    int maxStepsFor(UUID userId);
}

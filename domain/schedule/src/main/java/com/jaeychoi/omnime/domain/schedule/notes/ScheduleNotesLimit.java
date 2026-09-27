package com.jaeychoi.omnime.domain.schedule.notes;

import java.util.UUID;

/**
 * 한 소유자의 일정 메모에 적을 수 있는 글자 수. 요금제마다 다를 수 있다.
 *
 * <p>요금제를 도메인이 알면 안 되므로 포트로 둔다. 하위 작업 수({@code ScheduleStepLimit})와 같은 꼴이다.
 */
public interface ScheduleNotesLimit {

    int maxNotesFor(UUID ownerId);
}

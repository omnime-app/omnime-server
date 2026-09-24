package com.jaeychoi.omnime.domain.schedule.step;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 반복 일정의 하위 작업 체크 — (단계, 회차의 원래 날짜)마다 하나. 목록(제목·순서)은 계열이 함께 쓰고({@link ScheduleSteps}),
 * 체크만 회차마다 다르다. 반복하지 않는 일정은 쓰지 않는다 — 그쪽은 단계의 {@code doneAt} 그대로다.
 *
 * <p>단계가 그 일정의 것인지는 부르는 쪽이 {@link ScheduleSteps#of}로 먼저 확인한다.
 */
public interface ScheduleStepChecks {

    /** 그 회차에 체크한 단계와 체크한 때. */
    Map<UUID, OffsetDateTime> on(UUID scheduleId, LocalDate occurrenceDate);

    /** 여러 계열·회차의 체크 수를 한 번에. 키가 없으면 0이다. 달력 한 화면이 N+1이 되지 않게. */
    Map<UUID, Map<LocalDate, Integer>> counts(Map<UUID, Set<LocalDate>> occurrences);

    /** 이미 있으면 그대로다 — 체크한 때를 지금으로 덮으면 언제 했는지가 사라진다. */
    void check(UUID scheduleId, UUID stepId, LocalDate occurrenceDate, Instant at);

    /** 없어도 실패가 아니다. */
    void uncheck(UUID scheduleId, UUID stepId, LocalDate occurrenceDate);
}

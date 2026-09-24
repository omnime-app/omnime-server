package com.jaeychoi.omnime.domain.schedule.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 일정의 <b>회차별</b> 완료 기록.
 *
 * <p><b>일정 행에 칸 하나로 둘 수 없다.</b> 반복은 규칙 하나로 저장하고 회차로 펼치지 않으므로(
 * {@code Schedule} 주석), 매일 반복하는 일정에 {@code completed} 한 칸을 두면 오늘 체크한 순간 지난
 * 회차와 앞으로의 회차가 <b>모두</b> 완료로 보인다.
 *
 * <p>반복하지 않는 일정도 같은 표를 쓴다 — 회차가 하나뿐인 것으로 본다. 표를 둘로 나누면 "완료"를
 * 읽는 길이 둘이 되고, 그 둘은 언젠가 어긋난다.
 *
 * <p>어느 날인지는 <b>그 일정의 시간대</b>로 정한다. 체크는 "그날 했나"이지 "몇 시에 했나"가 아니다.
 */
public interface ScheduleCompletions {

    /** 이미 있으면 아무 일도 하지 않는다. 체크는 손가락이 두 번 닿기 쉬운 자리다. */
    void complete(UUID scheduleId, LocalDate occurredOn, Instant completedAt);

    /** 없어도 실패가 아니다. 원하던 상태가 이미 되어 있다. */
    void uncomplete(UUID scheduleId, LocalDate occurredOn);

    /**
     * 여러 일정의 완료 날짜를 <b>한 번에</b> 가져온다. 달력 한 화면에 서른 건이면 따로 묻는 요청이
     * 서른 번 는다.
     */
    Map<UUID, List<LocalDate>> datesIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to);

    /** 한 일정의 최근 완료 날짜. 연속 일수와 최근 점 그림이 쓰는 구간이다. */
    List<LocalDate> datesSince(UUID scheduleId, LocalDate from);

    /** 한 일정을 지금까지 몇 번 해냈는지. 끝난 챌린지의 성적이 이 값을 쓴다. */
    long countFor(UUID scheduleId);

    /**
     * 주어진 일정 중 완료 기록이 <b>하나라도</b> 있는 것. 한 번에 읽는다 — 대상 후보 스무 건을 하나씩 물으면 해석
     * 한 번이 N+1이 된다. 회차가 하나뿐인 할 일에서는 이것이 곧 "해냈다"이다.
     */
    Set<UUID> completedAmong(Collection<UUID> scheduleIds);
}

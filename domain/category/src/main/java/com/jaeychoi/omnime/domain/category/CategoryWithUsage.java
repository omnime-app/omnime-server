package com.jaeychoi.omnime.domain.category;

/**
 * 카테고리와 그것을 쓰는 일정 수.
 *
 * <p>둘을 따로 돌려주면 화면이 짝을 맞춰야 하고, 그 짝 맞추기가 목록 정렬과 어긋나는 날이 온다.
 *
 * @param scheduleCount 이 카테고리를 쓰는 살아 있는 일정 수. 0이면 지워도 잃을 것이 없다는 뜻이다
 */
public record CategoryWithUsage(ScheduleCategory category, long scheduleCount) {}

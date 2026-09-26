package com.jaeychoi.omnime.domain.schedule.sharing;

/**
 * 목록 한 줄에 붙는 공유 표시. 공유하지 않는 일정에는 없다.
 *
 * @param role 보는 사람의 자리
 * @param memberCount 함께하는 사람 수(소유자 제외)
 */
public record SharingBadge(ScheduleRole role, int memberCount) {}

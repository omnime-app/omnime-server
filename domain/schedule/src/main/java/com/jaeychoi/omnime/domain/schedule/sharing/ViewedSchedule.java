package com.jaeychoi.omnime.domain.schedule.sharing;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 한 사람이 보는 일정. {@code schedule}의 카테고리·알림은 <b>그 사람의 것</b>으로 갈아 끼워져 있다.
 *
 * @param memberCount 함께하는 사람 수(소유자 제외). 0이면 공유하지 않는 일정이다
 * @param lastEdit 함께 보는 값의 마지막 수정. 공유하지 않거나 만든 뒤 바뀐 적 없으면 비어 있다
 * @param version 일정 행의 버전 — 앱이 수정할 때 실어 보내 그 사이 바뀐 것을 가른다
 */
public record ViewedSchedule(
        Schedule schedule, ScheduleAccess access, int memberCount, LastEdit lastEdit, Long version) {

    public boolean isShared() {
        return memberCount > 0 || !access.isOwner();
    }
}

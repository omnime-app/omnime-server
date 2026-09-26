package com.jaeychoi.omnime.domain.schedule.sharing;

/**
 * 일정 하나에 대한 한 사람의 자리. 소유자는 일정을 만든 사람 하나뿐이고({@code schedules.user_id}), 나머지는 링크로
 * 들어온 사람이다.
 */
public enum ScheduleRole {
    OWNER,
    /** 내용을 바꿀 수 있다. 일정을 지우거나 사람·링크를 관리하지는 못한다. */
    EDITOR,
    /** 볼 수만 있다. 자기 카테고리·알림과 나가기는 할 수 있다. */
    VIEWER;

    public boolean canEdit() {
        return this != VIEWER;
    }

    public boolean isOwner() {
        return this == OWNER;
    }
}

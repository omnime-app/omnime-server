package com.jaeychoi.omnime.domain.schedule.sharing;

/**
 * 일정 하나에 대한 한 사람의 자리. 소유자는 일정을 만든 사람 하나뿐이고({@code schedules.user_id}), 나머지는 링크로
 * 들어온 사람이다.
 */
public enum ScheduleRole {
    OWNER,
    /** 내용을 바꿀 수 있다. 일정을 지우거나 사람·링크를 관리하지는 못한다. */
    EDITOR,
    /**
     * 체크만 할 수 있다 — 완료와 하위 작업 체크. 제목·시각·장소·메모·반복·하위 작업 목록은 바꾸지 못한다. 할 일·챌린지를
     * 함께할 때 편집을 주기엔 무섭고 보기만은 모자란 자리다. 자기 카테고리·알림과 나가기는 할 수 있다.
     */
    CHECKER,
    /** 볼 수만 있다. 자기 카테고리·알림과 나가기는 할 수 있다. */
    VIEWER;

    public boolean canEdit() {
        return this == OWNER || this == EDITOR;
    }

    /** 완료·하위 작업 체크. 편집할 수 있는 자리는 체크도 할 수 있다. */
    public boolean canCheck() {
        return this != VIEWER;
    }

    public boolean isOwner() {
        return this == OWNER;
    }
}

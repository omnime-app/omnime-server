package com.jaeychoi.omnime.domain.schedule.history;

/** 수정 기록 한 줄의 종류. */
public enum ScheduleEditKind {
    /** 만들었다. 바뀐 칸이 없다. 이 기능이 나간 뒤에 만든 일정에만 있다. */
    CREATED,
    /** 함께 보는 값을 바꿨다. 바뀐 칸이 하나 이상이다. */
    EDITED,
    /**
     * 수정 기록이 생기기 전에 만든 일정의 "마지막 수정" — 기록이 한 줄도 없을 때 조회가 지어서 하나 낸다. 저장하지 않는다. 무엇을 바꿨는지는
     * 모른다(바뀐 칸이 비어 있다).
     */
    LAST_EDIT
}

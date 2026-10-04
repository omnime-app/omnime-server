package com.jaeychoi.omnime.domain.schedule.team;

/** 모임 일정을 누구에게 보냈나. */
public enum TeamAudience {
    /** 멤버 모두. 뒤에 들어온 멤버도 신청할 수 있게 늘 신청을 받는다. */
    ALL,
    /** 고른 멤버. 신청 받기는 만든 사람이 고른다. */
    SELECTED
}

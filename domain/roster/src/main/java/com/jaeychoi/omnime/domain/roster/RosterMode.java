package com.jaeychoi.omnime.domain.roster;

/** 배정 방식. */
public enum RosterMode {
    /** 모임장이 표에 직접 칠한다. */
    DIRECT,
    /** 멤버에게 신청을 받아 계산한다. 아직 저장만 되고 흐름은 없다. */
    REQUESTS
}

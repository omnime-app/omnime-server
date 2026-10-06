package com.jaeychoi.omnime.domain.schedule.timepoll.model;

/** 어떻게 물어본 사람이 됐나. */
public enum TimePollJoinedVia {
    /** 만든 사람. */
    CREATED,
    /** 만들 때 물어봤다. */
    ASKED,
    /** 고른 멤버 투표에 참여를 신청해 들어왔다. */
    APPLIED,
    /** 멤버 모두 투표 중에 모임에 들어왔다. */
    JOINED_TEAM
}

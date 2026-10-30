package com.jaeychoi.omnime.domain.roster;

/** 근무할 멤버가 언제 들어왔나. 나중에 들어온 멤버는 신청을 하지 않은 것으로 본다. */
public enum MemberJoin {
    /** 만들 때(초안)부터. */
    START,
    /** 다듬기 이후에 더했다. */
    ADDED_LATER
}

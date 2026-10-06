package com.jaeychoi.omnime.domain.team.invite;

/** 그 회차 초대로는 들어올 수 없게 된 까닭. */
public enum InviteDenialReason {
    /** 모임장이 내보냈다. */
    KICKED,
    /** 모임장이 가입 신청을 거절했다. */
    DECLINED
}

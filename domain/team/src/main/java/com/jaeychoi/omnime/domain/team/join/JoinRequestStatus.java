package com.jaeychoi.omnime.domain.team.join;

public enum JoinRequestStatus {
    /** 모임장이 정하기를 기다린다. 신청한 사람의 모임 수에 든다(모임이 진행 중일 때). */
    PENDING,
    ACCEPTED,
    /** 모임장이 거절했거나, 모임이 끝나거나 삭제 대기가 되어 닫혔다. */
    DECLINED,
    /** 신청한 사람이 취소했다. 다시 신청할 수 있다. */
    CANCELED
}

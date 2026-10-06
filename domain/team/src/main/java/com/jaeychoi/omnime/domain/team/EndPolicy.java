package com.jaeychoi.omnime.domain.team;

/** 끝나는 날이 되면 모임을 어떻게 하나. */
public enum EndPolicy {
    /** 끝남(보기만)으로 둔다. */
    ARCHIVE,
    /** 삭제 대기로 보낸다. */
    DELETE
}

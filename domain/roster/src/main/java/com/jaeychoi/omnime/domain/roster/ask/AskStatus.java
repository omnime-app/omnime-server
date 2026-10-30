package com.jaeychoi.omnime.domain.roster.ask;

/** 물어보기 하나의 상태. 대기에서 한 번만 바뀐다. */
public enum AskStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    /** 답하기 전에 물을 까닭이 사라졌다 — 그 사람이 근무표에서 빠졌거나 근무표가 다듬기 밖이다. */
    CANCELLED
}

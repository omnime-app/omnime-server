package com.jaeychoi.omnime.domain.roster;

/** 배정 한 칸을 누가 정했나. "다시 짜기"의 "직접 고친 칸 남기기"가 {@link #MANUAL}을 고정한다. */
public enum AssignmentOrigin {
    MANUAL,
    SOLVER
}

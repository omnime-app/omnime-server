package com.jaeychoi.omnime.domain.admin.screentime;

/** 한 번 사용 길이의 한 칸. {@code lowerBoundSeconds} 이상, 다음 칸의 경계 미만인 사용 수다. 마지막 칸은 위가 열려 있다. */
public record SessionLengthBucket(int lowerBoundSeconds, long sessions) {}

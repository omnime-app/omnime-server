package com.jaeychoi.omnime.domain.schedule.course;

/**
 * 코스의 한도. 설정(`schedule.course.*`)에서 온다. 요금제로 가르지 않는다 — 가를 때가 오면 개수만 포트로 옮긴다.
 *
 * <p><b>늘리는 쪽만 막는다.</b> 한도가 내려가도 이미 적어 둔 것을 자르지 않는다 — 넘친 여정에서도 줄 고치기·지우기는 된다.
 */
public record CourseStopLimits(int maxStops, int maxTitleLength, int maxLocationLength, int maxMemoLength) {}

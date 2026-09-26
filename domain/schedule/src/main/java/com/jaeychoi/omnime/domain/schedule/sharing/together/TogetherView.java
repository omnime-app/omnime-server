package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.util.List;

/**
 * 함께하는 챌린지 한 건을 보는 사람의 모습.
 *
 * @param participants 지금 체크할 수 있는 사람 수(공유한 사람 포함). 체크가 하나도 없는 회차(오늘 등)의 분모다
 * @param days 체크가 하나라도 있는 회차만, 날짜 순
 */
public record TogetherView(int participants, List<TogetherDay> days) {}

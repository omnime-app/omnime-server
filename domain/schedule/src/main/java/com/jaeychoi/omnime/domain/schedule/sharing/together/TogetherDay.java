package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.LocalDate;

/**
 * 함께하는 챌린지의 한 회차 — 그 회차에 셀 사람 중 체크한 사람 수와 셀 사람 수. {@code checked == of}면 완료다.
 *
 * @param mine 보는 사람이 체크했는가
 */
public record TogetherDay(LocalDate date, int checked, int of, boolean mine) {}

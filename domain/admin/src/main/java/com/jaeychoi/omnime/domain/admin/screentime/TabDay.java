package com.jaeychoi.omnime.domain.admin.screentime;

import java.time.LocalDate;

/** UTC 하루에 한 자리에 머문 초. 탭은 체류가 기록된 날(떠난 날), AI는 연 날로 묶는다. */
public record TabDay(LocalDate day, String tab, long seconds) {}

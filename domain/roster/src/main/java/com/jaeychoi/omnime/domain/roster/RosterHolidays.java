package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.Set;

/** 공휴일 — 필요 인원의 공휴일 인원(평일·주말·없음)을 고르는 데 쓴다. 공휴일 모듈을 {@code app:api}가 잇는다. */
public interface RosterHolidays {

    /** {@code from}~{@code to}(둘 다 포함) 사이의 공휴일. */
    Set<LocalDate> between(LocalDate from, LocalDate to);
}

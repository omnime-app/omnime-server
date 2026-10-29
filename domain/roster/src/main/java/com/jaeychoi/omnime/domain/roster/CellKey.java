package com.jaeychoi.omnime.domain.roster;

import java.time.LocalDate;
import java.util.UUID;

/** 배정 한 칸을 가리키는 열쇠 — 한 사람은 한 날 한 근무에 한 번만 있다. */
public record CellKey(UUID userId, LocalDate date, String shiftId) {}

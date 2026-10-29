package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;

/** 부족 경고 — "목 마감 캐셔 0명 — 1명 필요". 비워 두고 닫으면 경고는 그대로 남는다(따로 허용하는 길이 없다). */
public record Shortage(LocalDate date, String shiftId, String positionId, int required, int assigned) {}

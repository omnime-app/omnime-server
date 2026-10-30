package com.jaeychoi.omnime.domain.roster.check;

/** 필요 인원의 한 칸 — 근무 시간대 × 포지션. 포지션 없는 근무 규칙이면 포지션이 비어 있다. */
public record Slot(String shiftId, String positionId) {}

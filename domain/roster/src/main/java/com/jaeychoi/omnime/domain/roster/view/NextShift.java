package com.jaeychoi.omnime.domain.roster.view;

import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 내 다음 근무 — 아직 끝나지 않은 내 근무 중 가장 이른 것.
 *
 * @param ongoing 지금 근무 중이다("지금 근무 중 · 15:00까지")
 */
public record NextShift(
        RosterAssignment cell, ShiftType shift, OffsetDateTime startAt, OffsetDateTime endAt, boolean ongoing) {}

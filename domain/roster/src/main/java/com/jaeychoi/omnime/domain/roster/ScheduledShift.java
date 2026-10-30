package com.jaeychoi.omnime.domain.roster;

import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무 일정 하나가 가리키는 근무 — 어느 근무표(이름)의 어느 근무 시간대·포지션인가.
 *
 * @param rosterTitle 근무표 이름(풀어 둔 글)
 * @param position 포지션 없는 근무 규칙이면 비어 있다
 */
public record ScheduledShift(UUID scheduleId, UUID rosterId, String rosterTitle, ShiftType shift, Position position) {}

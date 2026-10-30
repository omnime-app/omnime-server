package com.jaeychoi.omnime.domain.roster.publish;

import java.util.UUID;

/**
 * 근무할 멤버가 모임을 떠나 근무표에 빈 근무가 생겼다 — 모임장에게 한 번 알린다("카페팀 12월 근무표: 민지님이 모임을 나가 빈 근무 3개가
 * 생겼어요."). 열쇠는 {@code team:roster:{근무표}:left:{사람}}이다.
 *
 * @param emptiedShifts 비워진 앞으로 근무 수(다듬기 기준)
 */
public record RosterMemberLeft(UUID rosterId, UUID teamId, String title, UUID userId, int emptiedShifts) {}

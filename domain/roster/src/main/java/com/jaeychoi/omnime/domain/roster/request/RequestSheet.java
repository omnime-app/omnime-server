package com.jaeychoi.omnime.domain.roster.request;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 멤버의 신청 화면(화면 3절) — 근무표, 낼 수 있는 수, 내 신청.
 *
 * @param open 지금 보낼 수 있다 — 신청 받는 중이고 마감 전이다
 */
public record RequestSheet(Roster roster, RequestLimits limits, MemberRequest request, boolean open) {}

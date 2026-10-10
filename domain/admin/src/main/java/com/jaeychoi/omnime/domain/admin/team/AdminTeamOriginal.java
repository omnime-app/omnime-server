package com.jaeychoi.omnime.domain.admin.team;

import java.util.UUID;

/** 모임의 원문 — 운영자가 "원문 보기"를 눌렀을 때만 연다(감사 로그 VIEW_TEAM_ORIGINAL). */
public record AdminTeamOriginal(UUID id, String name, String description) {}

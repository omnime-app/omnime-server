package com.jaeychoi.omnime.domain.roster;

/** 근무표 목록 한 줄. */
public record RosterSummary(Roster roster, int memberCount) {}

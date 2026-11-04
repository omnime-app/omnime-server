package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;
import java.util.UUID;

/** 근무할 멤버 한 사람의 입력 — 회원 번호, 할 수 있는 포지션과 개인 한 주 최대. */
public record MemberInput(UUID userId, List<String> positionIds, Integer weeklyMaxDays) {}

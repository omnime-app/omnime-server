package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;

/**
 * 임시 멤버 한 사람의 입력 — 이름(1~20자, 근무표 안에서 유일), 할 수 있는 포지션과 개인 한 주 최대. 회원 멤버의 {@link MemberInput}과 같은
 * 검사를 지난다.
 */
public record GuestInput(String name, List<String> positionIds, Integer weeklyMaxDays) {}

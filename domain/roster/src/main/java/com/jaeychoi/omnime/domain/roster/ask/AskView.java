package com.jaeychoi.omnime.domain.roster.ask;

import com.jaeychoi.omnime.domain.roster.Roster;

/** 물어본 멤버가 보는 물어보기 하나와 그 근무표(근무 시간대·포지션 이름을 그 근무표의 규칙으로 읽는다). */
public record AskView(RosterAsk ask, Roster roster) {}

package com.jaeychoi.omnime.domain.schedule.team.list;

import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/** 모임의 다음 회차와 그 일정의 성격. 회차는 예외를 따른 모습이다(옮긴 시각·바꾼 이름). */
public record NextTeamOccurrence(ScheduleOccurrence occurrence, TeamCategoryType categoryType) {}

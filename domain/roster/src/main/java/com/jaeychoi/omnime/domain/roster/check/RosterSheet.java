package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

/**
 * {@link RosterRules}가 보는 것 전부 — 기간, 규칙, 근무할 멤버, 특정 날 인원, 배정, 그 기간의 공휴일. 저장소를 모른다.
 *
 * <p>지금은 이번 근무표 안만 본다. 앞뒤 게시된 근무표를 이어 세는 것(근무표 경계)은 게시가 생긴 뒤에 더한다.
 */
public record RosterSheet(
        LocalDate start,
        LocalDate end,
        RuleBook rules,
        List<RosterMember> members,
        List<DayDemand> dayDemands,
        List<RosterAssignment> assignments,
        Set<LocalDate> holidays) {

    public RosterSheet {
        members = List.copyOf(members);
        dayDemands = List.copyOf(dayDemands);
        assignments = List.copyOf(assignments);
        holidays = Set.copyOf(holidays);
    }

    public static RosterSheet of(RosterSnapshot snapshot, Set<LocalDate> holidays) {
        return new RosterSheet(
                snapshot.roster().startDate(),
                snapshot.roster().endDate(),
                snapshot.roster().rules(),
                snapshot.members(),
                snapshot.dayDemands(),
                snapshot.assignments(),
                holidays);
    }

    public RosterSheet withAssignments(List<RosterAssignment> cells) {
        return new RosterSheet(start, end, rules, members, dayDemands, cells, holidays);
    }
}

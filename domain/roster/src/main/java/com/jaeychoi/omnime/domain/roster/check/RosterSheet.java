package com.jaeychoi.omnime.domain.roster.check;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

/**
 * {@link RosterRules}가 보는 것 전부 — 기간, 규칙, 근무할 멤버, 특정 날 인원, 배정, 그 기간의 공휴일. 저장소를 모른다.
 *
 * <p><b>근무표 경계</b>: 같은 모임의 게시된 다른 근무표에서 같은 사람이 한 근무({@link #neighbours})를 함께 세어 연속·휴식·한 주·한 달
 * 야간 조건을 앞뒤로 잇는다. 어김은 이번 근무표의 칸이 든 것만 알린다.
 *
 * <p><b>신청</b>({@link #requests}): "안 돼요"는 반드시(그날 칸은 경고, 칸 후보는 넣을 수 없음), 휴무 희망·원해요는 되도록(합계의 신청 반영,
 * 칸 후보의 까닭)이다.
 *
 * <p>근무할 멤버는 지금 근무하는 사람뿐이다 — 모임을 떠나 "탈퇴한 멤버"로 남은 줄은 조건·후보·사전 점검에 들지 않고, 그 지난 칸은 필요
 * 인원에만 센다.
 */
public record RosterSheet(
        LocalDate start,
        LocalDate end,
        RuleBook rules,
        List<RosterMember> members,
        List<DayDemand> dayDemands,
        List<RosterAssignment> assignments,
        Set<LocalDate> holidays,
        PublishedNeighbours neighbours,
        SubmittedRequests requests) {

    public RosterSheet {
        members = List.copyOf(members);
        dayDemands = List.copyOf(dayDemands);
        assignments = List.copyOf(assignments);
        holidays = Set.copyOf(holidays);
        neighbours = neighbours == null ? PublishedNeighbours.NONE : neighbours;
        requests = requests == null ? SubmittedRequests.NONE : requests;
    }

    /** 신청 없이. */
    public RosterSheet(
            LocalDate start,
            LocalDate end,
            RuleBook rules,
            List<RosterMember> members,
            List<DayDemand> dayDemands,
            List<RosterAssignment> assignments,
            Set<LocalDate> holidays,
            PublishedNeighbours neighbours) {
        this(start, end, rules, members, dayDemands, assignments, holidays, neighbours, SubmittedRequests.NONE);
    }

    /** 경계 없이 — 이번 근무표만. */
    public RosterSheet(
            LocalDate start,
            LocalDate end,
            RuleBook rules,
            List<RosterMember> members,
            List<DayDemand> dayDemands,
            List<RosterAssignment> assignments,
            Set<LocalDate> holidays) {
        this(start, end, rules, members, dayDemands, assignments, holidays, PublishedNeighbours.NONE);
    }

    public static RosterSheet of(RosterSnapshot snapshot, Set<LocalDate> holidays) {
        return of(snapshot, holidays, PublishedNeighbours.NONE);
    }

    public static RosterSheet of(RosterSnapshot snapshot, Set<LocalDate> holidays, PublishedNeighbours neighbours) {
        return of(snapshot, holidays, neighbours, SubmittedRequests.NONE);
    }

    public static RosterSheet of(
            RosterSnapshot snapshot,
            Set<LocalDate> holidays,
            PublishedNeighbours neighbours,
            SubmittedRequests requests) {
        return new RosterSheet(
                snapshot.roster().startDate(),
                snapshot.roster().endDate(),
                snapshot.roster().rules(),
                snapshot.members().stream().filter(member -> !member.left()).toList(),
                snapshot.dayDemands(),
                snapshot.assignments(),
                holidays,
                neighbours,
                requests);
    }

    /**
     * 근무표 경계로 읽을 둘레 — 연속·휴식을 잇는 앞뒤 7일, 한 달 야간을 세는 그 달 전체, 한 주를 세는 월~일 전체를 모두 덮는다.
     */
    public static LocalDate[] neighbourWindow(LocalDate start, LocalDate end) {
        LocalDate from = start.minusDays(7);
        LocalDate monthStart = start.withDayOfMonth(1);
        LocalDate to = end.plusDays(7);
        LocalDate monthEnd = end.withDayOfMonth(end.lengthOfMonth());
        return new LocalDate[] {monthStart.isBefore(from) ? monthStart : from, monthEnd.isAfter(to) ? monthEnd : to};
    }

    public RosterSheet withAssignments(List<RosterAssignment> cells) {
        return new RosterSheet(start, end, rules, members, dayDemands, cells, holidays, neighbours, requests);
    }
}

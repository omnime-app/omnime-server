package com.jaeychoi.omnime.domain.schedule.team;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;

/**
 * 일정 응답의 모임 표시({@link TeamBadge}). 목록 하나에 조회가 많아야 셋이다 — 모임 칸(일정 id로 한 번), 모임 이름·색(모임마다),
 * 내 응답 줄(일정 id로 한 번), 근무가 있으면 근무 표시(일정 id로 한 번). 모임 일정이 없는 목록은 첫 조회 하나로 끝난다.
 */
public class TeamScheduleBadges {

    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final ScheduleShifts shifts;
    private final ShiftOvertimes overtimes;

    public TeamScheduleBadges(
            TeamScheduleRecords records, TeamDirectory teams, ScheduleShifts shifts, ShiftOvertimes overtimes) {
        this.records = records;
        this.teams = teams;
        this.shifts = shifts;
        this.overtimes = overtimes;
    }

    /** 연장을 모르는 조립(시험). */
    public TeamScheduleBadges(TeamScheduleRecords records, TeamDirectory teams, ScheduleShifts shifts) {
        this(records, teams, shifts, ShiftOvertimes.NONE);
    }

    /** 근무를 모르는 조립(시험). */
    public TeamScheduleBadges(TeamScheduleRecords records, TeamDirectory teams) {
        this(records, teams, ScheduleShifts.NONE);
    }

    /** 모임 일정이 없는 자리(시험, 모임을 모르는 조립). */
    public static TeamScheduleBadges none() {
        return new TeamScheduleBadges(TeamScheduleRecords.NONE, TeamDirectory.NONE);
    }

    /**
     * 캘린더 목록(목록·기간·회차·밀린 일·검색)의 모임 표시. 이 목록에는 내 일정과 내가 멤버인 일정만 들므로 자리는 주인이면
     * {@link MyPlace#CREATOR}, 아니면 {@link MyPlace#PARTICIPANT}다. 모임 일정만 결과에 있다.
     */
    public Map<UUID, TeamBadge> badgesOf(UUID userId, Collection<Schedule> listed) {
        if (listed.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ScheduleTeam> found =
                records.teamsOf(listed.stream().map(Schedule::id).collect(Collectors.toSet()));
        if (found.isEmpty()) {
            return Map.of();
        }
        Map<UUID, TeamCard> cards = cardsOf(found.values());
        Map<UUID, List<TeamScheduleRequest>> mine = records.requestsOf(found.keySet(), userId);
        Map<UUID, ShiftBadge> shiftBadges = shiftsOf(userId, found.values());
        Map<UUID, TeamBadge> badges = new HashMap<>();
        for (Schedule schedule : listed) {
            ScheduleTeam team = found.get(schedule.id());
            if (team != null) {
                MyPlace place = schedule.userId().equals(userId) ? MyPlace.CREATOR : MyPlace.PARTICIPANT;
                badges.put(
                        schedule.id(),
                        badge(
                                team,
                                cards.get(team.teamId()),
                                place,
                                mine.getOrDefault(schedule.id(), List.of()),
                                null,
                                shiftBadges.get(schedule.id())));
            }
        }
        return badges;
    }

    /**
     * 상세 하나의 모임 표시. 자리는 권한 판단이 정한 것({@code place})을 그대로 쓴다. 주인에게는 기다리는 참여 신청 수를 함께 싣는다.
     *
     * @param place 권한 판단이 정한 이 사람의 자리. 비어 있으면 모임 일정이 아니다
     */
    public Optional<TeamBadge> badgeOf(UUID userId, UUID scheduleId, Optional<MyPlace> place) {
        if (place.isEmpty()) {
            return Optional.empty();
        }
        return records.teamOf(scheduleId).map(team -> {
            Integer pending = place.get() == MyPlace.CREATOR
                    ? records.pendingApplicationCountsOf(List.of(scheduleId)).getOrDefault(scheduleId, 0)
                    : null;
            return badge(
                    team,
                    cardsOf(List.of(team)).get(team.teamId()),
                    place.get(),
                    records.requestsOf(scheduleId, userId),
                    pending,
                    shiftsOf(userId, List.of(team)).get(scheduleId));
        });
    }

    private Map<UUID, TeamCard> cardsOf(Collection<ScheduleTeam> found) {
        Set<UUID> teamIds = found.stream().map(ScheduleTeam::teamId).collect(Collectors.toSet());
        return teams.cardsOf(teamIds);
    }

    /**
     * 근무인 일정만 묻는다 — 근무가 없는 목록은 조회가 늘지 않는다. 연장은 보는 사람 자신의 것만 얹는다({@link ShiftOvertimes#mineOf} — 남긴
     * 사람 = 일정 주인 = 보는 사람). 모임장이 멤버의 근무를 봐도 그 멤버의 연장은 실리지 않는다.
     */
    private Map<UUID, ShiftBadge> shiftsOf(UUID userId, Collection<ScheduleTeam> found) {
        Set<UUID> shiftIds = found.stream()
                .filter(ScheduleTeam::isShift)
                .map(ScheduleTeam::scheduleId)
                .collect(Collectors.toSet());
        if (shiftIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ShiftBadge> badges = shifts.of(userId, shiftIds);
        Map<UUID, ShiftOvertime> mine = overtimes.mineOf(userId, badges.keySet());
        if (mine.isEmpty()) {
            return badges;
        }
        Map<UUID, ShiftBadge> withOvertime = new HashMap<>(badges);
        mine.forEach((scheduleId, overtime) ->
                withOvertime.computeIfPresent(scheduleId, (id, badge) -> badge.withOvertime(overtime)));
        return withOvertime;
    }

    private static TeamBadge badge(
            ScheduleTeam team,
            TeamCard card,
            MyPlace place,
            List<TeamScheduleRequest> mine,
            Integer pending,
            ShiftBadge shift) {
        return new TeamBadge(
                team.teamId(),
                card == null ? null : card.name(),
                card == null ? null : card.color(),
                place,
                Reconfirm.of(mine),
                team.categoryType(),
                pending,
                team.handedOver(),
                team.participantsCanEdit(),
                shift);
    }
}

package com.jaeychoi.omnime.app.api.config;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.FindUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.LeaveForecast;
import com.jaeychoi.omnime.domain.schedule.team.list.CountOpenUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.GlanceMyTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamGlance;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdjustTimePollsToTeam;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.NextTeamSchedule;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 모임 쪽 창구 {@link TeamSchedules}를 일정 쪽 유스케이스로 채운다 — 두 도메인은 서로를 모르므로 값만 옮겨 적는다. 규칙은 일정 쪽에
 * 있다: 앞으로 일정의 뜻({@link FindUpcomingTeamSchedules}), 떠나는 사람의 일정 정리({@link DetachFromTeamSchedules}), 숨김·완전
 * 삭제({@link HideTeamSchedules}), 기념일에 넣기({@link IncludeInTeamAnniversaries}), 모임 목록의 일정 요약({@link GlanceMyTeamSchedules}), 멤버가 아닌 사람에게 알리는 앞으로 일정 수
 * ({@link CountOpenUpcomingTeamSchedules}), 사람·수명이 바뀔 때 일정 조율(시간 투표) 맞추기({@link AdjustTimePollsToTeam}). 투표는
 * 모임 쪽이 멤버 줄을 바꾸는 같은 트랜잭션에서 일정 정리 뒤에 맞춘다 — 잠금 순서가 사용자 → 모임 → 투표 → 일정이 되도록 투표를 먼저
 * 잡는다. 떠나는 사람은 그 모임의 근무표에서도 빠진다({@link EditRosterMembers#departTeam}) — 일정 정리 앞에서.
 */
@RequiredArgsConstructor
final class ScheduleSideTeamSchedules implements TeamSchedules {

    private final FindUpcomingTeamSchedules upcoming;
    private final DetachFromTeamSchedules detaching;
    private final HideTeamSchedules hiding;
    private final IncludeInTeamAnniversaries anniversaries;
    private final GlanceMyTeamSchedules glances;
    private final CountOpenUpcomingTeamSchedules openUpcoming;
    private final AdjustTimePollsToTeam timePolls;
    private final EditRosterMembers rosterMembers;

    @Override
    public List<UpcomingTeamSchedule> upcomingOf(UUID teamId) {
        return upcoming.of(teamId).stream()
                .map(schedule -> new UpcomingTeamSchedule(
                        schedule.scheduleId(), schedule.title(), schedule.startAt(), schedule.ownerId()))
                .toList();
    }

    @Override
    public Optional<Instant> latestUpcomingEndOf(UUID teamId) {
        return upcoming.latestEndingOf(teamId).map(latest -> latest.isEndless() ? ENDLESS : latest.endsAt());
    }

    @Override
    public List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId) {
        return upcoming.handoversOf(teamId, userId).stream()
                .map(handover -> new ScheduleHandover(
                        handover.scheduleId(), handover.title(), handover.startAt(), handover.candidates()))
                .toList();
    }

    @Override
    public LeaveOutlook leaveOutlookOf(UUID teamId, UUID userId) {
        LeaveForecast forecast = upcoming.leaveForecastOf(teamId, userId);
        return new LeaveOutlook(
                forecast.leavingCalendar(),
                forecast.needsManager().stream()
                        .map(handover -> new ScheduleHandover(
                                handover.scheduleId(), handover.title(), handover.startAt(), handover.candidates()))
                        .toList(),
                forecast.deletedOnLeave().stream()
                        .map(schedule -> new UpcomingTeamSchedule(
                                schedule.scheduleId(), schedule.title(), schedule.startAt(), schedule.ownerId()))
                        .toList(),
                forecast.autoHandedOver());
    }

    @Override
    public Map<UUID, TeamScheduleGlance> summariesFor(UUID userId, Set<UUID> teamIds) {
        Map<UUID, TeamScheduleGlance> found = new HashMap<>();
        glances.of(userId, teamIds).forEach((teamId, glance) -> found.put(teamId, glanceOf(glance)));
        return found;
    }

    @Override
    public Map<UUID, Integer> openUpcomingCountsOf(Set<UUID> teamIds) {
        return openUpcoming.of(teamIds);
    }

    private static TeamScheduleGlance glanceOf(MyTeamGlance glance) {
        return new TeamScheduleGlance(
                glance.next().map(next -> {
                    ScheduleOccurrence occurrence = next.occurrence();
                    return new NextTeamSchedule(
                            occurrence.schedule().id(),
                            occurrence.title(),
                            occurrence.startAt().toInstant(),
                            occurrence.endAt().toInstant(),
                            occurrence.allDay(),
                            next.categoryType().name());
                }),
                glance.pendingApplications());
    }

    /** 고른 관리자는 앞으로 일정에만 쓰인다. 자동이면 일정마다 가장 먼저 참여한 사람이다. */
    @Override
    public void detach(UUID teamId, UUID userId, ScheduleManagers managers) {
        Map<UUID, UUID> chosen =
                switch (managers) {
                    case ScheduleManagers.Chosen picked -> picked.managerBySchedule();
                    case ScheduleManagers.Automatic automatic -> Map.of();
                };
        timePolls.memberLeft(teamId, userId);
        // 근무표에서 먼저 뺀다 — 앞으로 근무는 근무표가 지우고(빠졌어요와 같은 길), 남은 지난 근무는 아래 정리가 지운다.
        rosterMembers.departTeam(teamId, userId);
        detaching.detach(teamId, userId, chosen);
    }

    @Override
    public void hide(UUID teamId) {
        timePolls.teamEnded(teamId);
        hiding.hide(teamId);
    }

    @Override
    public void unhide(UUID teamId) {
        hiding.unhide(teamId);
    }

    @Override
    public void purge(UUID teamId) {
        hiding.purge(teamId);
    }

    @Override
    public void memberJoined(UUID teamId, UUID userId) {
        timePolls.memberJoined(teamId, userId);
        anniversaries.memberJoined(teamId, userId);
    }

    /** 일정은 그대로 두고 끝나지 않은 일정 조율만 그만둔다. */
    @Override
    public void archived(UUID teamId) {
        timePolls.teamEnded(teamId);
    }
}

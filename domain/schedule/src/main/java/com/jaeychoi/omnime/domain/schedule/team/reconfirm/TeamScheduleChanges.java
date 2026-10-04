package com.jaeychoi.omnime.domain.schedule.team.reconfirm;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * "모임 일정이 바뀌었다" 창구(설계 7절). 날짜·시간·종일·반복을 바꿀 수 있는 고치기 길은 <b>전부</b> 고친 뒤 여기를 부른다 — 주인의
 * 수정·참여자의 수정·회차 바꾸기·되돌리기·지우기·계열 나누기·AI 제안 반영·성격 바꾸기. 모임 일정이 아니면 아무 일도 없다.
 *
 * <p>앞뒤 값을 견줘({@link TeamScheduleChange}) 성격의 규칙으로 할 일을 정하고({@link TeamChangeEffect#decide}), 다시 묻기면 바꾼
 * 사람과 일정 주인을 뺀 멤버마다 기다리는 다시 묻기를 적는다.
 *
 * <ul>
 *   <li>계열을 고쳤다 — 계열 전체의 다시 묻기(회차 없음)를 만들거나, 이미 기다리면 그 줄의 시각을 새로 한다. 그 사람의 기다리는 회차
 *       다시 묻기는 취소로 닫는다(계열 질문이 덮는다).
 *   <li>회차 하나를 고쳤다 — 그 회차의 다시 묻기를 만들거나 시각을 새로 한다. 그 회차에서 이미 빠진 사람에게는 묻지 않는다.
 *   <li>회차를 지웠다 — 그 회차의 기다리는 다시 묻기를 취소로 닫는다. 물을 회차가 없다.
 * </ul>
 *
 * 멤버는 그대로다 — 답하기 전에도 바뀐 시간으로 캘린더에 있다. 알릴 것이 있으면 {@link TeamScheduleChangeNotices}에 넘긴다.
 */
@RequiredArgsConstructor
public class TeamScheduleChanges {

    private final TeamScheduleRecords records;
    private final ScheduleMembers members;
    private final TeamScheduleChangeNotices notices;
    private final Clock clock;

    /** 모임 일정을 모르는 조립 — 언제나 아무 일도 없다. */
    public static TeamScheduleChanges none() {
        return new TeamScheduleChanges(
                TeamScheduleRecords.NONE, null, TeamScheduleChangeNotices.NONE, Clock.systemUTC());
    }

    /**
     * 계열(또는 반복하지 않는 일정)을 {@code before}에서 {@code after}로 고쳤다. {@code after}의 id가 다시 묻는 일정이다 — 계열을 나눴으면
     * 뒷부분이고, {@code before}는 그 뒷부분이 고치지 않았으면 가졌을 모습이다.
     */
    @Transactional
    public TeamChangeEffect seriesChanged(UUID editorId, Schedule before, Schedule after) {
        Optional<ScheduleTeam> team = records.teamOf(after.id());
        if (team.isEmpty()) {
            return TeamChangeEffect.NONE;
        }
        TeamScheduleChange change = TeamScheduleChange.ofSeries(before, after);
        TeamChangeEffect effect = TeamChangeEffect.decide(team.get().categoryType(), change);
        List<UUID> asked = effect == TeamChangeEffect.RECONFIRM ? reconfirmSeries(team.get(), editorId) : List.of();
        notify(team.get(), editorId, null, effect, change, asked);
        return effect;
    }

    /**
     * 회차 하나를 고쳤다(바꾸기·되돌리기·지우기). 앞뒤 모습은 쓴 결과({@code written})에서 펼친다 — 쓰기 전 예외와 쓴 뒤 예외.
     *
     * @param zone 회차의 날을 세는 시간대 — 고친 사람의 것
     */
    @Transactional
    public TeamChangeEffect occurrenceChanged(
            UUID editorId, ScheduleOccurrenceOverrides.Written written, LocalDate date, ZoneId zone) {
        Schedule schedule = written.schedule();
        Optional<ScheduleTeam> team = records.teamOf(schedule.id());
        if (team.isEmpty()) {
            return TeamChangeEffect.NONE;
        }
        Optional<ScheduleOccurrence> before = ScheduleOccurrences.of(
                        schedule, zone, written.overrides().replacing(date, written.previous()))
                .occurrenceOn(date);
        Optional<ScheduleOccurrence> after =
                ScheduleOccurrences.of(schedule, zone, written.overrides()).occurrenceOn(date);
        if (after.isEmpty()) {
            closeOccurrence(schedule.id(), date);
            return TeamChangeEffect.NONE;
        }
        TeamScheduleChange change = TeamScheduleChange.ofOccurrence(before, after, zone);
        TeamChangeEffect effect = TeamChangeEffect.decide(team.get().categoryType(), change);
        List<UUID> asked =
                effect == TeamChangeEffect.RECONFIRM ? reconfirmOccurrence(team.get(), editorId, date) : List.of();
        notify(team.get(), editorId, date, effect, change, asked);
        return effect;
    }

    private List<UUID> reconfirmSeries(ScheduleTeam team, UUID editorId) {
        Instant now = clock.instant();
        List<TeamScheduleRequest> all = records.requestsFor(team.scheduleId());
        List<UUID> asked = new ArrayList<>();
        for (UUID userId : askable(team, editorId)) {
            List<TeamScheduleRequest> pending = pendingReconfirmsOf(all, userId);
            Optional<TeamScheduleRequest> series =
                    pending.stream().filter(TeamScheduleRequest::coversSeries).findFirst();
            records.save(series.map(found -> found.reopened(now))
                    .orElseGet(() -> TeamScheduleRequest.pending(
                            team.scheduleId(), userId, TeamRequestKind.RECONFIRM, null, now)));
            pending.stream()
                    .filter(request -> !request.coversSeries())
                    .forEach(request -> records.save(request.decided(TeamRequestStatus.CANCELED, null, now)));
            asked.add(userId);
        }
        return asked;
    }

    private List<UUID> reconfirmOccurrence(ScheduleTeam team, UUID editorId, LocalDate date) {
        Instant now = clock.instant();
        List<TeamScheduleRequest> all = records.requestsFor(team.scheduleId());
        Set<UUID> skipped = records.skipsFor(List.of(team.scheduleId()))
                .getOrDefault(team.scheduleId(), Map.of())
                .getOrDefault(date, Set.of());
        List<UUID> asked = new ArrayList<>();
        for (UUID userId : askable(team, editorId)) {
            if (skipped.contains(userId)) {
                continue;
            }
            Optional<TeamScheduleRequest> same = pendingReconfirmsOf(all, userId).stream()
                    .filter(request -> date.equals(request.occurrenceDate()))
                    .findFirst();
            records.save(same.map(found -> found.reopened(now))
                    .orElseGet(() -> TeamScheduleRequest.pending(
                            team.scheduleId(), userId, TeamRequestKind.RECONFIRM, date, now)));
            asked.add(userId);
        }
        return asked;
    }

    /** 지운 회차에 기다리던 다시 묻기를 닫는다. */
    private void closeOccurrence(UUID scheduleId, LocalDate date) {
        Instant now = clock.instant();
        records.requestsFor(scheduleId).stream()
                .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                .filter(request -> date.equals(request.occurrenceDate()))
                .forEach(request -> records.save(request.decided(TeamRequestStatus.CANCELED, null, now)));
    }

    /** 다시 물을 사람 — 멤버 중 바꾼 사람과 일정 주인을 뺀다. */
    private List<UUID> askable(ScheduleTeam team, UUID editorId) {
        return members.membersOf(team.scheduleId()).stream()
                .map(ScheduleMember::userId)
                .filter(userId -> !userId.equals(editorId) && !userId.equals(team.ownerId()))
                .toList();
    }

    private static List<TeamScheduleRequest> pendingReconfirmsOf(List<TeamScheduleRequest> all, UUID userId) {
        return all.stream()
                .filter(request -> request.userId().equals(userId))
                .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                .toList();
    }

    private void notify(
            ScheduleTeam team,
            UUID editorId,
            LocalDate date,
            TeamChangeEffect effect,
            TeamScheduleChange change,
            List<UUID> asked) {
        if (effect == TeamChangeEffect.NONE) {
            return;
        }
        notices.changed(new TeamScheduleChangeNotices.Notice(
                team.scheduleId(), team.teamId(), editorId, date, effect, change, asked));
    }
}

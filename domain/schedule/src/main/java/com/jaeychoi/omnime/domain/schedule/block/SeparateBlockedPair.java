package com.jaeychoi.omnime.domain.schedule.block;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 차단할 때 일정 쪽에서 하는 일(기획 2026-10-08 S1·S2·S1′·S2′·S7·T1·T2). 차단하기와 같은 트랜잭션에서 부른다.
 *
 * <p><b>"앞으로의 일정"은 아직 시작하지 않은 일정이다</b> — 반복이면 아직 시작하지 않은 회차가 남은 계열. 지금 진행 중인 일정은 지난
 * 일정처럼 둔다. 확정된 참석(함께하는 사람 줄)만 센다. 모임 일정과 공유 일정을 같은 규칙으로 본다(S7 고침).
 *
 * <ul>
 *   <li><b>참석 취소(S1)</b> — 상대가 만든 일정에서 나가기와 같다. 상대에게 "나갔어요"가 가지 않는 것은 발송이 차단 관계를 보고 거르기
 *       때문이다(N1).
 *   <li><b>빼기(S2)</b> — 내 일정에서 상대를 뺀다. 알림을 내지 않는 길이다. 상대의 참여 요청·신청 줄도 닫는다.
 *   <li><b>조용한 정리</b> — 둘 사이의 기다리는 참여 요청·신청을 취소로 닫고(S1′·S2′), 둘 중 누가 만든 진행 중 조율에서 서로를 뺀다(T1·T2,
 *       남은 사람이 모두 골랐으면 알림 없이 마감한다).
 * </ul>
 */
public class SeparateBlockedPair {

    /** 끝이 있는 반복의 남은 회차를 셀 때 내다보는 날 수 — 회차 펼치기의 상한과 같다. */
    private static final int LOOKAHEAD_DAYS = 400;

    private final BlockPairQueries queries;
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final TeamScheduleRecords teamRecords;
    private final DeleteOrLeaveSchedule leaving;
    private final ShareLinks links;
    private final AfterSomeoneLeft afterLeaving;
    private final TimePolls polls;
    private final Clock clock;

    public SeparateBlockedPair(
            BlockPairQueries queries,
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides overrides,
            TeamScheduleRecords teamRecords,
            DeleteOrLeaveSchedule leaving,
            ShareLinks links,
            AfterSomeoneLeft afterLeaving,
            TimePolls polls,
            Clock clock) {
        this.queries = queries;
        this.schedules = schedules;
        this.overrides = overrides;
        this.teamRecords = teamRecords;
        this.leaving = leaving;
        this.links = links;
        this.afterLeaving = afterLeaving;
        this.polls = polls;
        this.clock = clock;
    }

    /** {@code owner}가 만들고 {@code member}가 참석 확정한 앞으로의 일정, 다음 회차가 이른 차례. */
    public List<BlockPairEvent> upcoming(UUID owner, UUID member) {
        Instant now = clock.instant();
        List<BlockPairEvent> found = new ArrayList<>();
        for (UUID scheduleId : queries.sharedSchedules(owner, member)) {
            schedules
                    .findByIdAndUserId(scheduleId, owner)
                    .flatMap(schedule -> upcomingOf(schedule, now))
                    .ifPresent(found::add);
        }
        found.sort(Comparator.comparing(BlockPairEvent::nextStartAt).thenComparing(BlockPairEvent::scheduleId));
        return found;
    }

    /**
     * 고른 일정을 정리하고 조용한 정리를 한다. 고른 일정은 부르는 쪽이 {@link #upcoming}에서 고른 것이어야 한다.
     *
     * @param cancelAttendance 상대가 만든 일정 중 내 참석을 취소할 것
     * @param removeThem 내가 만든 일정 중 상대를 뺄 것
     */
    public void part(UUID me, UUID them, Set<UUID> cancelAttendance, Set<UUID> removeThem) {
        Instant now = clock.instant();
        cancelAttendance.stream().sorted().forEach(scheduleId -> leaving.leave(me, scheduleId));
        removeThem.stream().sorted().forEach(scheduleId -> remove(me, them, scheduleId, now));
        queries.closePendingRequestsBetween(me, them, now);
        leavePolls(them, me, now);
        leavePolls(me, them, now);
    }

    private Optional<BlockPairEvent> upcomingOf(Schedule schedule, Instant now) {
        UUID teamId =
                teamRecords.teamOf(schedule.id()).map(ScheduleTeam::teamId).orElse(null);
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            if (!schedule.startAt().toInstant().isAfter(now)) {
                return Optional.empty();
            }
            return Optional.of(new BlockPairEvent(
                    schedule.id(),
                    schedule.title(),
                    schedule.startAt().toInstant(),
                    schedule.allDay(),
                    false,
                    1,
                    schedule.recurrence(),
                    null,
                    List.of(),
                    schedule.timezone(),
                    teamId));
        }
        OffsetDateTime from = now.atOffset(ZoneOffset.UTC);
        List<ScheduleOccurrence> ahead = ScheduleOccurrences.of(
                        schedule, schedule.timezone(), overrides.of(schedule.id()))
                .within(from, from.plusDays(LOOKAHEAD_DAYS))
                .stream()
                .filter(occurrence -> occurrence.startAt().toInstant().isAfter(now))
                .toList();
        if (ahead.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new BlockPairEvent(
                schedule.id(),
                schedule.title(),
                ahead.getFirst().startAt().toInstant(),
                schedule.allDay(),
                true,
                schedule.recurrenceEndAt() == null ? null : ahead.size(),
                schedule.recurrence(),
                schedule.recurrenceEndAt() == null
                        ? null
                        : schedule.recurrenceEndAt().toInstant(),
                schedule.recurrenceWeekdays(),
                schedule.timezone(),
                teamId));
    }

    /** 내 일정에서 상대를 뺀다 — 알림 없이. 모임 일정이면 상대의 요청·신청 줄도 닫는다(나가기가 닫는 것과 같다). */
    private void remove(UUID me, UUID them, UUID scheduleId, Instant now) {
        boolean removed = links.locked(scheduleId, locked -> locked.ownerId().equals(me) && locked.removeMember(them))
                .orElse(false);
        if (!removed) {
            return;
        }
        Optional<ScheduleTeam> team = teamRecords.teamOf(scheduleId);
        if (team.isPresent()) {
            boolean marked = false;
            for (TeamScheduleRequest request : teamRecords.requestsOf(scheduleId, them)) {
                boolean open = request.status() == TeamRequestStatus.PENDING
                        || (request.kind() != TeamRequestKind.RECONFIRM
                                && request.status() == TeamRequestStatus.ACCEPTED);
                if (open) {
                    teamRecords.save(request.decided(TeamRequestStatus.CANCELED, me, now));
                }
                marked |= request.kind() == TeamRequestKind.INVITE;
            }
            if (team.get().categoryType().includesWholeTeam() && !marked) {
                teamRecords.save(TeamScheduleRequest.pending(scheduleId, them, TeamRequestKind.INVITE, null, now)
                        .decided(TeamRequestStatus.CANCELED, me, now));
            }
        }
        afterLeaving.settle(me, scheduleId);
    }

    /** {@code creator}가 만든 진행 중 투표에서 {@code member}를 뺀다. 남은 사람이 모두 골랐으면 알림 없이 마감한다. */
    private void leavePolls(UUID creator, UUID member, Instant now) {
        for (UUID pollId : queries.livePollsAsking(creator, member)) {
            Optional<TimePoll> locked = polls.lock(pollId);
            if (locked.isEmpty()) {
                continue;
            }
            TimePoll poll = locked.get();
            List<TimePollMember> members = polls.membersOf(pollId);
            if (members.stream().noneMatch(asked -> asked.userId().equals(member))) {
                continue;
            }
            polls.removeMember(pollId, member);
            boolean othersPending = members.stream()
                    .anyMatch(asked -> asked.pending() && !asked.userId().equals(member));
            if (poll.isOpen() && !othersPending) {
                polls.close(pollId, TimePollCloseReason.ALL_ANSWERED, now);
            }
        }
    }
}

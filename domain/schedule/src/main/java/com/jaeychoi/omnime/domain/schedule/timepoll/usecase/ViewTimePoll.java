package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.conflict.BusyInterval;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 투표 상세({@code GET /v1/time-polls/{pollId}}) — 물어본 사람만 본다. 설정·내 칸·내 일정 빗금은 누구에게나, 아직 안 고른 사람과
 * 칸별 가능한 사람은 만든 사람에게만, 추천 시간은 마감한 투표의 만든 사람에게만 싣는다. 끝난 투표도 볼 수 있다(화면이 닫힘을 그린다).
 *
 * <p>만들 때 고른 멤버({@link TimePollView#targets()})도 만든 사람에게만 싣는다 — 다시 묻기 폼이 같은 사람을 채운다. 만들 때 물어본
 * 사람({@link TimePollJoinedVia#ASKED})만이고, 그중 지금 모임에 없는 사람은 뺀다(끝난 투표에는 나간 사람이 남아 있다).
 */
public class ViewTimePoll {

    private static final Comparator<TimePollCell> EARLIEST = Comparator.comparing(
                    TimePollCell::slotStart, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(TimePollCell::day, Comparator.nullsLast(Comparator.naturalOrder()));

    private final TimePolls polls;
    private final ScheduleMembers people;
    private final TeamDirectory teams;
    private final FindScheduleConflicts conflicts;

    public ViewTimePoll(TimePolls polls, ScheduleMembers people, TeamDirectory teams, FindScheduleConflicts conflicts) {
        this.polls = polls;
        this.people = people;
        this.teams = teams;
        this.conflicts = conflicts;
    }

    /**
     * @param viewerZone 보는 사람의 시간대 — 내 반복 일정의 회차를 여기서 펼친다(달력과 같다)
     * @throws TimePollNotFoundException 투표가 없거나 물어본 사람이 아니다(404)
     */
    public TimePollView view(UUID userId, UUID pollId, ZoneId viewerZone) {
        TimePoll poll = polls.find(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        List<TimePollMember> members = polls.membersOf(pollId);
        TimePollMember me = members.stream()
                .filter(member -> member.userId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new TimePollNotFoundException(pollId));
        Map<UUID, Set<TimePollCell>> cells = polls.cellsOf(pollId);
        boolean owner = userId.equals(poll.createdBy());
        Map<UUID, String> names = people.nicknamesOf(
                owner
                        ? members.stream().map(TimePollMember::userId).toList()
                        // 만든 사람이 파기됐으면 비어 있다(투표는 남는다, 재설계 PR-D).
                        : poll.createdBy() == null ? List.of() : List.of(poll.createdBy()));
        TeamCard team = teams.cardsOf(List.of(poll.teamId()))
                .getOrDefault(poll.teamId(), new TeamCard(poll.teamId(), null, null));
        int answered =
                (int) members.stream().filter(member -> !member.pending()).count();
        return new TimePollView(
                poll,
                team,
                poll.createdBy() == null ? null : names.get(poll.createdBy()),
                me,
                cells.getOrDefault(userId, Set.of()).stream().sorted(EARLIEST).toList(),
                answered,
                members.size(),
                owner
                        ? members.stream()
                                .filter(TimePollMember::pending)
                                .map(member -> new TimePollPerson(member.userId(), names.get(member.userId())))
                                .toList()
                        : null,
                owner ? TimePollTally.of(poll, members, cells, names) : null,
                owner ? targetsOf(poll, members, names) : null,
                busyOf(userId, poll, viewerZone),
                owner && poll.status() == TimePollStatus.CLOSED
                        ? TimePollRecommendations.of(poll, members, cells, names)
                        : null);
    }

    /** 만들 때 고른 멤버 중 지금 모임에 있는 사람, 물어본 차례. 멤버 모두에게 물었으면 빈 목록. */
    private List<TimePollPerson> targetsOf(TimePoll poll, List<TimePollMember> members, Map<UUID, String> names) {
        if (poll.audience() != TeamAudience.SELECTED) {
            return List.of();
        }
        Set<UUID> current = teams.membersOf(poll.teamId()).stream()
                .map(TeamMembership::userId)
                .collect(Collectors.toSet());
        return members.stream()
                .filter(member -> member.joinedVia() == TimePollJoinedVia.ASKED)
                .filter(member -> current.contains(member.userId()))
                .map(member -> new TimePollPerson(member.userId(), names.get(member.userId())))
                .toList();
    }

    /** 후보 첫날 0시부터 끝날 다음 날 0시까지(투표 시간대)의 내 일정. */
    private List<BusyInterval> busyOf(UUID userId, TimePoll poll, ZoneId viewerZone) {
        List<LocalDate> days = poll.days();
        OffsetDateTime from = days.getFirst().atStartOfDay(poll.timezone()).toOffsetDateTime();
        OffsetDateTime to =
                days.getLast().plusDays(1).atStartOfDay(poll.timezone()).toOffsetDateTime();
        return conflicts.busyIntervals(userId, from, to, viewerZone);
    }
}

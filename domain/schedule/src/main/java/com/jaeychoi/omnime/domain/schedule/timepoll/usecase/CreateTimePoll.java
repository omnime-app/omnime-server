package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.create.InvalidTeamScheduleException;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 시간 투표를 만든다(설계 4절 ①, {@code POST /v1/teams/{teamId}/time-polls}). 모임 일정 만들기({@code CreateTeamSchedule})와 같은
 * 문을 지난다 — 멤버이고 모임이 진행 중이어야 하고, 고른 멤버 규칙도 같다.
 *
 * <p><b>물어볼 사람</b>은 멤버 모두면 지금 멤버 모두, 고른 멤버면 고른 사람과 만든 사람이다. 만든 사람의 답은 만들기 요청에 함께
 * 실어야 한다(화면: 보내기 전에 먼저 칠한다). 물어볼 사람이 만든 사람뿐이면(혼자 모임) 만들자마자 모두 골라 마감이다.
 *
 * <p>투표·물어본 사람·만든 사람의 칸은 한 트랜잭션이다. 만든 사람 말고 물어본 사람에게는 커밋 뒤 "되는 시간을 물어요" 알림이 간다
 * ({@link TeamTimePollEvents#asked}). 일정({@code schedules})에는 아무것도 넣지 않는다.
 */
public class CreateTimePoll {

    private final TimePolls polls;
    private final TeamDirectory teams;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public CreateTimePoll(TimePolls polls, TeamDirectory teams, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.teams = teams;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @throws TeamUnavailableException 멤버가 아니다(404) · 진행 중인 모임이 아니다(410)
     * @throws TeamScheduleAfterEndException 후보 날짜가 모임이 끝나는 때를 넘는다(409)
     * @throws InvalidTeamScheduleException 고른 멤버가 비었거나 멤버가 아니거나 나 자신이다(400)
     * @throws InvalidTimePollException 성격·날짜·가능한 시간·마감·만든 사람의 답이 규칙에 맞지 않는다(400)
     */
    @Transactional
    public TimePoll create(UUID userId, UUID teamId, NewTimePoll input) {
        Optional<TeamMemberRole> role = teams.roleOf(teamId, userId);
        if (role.isEmpty()) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
        }
        TeamLifecycle status = teams.statusOf(teamId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        if (status == TeamLifecycle.PENDING_DELETE && role.get() != TeamMemberRole.OWNER) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
        }
        if (status != TeamLifecycle.ACTIVE) {
            throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.ENDED);
        }
        List<UUID> others = teams.membersOf(teamId).stream()
                .map(TeamMembership::userId)
                .filter(member -> !member.equals(userId))
                .toList();
        TeamAudience audience = input.audience();
        List<UUID> asked =
                audience == TeamAudience.ALL ? others : selected(teamId, userId, others, input.targetUserIds());
        boolean applyOpen = audience == TeamAudience.ALL || input.applyOpen() == null || input.applyOpen();

        Instant now = clock.instant();
        TimePoll poll = TimePoll.create(userId, teamId, input, audience, applyOpen, now);
        Optional<Instant> endsAt = teams.endsAtOf(teamId);
        if (endsAt.isPresent() && poll.lastStart().isAfter(endsAt.get())) {
            throw new TeamScheduleAfterEndException(teamId, endsAt.get());
        }
        TimePollReply mine = input.creatorAnswer();
        if (mine == null || (!mine.none() && mine.cells().isEmpty())) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.CREATOR_ANSWER_REQUIRED);
        }
        Set<TimePollCell> cells = Replies.cellsOf(poll, mine);

        boolean alone = asked.isEmpty();
        TimePoll stored = alone ? poll.closed(TimePollCloseReason.ALL_ANSWERED, now) : poll;
        List<TimePollMember> members = new ArrayList<>();
        members.add(TimePollMember.asked(userId, TimePollJoinedVia.CREATED));
        asked.forEach(member -> members.add(TimePollMember.asked(member, TimePollJoinedVia.ASKED)));
        polls.create(stored, members);
        polls.answer(stored.id(), userId, Replies.answerOf(mine), cells, now);
        if (!alone) {
            events.asked(stored, asked);
        }
        return stored;
    }

    private static List<UUID> selected(UUID teamId, UUID creatorId, List<UUID> others, List<UUID> targets) {
        Set<UUID> chosen = new LinkedHashSet<>(targets);
        if (chosen.isEmpty()) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGETS_EMPTY);
        }
        if (chosen.contains(creatorId)) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGET_IS_CREATOR);
        }
        Set<UUID> members = others.stream().collect(Collectors.toSet());
        if (!members.containsAll(chosen)) {
            throw new InvalidTeamScheduleException(teamId, InvalidTeamScheduleException.Reason.TARGET_NOT_A_MEMBER);
        }
        return List.copyOf(chosen);
    }
}

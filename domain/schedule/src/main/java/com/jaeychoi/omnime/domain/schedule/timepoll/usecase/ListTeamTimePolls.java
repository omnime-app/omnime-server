package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 모임 화면 "시간 모으는 중" 칸({@code GET /v1/teams/{teamId}/time-polls}) — 이 모임에서 내가 물어본 사람인 투표 중 모으는 중·마감(정하기
 * 전)인 것과, 그만두었거나 닫힌 지 하루가 안 된 것(정함 Q-S3). 다시 물어 갈음한 투표(closeReason REPLACED)는 만든 사람에게도 내지
 * 않는다 — 조용히 닫는다는 결정이고 새 투표가 그 자리를 맡는다(상세는 그대로 열린다). 그리고 내가 물어본 사람이 아니어도 참여를 신청할 수 있는 투표(고른 멤버·
 * 신청 받기·모으는 중) — 그 줄은 내 답이 없고 {@link TimePollRow#canApply()}가 참이다. 마감이 이른 차례. 끝난 모임도 볼 수 있다(모임 일정
 * 목록과 같다).
 */
public class ListTeamTimePolls {

    /** 그만두었거나 닫힌 투표를 남겨 두는 동안. */
    public static final Duration ENDED_VISIBLE_FOR = Duration.ofDays(1);

    private final TimePolls polls;
    private final ScheduleMembers people;
    private final TeamDirectory teams;
    private final BlockedPeople blocked;
    private final Clock clock;

    public ListTeamTimePolls(TimePolls polls, ScheduleMembers people, TeamDirectory teams, Clock clock) {
        this(polls, people, teams, BlockedPeople.NONE, clock);
    }

    /** 차단 관계인 사람이 만든 투표는 내가 물어본 사람이 아니면 싣지 않는다(T1·T2) — 차단할 때 내 줄은 빠졌다. */
    public ListTeamTimePolls(
            TimePolls polls, ScheduleMembers people, TeamDirectory teams, BlockedPeople blocked, Clock clock) {
        this.polls = polls;
        this.people = people;
        this.teams = teams;
        this.blocked = blocked;
        this.clock = clock;
    }

    /** @throws TeamUnavailableException 멤버가 아니거나 보이지 않는 모임이다(404) */
    public List<TimePollRow> list(UUID userId, UUID teamId) {
        TeamMemberRole role = teams.roleOf(teamId, userId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        TeamLifecycle status = teams.statusOf(teamId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        if (status == TeamLifecycle.PENDING_DELETE) {
            if (role != TeamMemberRole.OWNER) {
                throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
            }
            return List.of();
        }
        List<TimePoll> listed = polls.ofTeam(teamId, userId, clock.instant().minus(ENDED_VISIBLE_FOR));
        if (listed.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<TimePollMember>> members =
                polls.membersOf(listed.stream().map(TimePoll::id).toList());
        Set<UUID> apart = blocked.of(userId);
        List<TimePoll> found = listed.stream()
                .filter(poll -> !apart.contains(poll.createdBy())
                        || members.getOrDefault(poll.id(), List.of()).stream()
                                .anyMatch(member -> member.userId().equals(userId)))
                .toList();
        Map<UUID, String> names = people.nicknamesOf(found.stream()
                .map(TimePoll::createdBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return found.stream()
                .map(poll -> {
                    List<TimePollMember> asked = members.getOrDefault(poll.id(), List.of());
                    TimePollAnswer mine = asked.stream()
                            .filter(member -> member.userId().equals(userId))
                            .map(TimePollMember::answer)
                            .findFirst()
                            .orElse(null);
                    int answered = (int)
                            asked.stream().filter(member -> !member.pending()).count();
                    return new TimePollRow(
                            poll,
                            poll.createdBy() == null ? null : names.get(poll.createdBy()),
                            mine,
                            mine == null,
                            answered,
                            asked.size());
                })
                .toList();
    }
}

package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.MyTimePollRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 내가 고를 시간 투표({@code GET /v1/me/team-requests}의 {@code timePolls}) — 모든 모임에서 내가 아직 고르지 않은 모으는 중 투표.
 * 참여 요청과 같이 진행 중인 모임이고 내가 아직 멤버인 것만 — 끝난 모임에서는 답할 수 없고 나간 모임의 투표는 남의 일이다. 마감이 이른
 * 차례(화면: 마감이 가까운 것부터).
 */
public class ListMyTimePollRequests {

    private final TimePolls polls;
    private final ScheduleMembers people;
    private final TeamDirectory teams;

    public ListMyTimePollRequests(TimePolls polls, ScheduleMembers people, TeamDirectory teams) {
        this.polls = polls;
        this.people = people;
        this.teams = teams;
    }

    public List<MyTimePollRequest> list(UUID userId) {
        List<TimePoll> pending = polls.pendingFor(userId);
        if (pending.isEmpty()) {
            return List.of();
        }
        Map<UUID, Boolean> answerable = new HashMap<>();
        pending.forEach(poll -> answerable.computeIfAbsent(
                poll.teamId(),
                teamId -> teams.statusOf(teamId)
                                .filter(TeamLifecycle.ACTIVE::equals)
                                .isPresent()
                        && teams.roleOf(teamId, userId).isPresent()));
        Set<UUID> open = answerable.entrySet().stream()
                .filter(Map.Entry::getValue)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
        if (open.isEmpty()) {
            return List.of();
        }
        Map<UUID, TeamCard> cards = teams.cardsOf(open);
        List<TimePoll> shown =
                pending.stream().filter(poll -> open.contains(poll.teamId())).toList();
        Map<UUID, String> names = people.nicknamesOf(shown.stream()
                .map(TimePoll::createdBy)
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        return shown.stream()
                .map(poll -> new MyTimePollRequest(
                        poll,
                        cards.getOrDefault(poll.teamId(), new TeamCard(poll.teamId(), null, null)),
                        poll.createdBy() == null ? null : names.get(poll.createdBy())))
                .toList();
    }
}

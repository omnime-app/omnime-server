package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 일정 주인만 보는 것 — 답 현황({@code GET .../team/responses})과 기다리는 신청({@code GET .../team/applications}). 끝난 모임의
 * 일정도 볼 수 있다(보기는 쓰기가 아니다). 이름은 닉네임을 한 번에 읽는다.
 */
@RequiredArgsConstructor
public class ViewTeamScheduleResponses {

    private final ResolveScheduleAccess access;
    private final ScheduleMembers members;
    private final TeamScheduleRecords records;

    /**
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws SchedulePermissionDeniedException 주인이 아니다(403 {@code SCHEDULE_OWNER_ONLY})
     */
    public TeamScheduleResponses responses(UUID userId, UUID scheduleId) {
        requireOwner(userId, scheduleId);
        List<ScheduleMember> joined = members.membersOf(scheduleId);
        List<TeamScheduleRequest> invites = records.requestsFor(scheduleId).stream()
                .filter(request -> request.kind() == TeamRequestKind.INVITE)
                .toList();
        List<TeamScheduleRequest> pending = invites.stream()
                .filter(request -> request.status() == TeamRequestStatus.PENDING)
                .sorted(Comparator.comparing(TeamScheduleRequest::createdAt))
                .toList();
        List<TeamScheduleRequest> declined = invites.stream()
                .filter(request -> request.status() == TeamRequestStatus.DECLINED)
                .sorted(Comparator.comparing(TeamScheduleRequest::decidedAt))
                .toList();
        List<TeamScheduleRequest> expired = invites.stream()
                .filter(request -> request.status() == TeamRequestStatus.EXPIRED)
                .sorted(Comparator.comparing(TeamScheduleRequest::decidedAt))
                .toList();
        Map<UUID, String> names = members.nicknamesOf(Stream.of(
                        joined.stream().map(ScheduleMember::userId),
                        pending.stream().map(TeamScheduleRequest::userId),
                        declined.stream().map(TeamScheduleRequest::userId),
                        expired.stream().map(TeamScheduleRequest::userId))
                .flatMap(Function.identity())
                .distinct()
                .toList());
        return new TeamScheduleResponses(
                joined.stream()
                        .map(member ->
                                new TeamResponder(member.userId(), names.get(member.userId()), member.joinedAt()))
                        .toList(),
                responders(pending, names, TeamScheduleRequest::createdAt),
                responders(declined, names, TeamScheduleRequest::decidedAt),
                responders(expired, names, TeamScheduleRequest::decidedAt));
    }

    /**
     * 기다리는 참여 신청, 신청한 차례.
     *
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws SchedulePermissionDeniedException 주인이 아니다(403)
     */
    public List<TeamResponder> applications(UUID userId, UUID scheduleId) {
        requireOwner(userId, scheduleId);
        List<TeamScheduleRequest> pending = records.requestsFor(scheduleId).stream()
                .filter(request -> request.is(TeamRequestKind.APPLY, TeamRequestStatus.PENDING))
                .sorted(Comparator.comparing(TeamScheduleRequest::createdAt))
                .toList();
        return responders(
                pending,
                members.nicknamesOf(
                        pending.stream().map(TeamScheduleRequest::userId).toList()),
                TeamScheduleRequest::createdAt);
    }

    private void requireOwner(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.teamPlace().isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        if (!granted.isOwner()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId, SchedulePermissionDeniedException.Reason.OWNER_ONLY);
        }
    }

    private static List<TeamResponder> responders(
            Collection<TeamScheduleRequest> requests,
            Map<UUID, String> names,
            Function<TeamScheduleRequest, Instant> at) {
        return requests.stream()
                .map(request -> new TeamResponder(request.userId(), names.get(request.userId()), at.apply(request)))
                .toList();
    }
}

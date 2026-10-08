package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargets;
import com.jaeychoi.omnime.domain.moderation.report.ReportedTarget;
import com.jaeychoi.omnime.domain.moderation.report.UserEncounters;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 신고 쪽 창구 {@link ReportTargets}를 모임·일정·사용자 저장소로 채운다. "볼 수 있는가"는 그 대상을 보여 주는 화면과 같은 문으로 본다 —
 * 모임은 멤버·신청·초대 미리보기, 모임 일정은 일정 상세의 문({@link ResolveScheduleAccess}), 조율은 물어본 사람이거나 그 모임의 멤버,
 * 사용자는 마주친 적({@link UserEncounters})이나 그 사람이 모임장인 모임의 초대.
 */
@RequiredArgsConstructor
final class ModerationReportTargets implements ReportTargets {

    private final Teams teams;
    private final ResolveTeamInvite resolveTeamInvite;
    private final ResolveScheduleAccess scheduleAccess;
    private final TeamScheduleRecords teamScheduleRecords;
    private final TimePolls timePolls;
    private final BlockedPeople blocked;
    private final UserRepository users;
    private final UserEncounters encounters;

    @Override
    public Optional<ReportedTarget> find(
            UUID reporterId, ReportTargetType type, UUID targetId, String inviteToken, String inviteCode) {
        return switch (type) {
            case TEAM -> team(reporterId, targetId, inviteToken, inviteCode);
            case USER -> user(reporterId, targetId, inviteToken, inviteCode);
            case TEAM_SCHEDULE -> schedule(reporterId, targetId);
            case TIME_POLL -> poll(reporterId, targetId);
        };
    }

    private Optional<ReportedTarget> team(UUID reporterId, UUID teamId, String inviteToken, String inviteCode) {
        Optional<TeamState> found = teams.read(teamId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        TeamState state = found.get();
        Optional<TeamRole> role = state.roleOf(reporterId);
        boolean sees = role.isPresent()
                || teams.pendingRequestsBy(reporterId).stream()
                        .anyMatch(request -> request.teamId().equals(teamId))
                || invitedTo(reporterId, inviteToken, inviteCode)
                        .filter(teamId::equals)
                        .isPresent();
        return sees
                ? Optional.of(new ReportedTarget(state.ownerId(), teamId, role.orElse(null) == TeamRole.OWNER))
                : Optional.empty();
    }

    private Optional<ReportedTarget> user(UUID reporterId, UUID userId, String inviteToken, String inviteCode) {
        if (users.findById(userId).isEmpty()) {
            return Optional.empty();
        }
        if (reporterId.equals(userId)) {
            return Optional.of(new ReportedTarget(userId, null, true));
        }
        boolean sees = encounters.met(reporterId, userId)
                || invitedTo(reporterId, inviteToken, inviteCode)
                        .flatMap(teams::read)
                        .map(state -> state.ownerId().equals(userId))
                        .orElse(false);
        return sees ? Optional.of(new ReportedTarget(userId, null, false)) : Optional.empty();
    }

    private Optional<ReportedTarget> schedule(UUID reporterId, UUID scheduleId) {
        ScheduleAccess access;
        try {
            access = scheduleAccess.of(reporterId, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
        UUID teamId =
                teamScheduleRecords.teamOf(scheduleId).map(ScheduleTeam::teamId).orElse(null);
        return Optional.of(new ReportedTarget(access.ownerId(), teamId, access.isOwner()));
    }

    private Optional<ReportedTarget> poll(UUID reporterId, UUID pollId) {
        Optional<TimePoll> found = timePolls.find(pollId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        TimePoll poll = found.get();
        boolean asked = timePolls.membersOf(pollId).stream()
                .anyMatch(member -> member.userId().equals(reporterId));
        boolean teammate = teams.read(poll.teamId())
                        .flatMap(state -> state.roleOf(reporterId))
                        .isPresent()
                && !blocked.between(reporterId, poll.createdBy());
        if (!asked && !teammate) {
            return Optional.empty();
        }
        return Optional.of(new ReportedTarget(
                poll.createdBy(), poll.teamId(), poll.createdBy().equals(reporterId)));
    }

    /** 초대 미리보기에서 신고했으면 그 초대의 모임. 열 수 없는 초대(없음·차단·시도 초과)면 비어 있다. */
    private Optional<UUID> invitedTo(UUID reporterId, String inviteToken, String inviteCode) {
        InviteKey key;
        if (inviteToken != null && !inviteToken.isBlank()) {
            key = InviteKey.token(inviteToken);
        } else if (inviteCode != null && !inviteCode.isBlank()) {
            key = InviteKey.code(inviteCode);
        } else {
            return Optional.empty();
        }
        try {
            return Optional.of(resolveTeamInvite.resolve(reporterId, key).teamId());
        } catch (TeamInviteNotFoundException | TeamInviteCodeAttemptsException unavailable) {
            return Optional.empty();
        }
    }
}

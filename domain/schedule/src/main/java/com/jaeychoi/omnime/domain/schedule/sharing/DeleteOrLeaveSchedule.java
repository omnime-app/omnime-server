package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;

/**
 * 앱의 일정 삭제(DELETE /v1/schedules/{id}). 소유자에게는 삭제이고 — 함께하는 사람들의 달력에서도 사라진다 — 함께하는
 * 사람에게는 <b>나가기</b>다. 일정은 다른 사람에게 그대로 남는다.
 *
 * <p>멤버의 삭제를 403으로 막지 않고 나가기로 받는 이유는 옛 앱이다(결정 2026-09-25). 옛 앱은 공유를 몰라 삭제만 부를 수
 * 있는데, 막으면 "지웠는데 안 지워진다"가 되고, 나가기로 받으면 그 사람 달력에서 사라진다 — 사람이 바란 결과와 같다.
 *
 * <p>모임 일정이면 주인의 삭제는 참여자에게, 참여자의 나가기는 주인에게 알린다({@link TeamScheduleEvents}). 기념일에서 빼기는 알리지
 * 않는다 — 멤버 모두에게 저절로 붙는 일정이라 빼는 것은 각자의 캘린더 정리다.
 */
public class DeleteOrLeaveSchedule {

    private final ResolveScheduleAccess access;
    private final DeleteSchedule deleteSchedule;
    private final ScheduleMembers members;
    private final AfterSomeoneLeft afterLeaving;
    private final TeamScheduleRecords teamRecords;
    private final TeamScheduleEvents teamEvents;
    private final Clock clock;

    public DeleteOrLeaveSchedule(
            ResolveScheduleAccess access,
            DeleteSchedule deleteSchedule,
            ScheduleMembers members,
            AfterSomeoneLeft afterLeaving,
            TeamScheduleRecords teamRecords,
            TeamScheduleEvents teamEvents,
            Clock clock) {
        this.access = access;
        this.deleteSchedule = deleteSchedule;
        this.members = members;
        this.afterLeaving = afterLeaving;
        this.teamRecords = teamRecords;
        this.teamEvents = teamEvents;
        this.clock = clock;
    }

    /** 모임 일정을 모르는 조립. */
    public DeleteOrLeaveSchedule(
            ResolveScheduleAccess access,
            DeleteSchedule deleteSchedule,
            ScheduleMembers members,
            AfterSomeoneLeft afterLeaving) {
        this(
                access,
                deleteSchedule,
                members,
                afterLeaving,
                TeamScheduleRecords.NONE,
                TeamScheduleEvents.NONE,
                Clock.systemUTC());
    }

    public DeleteOrLeaveSchedule(ResolveScheduleAccess access, DeleteSchedule deleteSchedule, ScheduleMembers members) {
        this(access, deleteSchedule, members, AfterSomeoneLeft.nothing());
    }

    /**
     * 끝난 모임의 일정은 소유자도 지우지 못한다(403 {@code SCHEDULE_READ_ONLY}). 멤버 줄 없이 보는 모임 일정의 자리는 나갈 곳이
     * 없어 403 {@code SCHEDULE_VIEW_ONLY}다.
     */
    public void delete(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            granted.requireWritable();
            deleteOwned(userId, granted, ScheduleDeletedVia.APP);
        } else {
            leaveJoined(userId, granted, null);
        }
    }

    /**
     * 주인만의 삭제 — AI 제안의 취소가 부른다. 앱의 삭제와 같은 길이라 모임 일정이면 참여자에게 "일정이 삭제됐어요"가 간다. 함께하는
     * 사람이면 나가기로 바꾸지 않고 403 {@code SCHEDULE_OWNER_ONLY}다 — 취소는 소유자만이다.
     *
     * @param via 어디서 지웠는지(되살리기 목록에 남는다)
     */
    public void deleteAsOwner(UUID userId, UUID scheduleId, ScheduleDeletedVia via) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        deleteOwned(userId, granted, via);
    }

    /** 나가기. 소유자는 나갈 수 없다(409) — 소유자에게 그것은 삭제다. */
    public void leave(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            throw new OwnerCannotLeaveScheduleException(scheduleId);
        }
        leaveJoined(userId, granted, null);
    }

    /**
     * 계열 다시 묻기에 못 간다고 해서 빠진다 — 나가기와 같은 길이지만 주인에게는 "나갔어요"가 아니라 "참여를 거절했어요"가 간다.
     *
     * @param declined 거절로 닫은 계열 다시 묻기
     */
    public void leaveDeclining(UUID userId, UUID scheduleId, TeamScheduleRequest declined) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            throw new OwnerCannotLeaveScheduleException(scheduleId);
        }
        leaveJoined(userId, granted, declined);
    }

    /**
     * 주인의 삭제. 모임 일정이면 지우기 전의 참여자와 제목을 잡아 두었다가 "일정이 삭제됐어요"를 알린다 — 지운 일정은 어느 읽기에도
     * 나오지 않는다.
     */
    private void deleteOwned(UUID userId, ScheduleAccess granted, ScheduleDeletedVia via) {
        UUID scheduleId = granted.scheduleId();
        Optional<ScheduleTeam> team =
                granted.teamPlace().isPresent() ? teamRecords.teamOf(scheduleId) : Optional.empty();
        List<UUID> joined = team.isPresent()
                ? members.membersOf(scheduleId).stream()
                        .map(ScheduleMember::userId)
                        .toList()
                : List.of();
        String title = deleteSchedule.delete(userId, scheduleId, via).title();
        team.ifPresent(found -> teamEvents.deleted(found, title, userId, joined, clock.instant()));
    }

    /** @param declined 계열 다시 묻기를 거절해 빠지면 그 줄. 그냥 나가면 비어 있다 */
    private void leaveJoined(UUID userId, ScheduleAccess granted, TeamScheduleRequest declined) {
        UUID scheduleId = granted.scheduleId();
        requireMemberRow(granted);
        members.remove(scheduleId, userId);
        closeTeamAnswers(granted, userId);
        afterLeaving.settle(granted.ownerId(), scheduleId);
        if (granted.teamPlace().isPresent()) {
            teamRecords
                    .teamOf(scheduleId)
                    .filter(team -> !team.categoryType().includesWholeTeam())
                    .ifPresent(team -> {
                        if (declined == null) {
                            teamEvents.left(team, userId, clock.instant());
                        } else {
                            teamEvents.declined(team, declined);
                        }
                    });
        }
    }

    /**
     * 모임 일정에서 빠지면 그 사람의 요청·신청·기다리는 다시 묻기를 취소로 닫는다(설계 5절) — 다시 함께하려면 참여를 신청한다(신청
     * 받는 일정이면 내 자리가 신청 가능이 된다). 거절된 신청은 그대로 둔다(빠졌다고 거절이 풀리지 않는다).
     *
     * <p>멤버 모두의 일정(기념일)에서 빠지면 "스스로 뺐다"는 표식으로 취소된 참여 요청 줄을 남긴다 — 그 사람은
     * {@link com.jaeychoi.omnime.domain.schedule.team.MyPlace#REMOVED}가 되고, 모임에 다시 들어와도 저절로 넣지 않는다. 다시 넣는
     * 것은 본인이다({@code POST .../team/rejoin}).
     */
    private void closeTeamAnswers(ScheduleAccess granted, UUID userId) {
        if (granted.teamPlace().isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        boolean wholeTeam = teamRecords
                .teamOf(granted.scheduleId())
                .map(team -> team.categoryType().includesWholeTeam())
                .orElse(false);
        boolean marked = false;
        for (TeamScheduleRequest request : teamRecords.requestsOf(granted.scheduleId(), userId)) {
            boolean open = request.status() == TeamRequestStatus.PENDING
                    || (request.kind() != TeamRequestKind.RECONFIRM && request.status() == TeamRequestStatus.ACCEPTED);
            if (open) {
                teamRecords.save(request.decided(TeamRequestStatus.CANCELED, userId, now));
            }
            marked |= request.kind() == TeamRequestKind.INVITE;
        }
        if (wholeTeam && !marked) {
            teamRecords.save(
                    TeamScheduleRequest.pending(granted.scheduleId(), userId, TeamRequestKind.INVITE, null, now)
                            .decided(TeamRequestStatus.CANCELED, userId, now));
        }
    }

    private static void requireMemberRow(ScheduleAccess granted) {
        if (granted.isTeamVisitor()) {
            throw new SchedulePermissionDeniedException(
                    granted.scheduleId(), SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
    }
}

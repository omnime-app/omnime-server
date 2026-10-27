package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LockedSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;

import lombok.RequiredArgsConstructor;

/**
 * 모임을 떠나는 사람(나가기·내보내기·되살릴 때 빠짐)을 그 모임의 일정에서 떼어 낸다(설계 6절 {@code detach}). 모임 쪽이 모임을 잠근
 * 트랜잭션 안에서 부른다 — 잠금 차례는 사용자 → 모임 → 일정이고, 일정은 id 차례(DB의 uuid 차례와 같은 글자 차례)로 하나씩 잠근다.
 *
 * <p><b>이 사람이 주인인 일정</b>
 *
 * <ul>
 *   <li>앞으로 일정 — 고른 관리자에게 넘긴다. 고르지 않았거나(내보내기·되살릴 때 빠짐) 그사이 고른 사람이 참여자가 아니게 됐으면 가장
 *       먼저 참여한 사람에게 넘긴다. 참여자가 없으면 지운다.
 *   <li>지난 일정 — 고르지 않는다. 가장 먼저 참여한 사람에게 넘기고, 참여자가 없으면 지운다.
 *   <li>넘기기는 새 관리자의 멤버 줄을 지우고 주인으로 만들며 넘어간 때를 적는다({@link TeamScheduleOwners}). 새 관리자에게 기다리던 다시 묻기는 닫고(주인은
 *       다시 묻지 않는다) 회차별 빠짐은 지운다. 커밋 뒤 "관리자가 됐어요"가 간다.
 * </ul>
 *
 * <p><b>이 사람이 걸린 다른 일정</b> — 지난 것과 지운 것까지 멤버 줄을 지우고, 기다리던 요청·신청·다시 묻기와 받아들인 요청·신청을 취소로 닫고,
 * 회차별 빠짐을 지운다. 끝으로 기념일의 "뺐다" 표식과 그 모임 일정 전부의 관심 없음을 지운다 — 다시 들어오면 새 멤버이다. 관심
 * 없음만 둔 일정은 걸린 일정에 들지 않으므로 모임 단위로 지운다.
 */
@RequiredArgsConstructor
public class DetachFromTeamSchedules {

    private final TeamScheduleRecords records;
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final ScheduleMembers members;
    private final ShareLinks links;
    private final TeamScheduleOwners owners;
    private final IncludeInTeamAnniversaries anniversaries;
    private final AfterSomeoneLeft afterLeaving;
    private final TeamScheduleEvents events;
    private final Clock clock;

    /** @param chosen 앞으로 일정 id → 고른 관리자. 고르지 않았으면 비어 있다 */
    public DetachedSchedules detach(UUID teamId, UUID userId, Map<UUID, UUID> chosen) {
        Instant now = clock.instant();
        Map<UUID, UUID> handedOver = new HashMap<>();
        List<UUID> deleted = new ArrayList<>();
        List<UUID> left = new ArrayList<>();
        List<ScheduleTeam> involved = records.involving(teamId, userId).stream()
                .sorted(Comparator.comparing(team -> team.scheduleId().toString()))
                .toList();
        for (ScheduleTeam team : involved) {
            links.locked(team.scheduleId(), locked -> {
                if (locked.ownerId().equals(userId)) {
                    handOverOrDelete(team, userId, chosen, now)
                            .ifPresentOrElse(
                                    manager -> handedOver.put(team.scheduleId(), manager),
                                    () -> deleted.add(team.scheduleId()));
                } else {
                    leave(locked, userId, now);
                    left.add(team.scheduleId());
                }
                return true;
            });
        }
        // 지운 일정에서도 뗀다 — 되살리면 떠난 사람에게 다시 보이지 않게. 주인인 지운 일정은 그대로 둔다(주인이 모임에 없으면 되살리지
        // 않는다).
        records.deletedInvolving(teamId, userId).forEach(scheduleId -> leaveDeleted(scheduleId, userId, now));
        anniversaries.memberLeft(teamId, userId);
        records.clearDismissals(teamId, userId);
        return new DetachedSchedules(handedOver, deleted, left);
    }

    /** 넘겼으면 새 관리자, 지웠으면 비어 있다. */
    private Optional<UUID> handOverOrDelete(ScheduleTeam team, UUID userId, Map<UUID, UUID> chosen, Instant now) {
        UUID scheduleId = team.scheduleId();
        Optional<Schedule> schedule = schedules.findByIdAndUserId(scheduleId, userId);
        List<UUID> participants = members.membersOf(scheduleId).stream()
                .map(ScheduleMember::userId)
                .filter(member -> !member.equals(userId))
                .toList();
        boolean upcoming = schedule.map(found -> span(found).upcomingAt(now)).orElse(false);
        Optional<UUID> manager = (upcoming
                        ? Optional.ofNullable(chosen.get(scheduleId)).filter(participants::contains)
                        : Optional.<UUID>empty())
                .or(() -> participants.stream().findFirst());
        if (manager.isEmpty()) {
            schedules.deleteById(scheduleId, ScheduleDeletion.by(userId, ScheduleDeletedVia.TEAM));
            return Optional.empty();
        }
        UUID next = manager.get();
        owners.handOver(scheduleId, userId, next, now);
        records.requestsOf(scheduleId, next).stream()
                .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                .forEach(request -> records.save(request.decided(TeamRequestStatus.CANCELED, null, now)));
        records.clearSkips(scheduleId, next);
        events.managerAssigned(team.handedOverTo(next, now), now);
        return manager;
    }

    private void leave(LockedSharing locked, UUID userId, Instant now) {
        UUID scheduleId = locked.scheduleId();
        boolean removed = locked.removeMember(userId);
        for (TeamScheduleRequest request : records.requestsOf(scheduleId, userId)) {
            boolean open = request.status() == TeamRequestStatus.PENDING
                    || (request.kind() != TeamRequestKind.RECONFIRM && request.status() == TeamRequestStatus.ACCEPTED);
            if (open) {
                records.save(request.decided(TeamRequestStatus.CANCELED, null, now));
            }
        }
        records.clearSkips(scheduleId, userId);
        if (removed) {
            afterLeaving.settle(locked.ownerId(), scheduleId);
        }
    }

    /** {@link #leave}와 같은 정리를 지운 일정에. 잠글 일정이 없어(지운 일정) 줄만 지우고 닫는다. 정산할 함께하기도 없다. */
    private void leaveDeleted(UUID scheduleId, UUID userId, Instant now) {
        members.remove(scheduleId, userId);
        for (TeamScheduleRequest request : records.requestsOf(scheduleId, userId)) {
            boolean open = request.status() == TeamRequestStatus.PENDING
                    || (request.kind() != TeamRequestKind.RECONFIRM && request.status() == TeamRequestStatus.ACCEPTED);
            if (open) {
                records.save(request.decided(TeamRequestStatus.CANCELED, null, now));
            }
        }
        records.clearSkips(scheduleId, userId);
    }

    private TeamScheduleSpan span(Schedule schedule) {
        return TeamScheduleSpan.of(
                schedule,
                schedule.recurrence() == ScheduleRecurrence.NONE
                        ? OccurrenceOverrides.none()
                        : overrides.of(schedule.id()));
    }
}

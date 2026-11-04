package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterNotesLimit;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;

import lombok.RequiredArgsConstructor;

/**
 * 근무표의 이름·장소·메모·미리 알림을 바꾼다(모임장만, 지우지 않은 근무표면 어느 상태든). 이미 만든 근무 일정에는 <b>다음 게시</b>가 앞으로
 * 근무에 옮긴다 — 게시 뒤 편집과 같은 길이다(바뀐 알림을 보내지 않는다).
 *
 * <p>비운 칸({@code null})은 그대로 둔다. 장소·메모를 지우려면 빈 글을, 미리 알림을 모두 끄려면 빈 목록을 보낸다.
 *
 * <p><b>신청 마감</b>은 신청 받기 근무표가 만드는 중이거나 신청 받는 중(마감 전)일 때만 바꾼다. 만들 때와 같은 검사 — 지금보다 뒤, 첫날
 * 0시보다 앞. 받는 중에는 앞당기든 늦추든 지금보다 뒤면 된다. 마감을 옮기면 "내일 마감돼요"는 새 마감 기준으로 다시 한 번 간다.
 *
 * <p>받는 중에 마감을 다른 값으로 옮기면 근무할 멤버(떠나지 않은, 바꾼 사람 빼고)에게 "마감이 바뀌었어요"가 간다 — 신청 시작 알림이 옛
 * 마감을 말했다. 만드는 중에는 아직 멤버에게 간 것이 없어 보내지 않고, 같은 값이면 아무것도 하지 않는다. 상태·마감 검사는 근무표 행을 잠근
 * 뒤 다시 읽은 값과 잠근 뒤의 시각으로 한다 — 마감에 닫는 정기 작업과 엇갈리지 않는다. 앱이 보낸 값 가운데 믿는 것은 검사를 지난 새 마감
 * 하나다.
 */
@RequiredArgsConstructor
public class UpdateRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterNotesLimit notesLimit;
    private final RosterRequestEvents events;
    private final Clock clock;

    /** @param requestDeadline 바꿀 신청 마감. 비면 그대로 */
    public record Changes(
            String title, String location, String notes, List<Integer> reminderMinutesBefore, Instant requestDeadline) {

        /** 신청 마감은 그대로. */
        public Changes(String title, String location, String notes, List<Integer> reminderMinutesBefore) {
            this(title, location, notes, reminderMinutesBefore, null);
        }
    }

    /**
     * @throws InvalidRosterException 이름이 비었거나 길거나, 장소·메모가 길거나, 미리 알림이 범위 밖이거나, 신청 마감이 범위 밖이거나 직접
     *     배정 근무표다
     * @throws RosterStateException 신청 마감을 바꿀 수 없는 상태다 — 다듬기 뒤({@code NOT_CHANGEABLE}), 마감이 지났다({@code
     *     REQUESTS_CLOSED})
     */
    public Roster update(UUID userId, UUID rosterId, Changes changes) {
        gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    Roster roster = locked.snapshot().roster();
                    RosterDetails before = roster.details();
                    String title = changes.title() == null ? roster.title() : Roster.titleOf(changes.title());
                    RosterDetails details = RosterDetails.validated(
                            changes.location() == null ? before.location() : changes.location(),
                            changes.notes() == null ? before.notes() : changes.notes(),
                            changes.reminderMinutesBefore() == null
                                    ? before.reminderMinutesBefore()
                                    : changes.reminderMinutesBefore(),
                            notesLimit.maxNotesFor(userId));
                    Instant now = clock.instant();
                    if (changes.requestDeadline() != null) {
                        requireDeadlineChangeable(roster, changes.requestDeadline(), now);
                        if (!changes.requestDeadline().equals(roster.requestDeadline())) {
                            locked.updateRequestDeadline(changes.requestDeadline(), now);
                            roster = roster.withRequestDeadline(changes.requestDeadline(), now);
                            rearmDueNotice(locked, roster, now);
                            if (roster.status() == RosterStatus.REQUESTING) {
                                List<UUID> recipients = workingMembersBut(locked, userId);
                                if (!recipients.isEmpty()) {
                                    events.deadlineChanged(roster, recipients);
                                }
                            }
                        }
                    }
                    Roster updated = roster.withTitleAndDetails(title, details, now);
                    locked.updateTitleAndDetails(title, details, updated.updatedAt());
                    return updated;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 마감을 옮기면 마감 하루 전 알림 표시가 비워져 새 마감에 "내일 마감돼요"가 다시 간다(알림 열쇠에 마감이 들어 같은 마감에는 두 번 가지
     * 않는다). 받는 중인데 새 마감까지 하루가 안 남았으면 신청 받기 시작과 같이 표시를 바로 적는다 — 하루 전이라는 때를 이미 지났다.
     */
    private static void rearmDueNotice(LockedRoster locked, Roster roster, Instant now) {
        if (roster.status() == RosterStatus.REQUESTING
                && !now.isBefore(roster.requestDeadline().minus(RosterRequestWindow.DUE_NOTICE))) {
            locked.markRequestsDueNotified(now);
        }
    }

    /** 지금 근무할 회원 멤버(떠나지 않은), 바꾼 사람 빼고 — 임시 멤버는 알림을 받지 않는다. */
    private static List<UUID> workingMembersBut(LockedRoster locked, UUID changedBy) {
        return locked.snapshot().members().stream()
                .filter(member -> !member.left() && !member.guest())
                .map(RosterMember::accountId)
                .filter(member -> !member.equals(changedBy))
                .toList();
    }

    private static void requireDeadlineChangeable(Roster roster, Instant deadline, Instant now) {
        if (roster.mode() != RosterMode.REQUESTS) {
            throw new InvalidRosterException(
                    Reason.REQUEST_DEADLINE_NOT_ALLOWED, "a direct roster takes no request deadline");
        }
        if (roster.status() == RosterStatus.REQUESTING && !roster.acceptingRequests(now)) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.REQUESTS_CLOSED);
        }
        if (roster.status() != RosterStatus.DRAFT && roster.status() != RosterStatus.REQUESTING) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
        }
        if (roster.timezone() == null) {
            throw new InvalidRosterException(Reason.TIMEZONE_REQUIRED, "a requests roster needs a timezone");
        }
        Roster.requireDeadline(deadline, roster.startDate(), roster.timezone(), now);
    }
}

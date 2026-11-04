package com.jaeychoi.omnime.domain.roster.request;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RunTrigger;

import lombok.RequiredArgsConstructor;

/**
 * 신청을 받는 창 — 열기·닫기·다시 알리기(모임장)와 시간이 하는 두 일(정기 작업): 마감 하루 전 알림, 마감 시각에 닫기. 닫으면 계산(대안
 * 다섯)이 저절로 실린다(Q4).
 *
 * <p><b>같은 알림은 두 번 가지 않는다</b>: 열기는 만드는 중에서 한 번뿐이고, 마감 하루 전은 근무표에 적은 표시가, 다시 알리기는 하루에 한 사람
 * 한 줄이, 닫기는 받는 중에서 한 번뿐인 상태 넘김이 막는다. 알림 열쇠가 한 번 더 막는다. 재전송 큐는 없다.
 *
 * <p>정기 작업의 일은 근무표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 값으로 판단한다 — 남이 잡고 있거나 그사이 바뀌었으면
 * 아무것도 하지 않는다.
 */
@RequiredArgsConstructor
public class RosterRequestWindow {

    /** 마감 하루 전 알림 — 마감까지 이만큼 남으면 보낸다. */
    public static final Duration DUE_NOTICE = Duration.ofHours(24);

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTeams teams;
    private final CheckRoster check;
    private final RosterRequests requests;
    private final RosterRequestEvents events;
    private final QueueRosterSolve solve;
    private final Clock clock;

    /**
     * 신청 받기 시작 — 만드는 중(DRAFT)에서 받는 중(REQUESTING)으로. 사전 점검이 모자라면 막는다(직접 배정의 다음과 같은 문). 근무할
     * 멤버(모임장 빼고)에게 알린다. 이미 받는 중이면 그대로 둔다(두 번 눌러도 알림은 한 번).
     *
     * @throws RosterStateException 직접 배정이거나 만드는 중이 아니다
     * @throws InvalidRosterException 마감이 지금보다 앞이거나 첫날 0시보다 뒤다
     * @throws com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException 사전 점검에서 모자람이 나왔다
     */
    public Roster open(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireRequestsMode(snapshot.roster());
                    if (roster.status() == RosterStatus.REQUESTING) {
                        return roster;
                    }
                    if (roster.status() != RosterStatus.DRAFT) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
                    }
                    if (roster.timezone() == null) {
                        throw new InvalidRosterException(
                                Reason.TIMEZONE_REQUIRED, "a requests roster needs a timezone");
                    }
                    Roster.requireDeadline(roster.requestDeadline(), roster.startDate(), roster.timezone(), now);
                    check.requirePrecheckPasses(snapshot);
                    locked.updateStatus(RosterStatus.REQUESTING, now);
                    if (!now.isBefore(roster.requestDeadline().minus(DUE_NOTICE))) {
                        // 마감까지 하루가 안 남았다 — 여는 알림이 마감 시각을 말하므로 "내일 마감돼요"를 또 보내지 않는다.
                        locked.markRequestsDueNotified(now);
                    }
                    Roster opened = roster.withStatus(RosterStatus.REQUESTING, now);
                    events.opened(opened, workingMembers(snapshot, team.ownerId()));
                    return opened;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 지금 근무표 만들기 — 마감 전에 닫고 대안 고르기(CHOOSING)로. 보내지 않은 사람은 모든 날이 괜찮은 것으로 본다. 닫으면 계산이 저절로
     * 실린다(Q4) — 신청 때문에 그날 칸이 모자라면 계산하지 않고 부족을 적는다(화면 4-1 ②, {@link QueueRosterSolve#autoSolve}).
     * 계산 중·실패는 근무표 상태가 아니라 마지막 계산이 말한다. 이미 닫았으면 그대로 둔다.
     *
     * @throws RosterStateException 직접 배정이거나 신청 받기를 시작하지 않았다
     */
    public Roster close(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireRequestsMode(snapshot.roster());
                    if (roster.status() == RosterStatus.CHOOSING
                            || roster.status() == RosterStatus.EDITING
                            || roster.status() == RosterStatus.PUBLISHED) {
                        return roster;
                    }
                    if (roster.status() != RosterStatus.REQUESTING) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.NOT_REQUESTING);
                    }
                    locked.updateStatus(RosterStatus.CHOOSING, now);
                    solve.autoSolve(locked.snapshot(), RunTrigger.REQUESTS_CLOSED, userId, now);
                    return roster.withStatus(RosterStatus.CHOOSING, now);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 아직 안 한 멤버에게 다시 알리기 — 받는 중이고 마감 전에만. 한 사람에게 하루(근무표 시간대의 날) 한 번이다.
     *
     * @return 이번에 알린 사람 수 — 오늘 이미 받은 사람은 세지 않는다
     * @throws RosterStateException 직접 배정이거나, 받는 중이 아니거나({@code NOT_REQUESTING}), 마감이 지났다({@code REQUESTS_CLOSED})
     */
    public int remind(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireRequestsMode(snapshot.roster());
                    if (roster.status() != RosterStatus.REQUESTING) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.NOT_REQUESTING);
                    }
                    if (!roster.acceptingRequests(now)) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.REQUESTS_CLOSED);
                    }
                    LocalDate day = LocalDate.ofInstant(now, roster.timezone());
                    Set<UUID> first = requests.markReminded(rosterId, day, notSubmitted(snapshot, team.ownerId()), now);
                    if (!first.isEmpty()) {
                        events.reminded(roster, day, first);
                    }
                    return first.size();
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 정기 작업 — 마감 시각이 지났으면 닫고 대안 고르기(CHOOSING)로: 계산을 저절로 싣거나(Q4) 신청 때문에 모자란 칸을 적는다(화면 4-1 ②).
     * 모임장에게는 계산이 끝날 때 알린다. 한 근무표에 한 번이다 — 상태 넘김이 한 번뿐이다.
     *
     * <p>끝난 모임의 근무표도 닫는다. 닫기는 새 약속을 만들지 않고 시간이 정한 상태를 맞출 뿐이다 — 건너뛰면 끝난 모임의 근무표가 "받는 중"으로
     * 남아 보기 화면이 마감을 지난 받는 중을 그리고, 삭제 대기에서 되살린 모임은 마감이 한참 지난 근무표를 받는 중으로 돌려받는다.
     *
     * @return 닫았으면 참
     */
    public boolean closeIfDue(UUID rosterId) {
        Instant now = clock.instant();
        return rosters.lockedIfFree(rosterId, locked -> {
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    if (roster.status() != RosterStatus.REQUESTING
                            || roster.requestDeadline() == null
                            || roster.requestDeadline().isAfter(now)) {
                        return false;
                    }
                    locked.updateStatus(RosterStatus.CHOOSING, now);
                    solve.autoSolve(locked.snapshot(), RunTrigger.REQUESTS_CLOSED, null, now);
                    return true;
                })
                .orElse(false);
    }

    /**
     * 정기 작업 — 마감까지 하루가 안 남았고 아직 알리지 않았으면 보내지 않은 근무할 멤버(모임장 빼고)에게 "내일 마감돼요". 근무표에 적은
     * 표시가 한 번만 보내게 한다. 끝난 모임에는 보내지 않고 표시도 적지 않는다 — 끝난 모임의 멤버는 신청을 보낼 수 없다(410). 되살린 모임이면 다음
     * 회차가 보낸다.
     *
     * @return 표시를 적었으면 참(받을 사람이 없어도)
     */
    public boolean notifyDueIfDue(UUID rosterId) {
        Instant now = clock.instant();
        return rosters.lockedIfFree(rosterId, locked -> {
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    if (!roster.acceptingRequests(now)
                            || !teams.active(roster.teamId())
                            || now.isBefore(roster.requestDeadline().minus(DUE_NOTICE))
                            || !locked.markRequestsDueNotified(now)) {
                        return false;
                    }
                    List<UUID> recipients = notSubmitted(
                            snapshot, teams.ownerOf(roster.teamId()).orElse(null));
                    if (!recipients.isEmpty()) {
                        events.due(roster, recipients);
                    }
                    return true;
                })
                .orElse(false);
    }

    private static Roster requireRequestsMode(Roster roster) {
        if (roster.mode() != RosterMode.REQUESTS) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_REQUESTS_MODE);
        }
        return roster;
    }

    /** 지금 근무할 멤버(떠나지 않은), 모임장 빼고 — 알림을 받을 회원 번호. */
    private static List<UUID> workingMembers(RosterSnapshot snapshot, UUID ownerId) {
        return working(snapshot, ownerId).map(RosterMember::accountId).toList();
    }

    /** 지금 근무할 멤버 중 신청을 보내지 않은 사람(모임장 빼고) — 알림을 받을 회원 번호. 신청은 근무 멤버 번호로 찾는다. */
    private List<UUID> notSubmitted(RosterSnapshot snapshot, UUID ownerId) {
        SubmittedRequests received = requests.all(snapshot.roster().id());
        return working(snapshot, ownerId)
                .filter(member -> received.of(member.memberId())
                        .map(request -> !request.submitted())
                        .orElse(true))
                .map(RosterMember::accountId)
                .toList();
    }

    /** 알림을 받을 근무할 멤버 — 떠나지 않은 회원 멤버, 모임장 빼고. 임시 멤버는 알림·다시 알리기를 받지 않는다(모임장이 대신 입력한다). */
    private static Stream<RosterMember> working(RosterSnapshot snapshot, UUID ownerId) {
        return snapshot.members().stream()
                .filter(member -> !member.left() && !member.guest())
                .filter(member -> !member.isAccount(ownerId));
    }
}

package com.jaeychoi.omnime.domain.roster.request;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 멤버의 신청(화면 3절) — 보고, 통째로 보낸다. <b>서버는 앱을 믿지 않는다</b>: 보낼 때마다 잠근 근무표로 근무할 멤버인지, 받는 중이고 마감
 * 전인지, 날짜가 기간 안이고 한 날에 하나인지, 원해요가 있는 근무 시간대인지, 수가 근무 규칙의 상한 안인지 다시 본다.
 *
 * <p><b>보이는 사람</b>: 그 근무표의 근무할 멤버(떠나지 않은, 모임장도 근무하면)만, 신청 받기 근무표가 신청을 연 뒤(받는 중·고르기·다듬기·
 * 게시)에만. 그 밖에는 근무표가 없는 것과 같다(404) — 근무하지 않는 모임 멤버도 마찬가지다.
 */
@RequiredArgsConstructor
public class SubmitRosterRequest {

    /** 하고 싶은 말의 길이(글자). */
    public static final int MAX_NOTE_LENGTH = 200;

    private final Rosters rosters;
    private final RosterTeams teams;
    private final RosterRequests requests;
    private final Clock clock;

    /** @throws RosterNotFoundException 보이지 않는다 */
    public RequestSheet view(UUID userId, UUID rosterId) {
        RosterSnapshot snapshot = visible(userId, rosterId);
        Roster roster = snapshot.roster();
        UUID memberId = requireVisible(snapshot, userId).memberId();
        return new RequestSheet(
                roster,
                RequestLimits.of(roster.rules(), roster.days()),
                requests.find(rosterId, memberId).orElse(MemberRequest.empty(memberId)),
                roster.acceptingRequests(clock.instant()));
    }

    /**
     * 신청을 통째로 바꾼다. 보낸 때가 적힌다.
     *
     * <p>끝난 모임에서는 보내지 못한다 — 보기는 그대로다. 잠근 뒤 모임을 한 번 더 본다(그사이 끝났을 수 있다).
     *
     * @throws RosterNotFoundException 보이지 않는다
     * @throws RosterStateException 마감됐다({@code REQUESTS_CLOSED})
     * @throws InvalidRosterException 날짜·근무·수·말이 규칙 밖이다
     * @throws RuntimeException 모임이 끝났다(모임 쪽 예외 그대로, 410)
     */
    public RequestSheet submit(UUID userId, UUID rosterId, RequestInput input) {
        UUID teamId = visible(userId, rosterId).roster().teamId();
        teams.requireActiveMember(userId, teamId);
        return rosters.locked(rosterId, locked -> {
                    teams.requireActiveMember(userId, teamId);
                    RosterSnapshot snapshot = locked.snapshot();
                    RosterMember member = requireVisible(snapshot, userId);
                    return write(snapshot.roster(), member, input);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 모임장이 임시 멤버의 신청을 대신 입력한다(화면 5-3·Q2) — 멤버가 보내는 신청과 같은 입력·검사이고, 받는 중이고 마감 전에만. 임시 멤버에게만
     * 한다(회원 멤버는 자기가 보낸다). 대신 입력하지 않은 임시 멤버는 보내지 않은 사람처럼 모든 날이 괜찮은 것으로 계산한다.
     *
     * @param memberId 임시 멤버의 근무 멤버 번호
     * @throws RosterNotFoundException 근무표가 없다
     * @throws RosterStateException 신청 받기 근무표가 아니다({@code NOT_REQUESTS_MODE}), 마감됐거나 받는 중이 아니다({@code REQUESTS_CLOSED})
     * @throws InvalidRosterException 지금 근무하는 이 근무표의 멤버가 아니거나({@code NOT_ROSTER_MEMBER}) 임시 멤버가 아니다({@code NOT_GUEST}),
     *     날짜·근무·수·말이 규칙 밖이다
     * @throws RuntimeException 모임장이 아니거나 모임이 끝났다(모임 쪽 예외 그대로)
     */
    public RequestSheet submitForGuest(UUID ownerId, UUID rosterId, UUID memberId, RequestInput input) {
        Roster found = rosters.find(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        teams.requireActiveOwner(ownerId, found.teamId());
        return rosters.locked(rosterId, locked -> {
                    teams.requireActiveOwner(ownerId, found.teamId());
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    if (roster.mode() != RosterMode.REQUESTS) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.NOT_REQUESTS_MODE);
                    }
                    RosterMember member = snapshot.member(memberId)
                            .filter(row -> !row.left())
                            .orElseThrow(() -> new InvalidRosterException(
                                    Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
                    if (!member.guest()) {
                        throw new InvalidRosterException(
                                Reason.NOT_GUEST, "only a guest's request is entered by the owner");
                    }
                    return write(roster, member, input);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** 받는 중이고 마감 전인지 보고 신청을 통째로 바꾼다. 잠근 근무표로 부른다. */
    private RequestSheet write(Roster roster, RosterMember member, RequestInput input) {
        Instant now = clock.instant();
        if (!roster.acceptingRequests(now)) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.REQUESTS_CLOSED);
        }
        RequestLimits limits = RequestLimits.of(roster.rules(), roster.days());
        MemberRequest request = new MemberRequest(
                member.memberId(),
                daysOf(roster, input.days(), limits),
                desiredOf(roster, input.desiredShiftCount()),
                noteOf(input.note()),
                now);
        requests.replace(roster.id(), request, now);
        return new RequestSheet(roster, limits, request, true);
    }

    private RosterSnapshot visible(UUID userId, UUID rosterId) {
        Roster roster = rosters.find(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        teams.requireMember(userId, roster.teamId());
        RosterSnapshot snapshot = rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        requireVisible(snapshot, userId);
        return snapshot;
    }

    /** 이 회원이 신청을 볼 수 있는 근무할 멤버인가. @return 그 멤버 줄 */
    private static RosterMember requireVisible(RosterSnapshot snapshot, UUID userId) {
        Roster roster = snapshot.roster();
        RosterMember member =
                snapshot.memberOf(userId).filter(row -> !row.left()).orElse(null);
        if (member == null || roster.mode() != RosterMode.REQUESTS || roster.status() == RosterStatus.DRAFT) {
            throw new RosterNotFoundException(roster.id());
        }
        return member;
    }

    private static List<RequestDay> daysOf(Roster roster, List<RequestDay> days, RequestLimits limits) {
        Set<LocalDate> seen = new HashSet<>();
        List<RequestDay> accepted = new ArrayList<>();
        for (RequestDay day : days) {
            if (day == null || day.kind() == null) {
                throw new InvalidRosterException(Reason.INVALID_REQUEST, "a request day needs a kind");
            }
            if (day.date() == null || !roster.contains(day.date())) {
                throw new InvalidRosterException(Reason.DATE_OUTSIDE_PERIOD, "date is outside the roster period");
            }
            if (!seen.add(day.date())) {
                throw new InvalidRosterException(Reason.DUPLICATE_CELL, "the same day appears twice");
            }
            boolean wish = day.kind() == RequestKind.SHIFT_WISH;
            boolean knownShift = day.shiftId() != null
                    && roster.rules().shifts().stream()
                            .anyMatch(shift -> shift.id().equals(day.shiftId()));
            if (wish ? !knownShift : day.shiftId() != null) {
                throw new InvalidRosterException(Reason.UNKNOWN_SHIFT, "unknown shift");
            }
            accepted.add(day);
        }
        long offWishes = accepted.stream()
                .filter(day -> day.kind() == RequestKind.OFF_WISH)
                .count();
        if (offWishes > limits.maxOffWishes()) {
            throw new InvalidRosterException(Reason.TOO_MANY_OFF_WISHES, "too many off wishes", limits.maxOffWishes());
        }
        long unavailable = accepted.stream()
                .filter(day -> day.kind() == RequestKind.UNAVAILABLE)
                .count();
        if (unavailable > limits.maxUnavailable()) {
            throw new InvalidRosterException(
                    Reason.TOO_MANY_UNAVAILABLE, "too many unavailable days", limits.maxUnavailable());
        }
        accepted.sort(Comparator.comparing(RequestDay::date));
        return accepted;
    }

    private static Integer desiredOf(Roster roster, Integer desired) {
        if (desired != null && (desired < 0 || desired > roster.days())) {
            throw new InvalidRosterException(
                    Reason.INVALID_DESIRED_SHIFT_COUNT, "desired shift count is out of range", roster.days());
        }
        return desired;
    }

    private static String noteOf(String note) {
        String stripped = note == null ? null : note.strip();
        if (stripped == null || stripped.isEmpty()) {
            return null;
        }
        if (stripped.codePointCount(0, stripped.length()) > MAX_NOTE_LENGTH) {
            throw new InvalidRosterException(Reason.REQUEST_NOTE_TOO_LONG, "request note is too long", MAX_NOTE_LENGTH);
        }
        return stripped;
    }
}

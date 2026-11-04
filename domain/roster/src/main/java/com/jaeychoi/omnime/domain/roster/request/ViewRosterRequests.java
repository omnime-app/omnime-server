package com.jaeychoi.omnime.domain.roster.request;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;

import lombok.RequiredArgsConstructor;

/** 모임장의 신청 현황과 한 사람의 신청(Q7 — 남의 신청은 모임장만 본다). 이름은 {@code app:api}가 모임장으로 보는 눈으로 싣는다. */
@RequiredArgsConstructor
public class ViewRosterRequests {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterRequests requests;
    private final Clock clock;

    /** 지금 근무할 멤버마다 신청. @throws RosterStateException 직접 배정 근무표다 */
    public RequestStatus status(UUID userId, UUID rosterId) {
        RosterSnapshot snapshot = ownerSnapshot(userId, rosterId);
        SubmittedRequests received = requests.all(rosterId);
        Roster roster = snapshot.roster();
        List<RosterMember> working =
                snapshot.members().stream().filter(member -> !member.left()).toList();
        return new RequestStatus(
                roster,
                roster.acceptingRequests(clock.instant()),
                working.stream()
                        .map(RosterMember::memberId)
                        .map(memberId -> received.of(memberId).orElse(MemberRequest.empty(memberId)))
                        .toList(),
                working);
    }

    /**
     * @param targetUserId 볼 사람의 회원 번호. 임시 멤버면 근무 멤버 번호(대신 입력 화면이 지금 신청을 읽는다)
     * @throws InvalidRosterException 그 사람이 이 근무표의 근무할 멤버가 아니다
     */
    public MemberRequest of(UUID userId, UUID rosterId, UUID targetUserId) {
        RosterSnapshot snapshot = ownerSnapshot(userId, rosterId);
        UUID memberId = snapshot.personOf(targetUserId)
                .map(RosterMember::memberId)
                .orElseThrow(() -> new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
        return requests.find(rosterId, memberId).orElse(MemberRequest.empty(memberId));
    }

    private RosterSnapshot ownerSnapshot(UUID userId, UUID rosterId) {
        gate.readable(userId, rosterId);
        RosterSnapshot snapshot = rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        Roster roster = snapshot.roster();
        if (roster.mode() != RosterMode.REQUESTS) {
            throw new RosterStateException(rosterId, roster.status(), RosterStateException.Reason.NOT_REQUESTS_MODE);
        }
        return snapshot;
    }
}

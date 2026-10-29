package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 근무할 멤버 넣고 빼기 — 다시 만들지 않고(화면 5절). 만드는 중과 다듬기에서 된다. 다듬기에서 넣은 사람은 "나중에 들어옴"이고, 빼면
 * 그 사람의 다듬기 칸이 빈 칸이 된다(부족 경고로).
 *
 * <p>상한(S7)은 근무표 행을 잠근 채 센다 — 동시에 넣은 두 사람이 한도를 넘지 않게.
 */
@RequiredArgsConstructor
public class EditRosterMembers {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterLimits limits;
    private final Clock clock;

    /** 넣거나 바꾼다. 이미 있는 멤버면 포지션·한 주 최대만 바꾸고 들어온 때는 그대로 둔다. */
    public RosterMember put(UUID userId, UUID rosterId, MemberInput input) {
        RosterTeam team = gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterInputs inputs = new RosterInputs(roster, limits);
                    RosterMember existing = snapshot.members().stream()
                            .filter(member -> member.userId().equals(input.userId()))
                            .findFirst()
                            .orElse(null);
                    MemberJoin joined = existing != null
                            ? existing.joined()
                            : roster.status() == RosterStatus.DRAFT ? MemberJoin.START : MemberJoin.ADDED_LATER;
                    RosterMember member = inputs.member(team, input, joined);
                    if (existing == null) {
                        inputs.requireWithinLimits(snapshot.members().size() + 1);
                    }
                    locked.saveMember(member, now);
                    return member;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** @throws InvalidRosterException 근무할 멤버가 아니다 */
    public void remove(UUID userId, UUID rosterId, UUID memberId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        rosters.locked(rosterId, locked -> {
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    if (snapshot.members().stream()
                            .noneMatch(member -> member.userId().equals(memberId))) {
                        throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
                    }
                    locked.removeMember(memberId, roster.draftRevision(), now);
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    static Roster requireChangeable(Roster roster) {
        if (roster.status() != RosterStatus.DRAFT && roster.status() != RosterStatus.EDITING) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
        }
        return roster;
    }
}

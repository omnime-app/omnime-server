package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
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
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;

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
    private final RosterCalendar calendar;
    private final RosterEvents events;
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

    /**
     * 뺀다. 게시된 근무표면 <b>그 사람의 앞으로의 근무를 바로 캘린더에서 지우고</b> "빠졌어요"를 알린다 — 근무표에서 빠진 순간부터 근무표를
     * 못 보는데 캘린더에만 남으면 안 된다. 지난 근무는 남긴다(그날 일했다). 알림 열쇠는 다음 게시 revision의 것이라 그 revision을 게시할 때
     * 같은 사람에게 다시 가지 않는다.
     *
     * @throws InvalidRosterException 근무할 멤버가 아니다
     */
    public void remove(UUID userId, UUID rosterId, UUID memberId) {
        RosterTeam team = gate.writable(userId, rosterId);
        Instant now = clock.instant();
        rosters.locked(rosterId, locked -> {
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    if (snapshot.members().stream()
                            .noneMatch(member -> member.userId().equals(memberId))) {
                        throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
                    }
                    locked.removeMember(memberId, roster.draftRevision(), now);
                    if (roster.isPublished()) {
                        leavePublished(locked, roster, team, userId, memberId, now);
                    }
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    private void leavePublished(
            LockedRoster locked, Roster roster, RosterTeam team, UUID actor, UUID memberId, Instant now) {
        List<LinkedCell> mine = locked.linkedCells(roster.publishedRevision()).stream()
                .filter(linked -> linked.cell().userId().equals(memberId))
                .toList();
        if (mine.isEmpty()) {
            return;
        }
        mine.stream()
                .filter(linked -> linked.scheduleId() != null)
                .filter(linked -> ShiftEntry.of(roster, linked.cell(), roster.timezone())
                        .startAt()
                        .toInstant()
                        .isAfter(now))
                .forEach(linked -> calendar.remove(linked.scheduleId(), actor));
        if (!memberId.equals(actor) && team.memberIds().contains(memberId)) {
            events.announce(new RosterAnnouncement(
                    roster.id(),
                    roster.teamId(),
                    roster.title(),
                    roster.draftRevision(),
                    actor,
                    List.of(new RosterNotice(memberId, RosterNotice.Kind.REMOVED, 0, List.of()))));
        }
    }

    /** 만드는 중·다듬기·게시 뒤 편집. */
    static Roster requireChangeable(Roster roster) {
        if (roster.status() != RosterStatus.DRAFT
                && roster.status() != RosterStatus.EDITING
                && roster.status() != RosterStatus.PUBLISHED) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
        }
        return roster;
    }
}

package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LeftReason;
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
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.publish.RosterAnnouncement;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterMemberLeft;
import com.jaeychoi.omnime.domain.roster.publish.RosterNotice;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 근무할 멤버 넣고 빼기 — 다시 만들지 않고(화면 5절). 만드는 중과 다듬기에서 된다. 다듬기에서 넣은 사람은 "나중에 들어옴"이고, 빼면
 * 그 사람의 다듬기 칸이 빈 칸이 된다(부족 경고로).
 *
 * <p>상한(S7)은 근무표 행을 잠근 채 센다 — 동시에 넣은 두 사람이 한도를 넘지 않게.
 *
 * <p>게시된 근무표에서 빠지거나 모임을 떠난 사람이 걸린 열린 근무 바꾸기는 같은 잠금 안에서 STALE로 닫는다.
 */
@RequiredArgsConstructor
public class EditRosterMembers {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTemplates templates;
    private final RosterLimits limits;
    private final RosterCalendar calendar;
    private final RosterEvents events;
    private final CloseStaleRosterSwaps staleSwaps;
    private final Clock clock;

    /**
     * 넣거나 바꾼다. 이미 있는 멤버면 포지션·한 주 최대만 바꾸고 들어온 때는 그대로 둔다. 모임을 떠나 "탈퇴한 멤버"로 남은 줄이면 되살린다 — 다시
     * 들어온 사람이라 다음 게시에 "근무표가 올라왔어요"를 받는다. 상한은 지금 근무하는 멤버로 센다.
     *
     * <p>새로 든 사람(처음이거나 빠진 줄을 되살림)이면 근무표의 근무 규칙(지금 판)에서 그 사람이 든 짝을 다시 담는다 — 상대도 이 근무표의 지금
     * 근무할 회원 멤버인 짝만, 이미 같은 짝이 있으면 하나로, 짝 상한까지({@link #copyTemplatePairs}). 근무 규칙을 지웠으면 담지 않는다.
     */
    public RosterMember put(UUID userId, UUID rosterId, MemberInput input) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterInputs inputs = new RosterInputs(roster, limits);
                    RosterMember existing = snapshot.memberOf(input.userId()).orElse(null);
                    MemberJoin joined = existing != null
                            ? existing.joined()
                            : roster.status() == RosterStatus.DRAFT ? MemberJoin.START : MemberJoin.ADDED_LATER;
                    RosterMember member = inputs.member(team, input, joined, existing);
                    if (existing == null || existing.left()) {
                        long active = snapshot.members().stream()
                                .filter(row -> !row.left())
                                .count();
                        inputs.requireWithinLimits((int) active + 1);
                    }
                    locked.saveMember(member, now);
                    if (existing == null || existing.left()) {
                        copyTemplatePairs(templates, locked, roster, member, now);
                    }
                    return member;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 뺀다. 게시 전이면 줄과 그 사람의 다듬기 칸을 지운다.
     *
     * <p>게시된 적이 있는 근무표면 <b>지난날은 남긴다</b>(사용자 10-30 "지난날은 수정되면 안 된다") — 모임을 떠난 사람처럼({@link #departTeam})
     * 줄을 빠진 표시(까닭 REMOVED — 이름은 그대로 보이고 "근무표에서 빠짐")와 함께 남기고 다듬기의 오늘(근무표 시간대) 이후 칸만 비운다. 지난 근무는 게시된 표와 캘린더에 그대로다(그날 일했다). 이미 빠진
     * 줄이면 아무것도 하지 않는다. 그리고 <b>그 사람의 앞으로의 근무를 바로 캘린더에서 지우고</b> "빠졌어요"를 알린다 — 근무표에서 빠진 순간부터
     * 근무표를 못 보는데 캘린더에만 남으면 안 된다. 알림 열쇠는 다음 게시 revision의 것이라 그 revision을 게시할 때 같은 사람에게 다시 가지 않는다.
     *
     * @param targetUserId 뺄 사람의 회원 번호
     * @throws InvalidRosterException 근무할 멤버가 아니다
     */
    public void remove(UUID userId, UUID rosterId, UUID targetUserId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterMember row = snapshot.memberOf(targetUserId)
                            .orElseThrow(() -> new InvalidRosterException(
                                    Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
                    removeRow(locked, roster, team, userId, row, now);
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 임시 멤버를 넣는다(모임장만, 회원 멤버 넣기와 같은 상태에서 — 신청을 받는 동안·계산 중에는 막는다). 근무표 상한에 회원 멤버와 함께 들고, 모임
     * 멤버 한도에는 들지 않는다(화면 Q3). 이름은 이 근무표의 임시 멤버끼리 겹치지 않는다.
     *
     * @throws InvalidRosterException 이름·포지션·한 주 최대가 규칙 밖이거나, 이름이 겹치거나, 상한을 넘는다
     */
    public RosterMember addGuest(UUID userId, UUID rosterId, GuestInput input) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterInputs inputs = new RosterInputs(roster, limits);
                    // 게시된 근무표에서 뺀 같은 이름의 임시 멤버가 빠진 줄로 남아 있으면 그 줄을 되살린다(회원 멤버 다시 넣기와 같다).
                    String name = RosterMember.guestNameOf(input.name());
                    RosterMember revived = snapshot.guests().stream()
                            .filter(row -> row.left() && row.guestName().equals(name))
                            .findFirst()
                            .orElse(null);
                    MemberJoin joined = revived != null
                            ? revived.joined()
                            : roster.status() == RosterStatus.DRAFT ? MemberJoin.START : MemberJoin.ADDED_LATER;
                    RosterMember guest = inputs.guest(input, joined, revived, snapshot.members());
                    long active = snapshot.members().stream()
                            .filter(row -> !row.left())
                            .count();
                    inputs.requireWithinLimits((int) active + 1);
                    locked.saveMember(guest, now);
                    return guest;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 임시 멤버의 이름·포지션·한 주 최대를 바꾼다. 들어온 때는 그대로다.
     *
     * @param memberId 임시 멤버의 근무 멤버 번호
     * @throws InvalidRosterException 지금 근무하는 임시 멤버가 아니거나({@code NOT_ROSTER_MEMBER}·{@code NOT_GUEST}) 입력이 규칙 밖이다
     */
    public RosterMember editGuest(UUID userId, UUID rosterId, UUID memberId, GuestInput input) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterMember existing = activeGuest(snapshot, memberId);
                    RosterMember guest = new RosterInputs(roster, limits)
                            .guest(input, existing.joined(), existing, snapshot.members());
                    locked.saveMember(guest, now);
                    return guest;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 임시 멤버를 뺀다 — 회원 멤버 빼기({@link #remove})와 같은 길이다. 게시 전이면 줄·칸·신청·그 사람이 든 짝이 사라지고, 게시된 적이 있으면 빠진
     * 줄(이름 그대로 "근무표에서 빠짐")로 남아 지난 칸만 남는다. 임시 멤버에게는 캘린더 일정·알림·근무 바꾸기가 없어 정리할 것이 없다.
     *
     * @param memberId 임시 멤버의 근무 멤버 번호
     * @throws InvalidRosterException 이 근무표의 임시 멤버가 아니다
     */
    public void removeGuest(UUID userId, UUID rosterId, UUID memberId) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    RosterMember row = guestRow(snapshot, memberId);
                    removeRow(locked, roster, team, userId, row, now);
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 임시 멤버가 든 짝을 통째로 바꾼다(화면 5-6 — 근무 짝 목록에 섞여 보이고 이 근무표에만 저장된다). 회원끼리 짝은 그대로 두고 근무 규칙에서
     * 정한다 — 여기서 보낸 짝에 임시 멤버가 없으면 막는다. 사람은 회원 번호 또는 근무 멤버 번호로, 지금 근무할 멤버만 가리킨다. 회원끼리 짝 뒤에
     * 보낸 차례대로 붙고, 합쳐 짝 상한 안이어야 한다.
     *
     * @return 바꾼 뒤 근무표의 짝 전부(근무 멤버 번호)
     * @throws InvalidRosterException 가리킨 사람이 근무할 멤버가 아니다
     * @throws com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException 짝이 맞지 않거나({@code INVALID_PAIR}) 너무 많다
     *     ({@code TOO_MANY_PAIRS})
     */
    public List<Pair> replaceGuestPairs(UUID userId, UUID rosterId, List<GuestPairInput> inputs) {
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireChangeable(snapshot.roster());
                    List<RosterMember> working = snapshot.members().stream()
                            .filter(member -> !member.left())
                            .toList();
                    Set<UUID> guests = snapshot.guests().stream()
                            .map(RosterMember::memberId)
                            .collect(Collectors.toSet());
                    List<Pair> pairs = new ArrayList<>(roster.rules().pairs().stream()
                            .filter(pair -> !guests.contains(pair.first()) && !guests.contains(pair.second()))
                            .toList());
                    inputs.forEach(input -> pairs.add(RosterInputs.guestPair(input, working)));
                    List<Pair> checked = roster.rules().withPairs(pairs).pairs();
                    locked.replacePairs(checked, now);
                    return checked;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** 이 근무표의 임시 멤버 줄(빠진 줄 포함). */
    private static RosterMember guestRow(RosterSnapshot snapshot, UUID memberId) {
        RosterMember row = snapshot.member(memberId)
                .orElseThrow(() -> new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
        if (!row.guest()) {
            throw new InvalidRosterException(Reason.NOT_GUEST, "not a guest of this roster");
        }
        return row;
    }

    /** 지금 근무하는 임시 멤버 줄 — 빠진 줄은 고치지 않는다. */
    private static RosterMember activeGuest(RosterSnapshot snapshot, UUID memberId) {
        RosterMember row = guestRow(snapshot, memberId);
        if (row.left()) {
            throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
        }
        return row;
    }

    /** 멤버 줄 하나를 뺀다 — 게시 전이면 지우고, 게시된 적이 있으면 빠진 줄로 남긴다({@link #remove}). */
    private void removeRow(
            LockedRoster locked, Roster roster, RosterTeam team, UUID actor, RosterMember row, Instant now) {
        if (!roster.isPublished()) {
            locked.removeMember(row.memberId(), roster.draftRevision(), now);
            return;
        }
        if (row.left()) {
            return;
        }
        locked.markLeft(
                row.memberId(), roster.draftRevision(), roster.firstChangeableDay(now), LeftReason.REMOVED, now);
        if (row.guest()) {
            // 임시 멤버의 칸에는 캘린더 일정이 없고, 근무 바꾸기·알림을 받을 사람도 없다.
            return;
        }
        staleSwaps.memberLeft(roster, row.accountId(), now);
        leavePublished(locked, roster, team, actor, row, now);
    }

    /**
     * 모임을 떠난 사람(나가기·내보내기·되살릴 때 빠짐·차단으로 떠남·탈퇴)을 그 모임의 근무표에 <b>"탈퇴한 멤버"로 남긴다</b>(화면 6절). 모임
     * 쪽이 모임을 잠근 트랜잭션 안에서 모임 일정 정리보다 먼저 부른다 — 잠금 차례는 모임 → 근무표 → 일정이다.
     *
     * <ul>
     *   <li>줄은 남고(떠난 때와 까닭 TEAM_LEFT를 적는다) 지난 칸도 남는다. 다듬기의 오늘(근무하는 곳의 날) 이후 칸은 비워져 부족 경고로
     *       보인다. 모임장이 이미 뺀 줄(REMOVED)이면 까닭만 TEAM_LEFT로 바꾼다 — 이제 이름 없는 "탈퇴한 멤버"다.
     *   <li>게시된 근무표의 앞으로 근무 일정은 근무표가 지운다(모임장이 빼는 것과 같다). 남은 지난 근무 일정은 뒤이은 모임 일정 정리가 넘길 사람
     *       없는 모임 일정으로 지운다.
     *   <li>빈 근무가 생기면 모임장에게 한 번 알린다(이름은 모임장이라 그대로). 떠난 사람에게는 알리지 않는다.
     * </ul>
     *
     * @return 이 사람을 "탈퇴한 멤버"로 남긴 근무표 수
     */
    public int departTeam(UUID teamId, UUID userId) {
        Instant now = clock.instant();
        int marked = 0;
        for (RosterSummary summary : rosters.listByTeam(teamId)) {
            boolean left = rosters.locked(summary.roster().id(), locked -> {
                        RosterSnapshot snapshot = locked.snapshot();
                        RosterMember row = snapshot.memberOf(userId).orElse(null);
                        if (row == null) {
                            return false;
                        }
                        if (row.removed()) {
                            // 모임장이 뺀 뒤 모임을 떠났다 — 이제 "탈퇴한 멤버"다. 칸은 뺄 때 이미 비웠다.
                            locked.markRemovedRowTeamLeft(row.memberId());
                            return false;
                        }
                        if (row.left()) {
                            return false;
                        }
                        Roster roster = snapshot.roster();
                        LocalDate today = LocalDate.ofInstant(
                                now, roster.timezone() == null ? ZoneOffset.UTC : roster.timezone());
                        int emptied = locked.markLeft(
                                row.memberId(), roster.draftRevision(), today, LeftReason.TEAM_LEFT, now);
                        staleSwaps.memberLeft(roster, userId, now);
                        if (roster.isPublished()) {
                            removeUpcomingShifts(locked, roster, row.memberId(), userId, now);
                        }
                        if (emptied > 0) {
                            events.memberLeft(new RosterMemberLeft(
                                    roster.id(), roster.teamId(), roster.title(), userId, emptied));
                        }
                        return true;
                    })
                    .orElse(false);
            marked += left ? 1 : 0;
        }
        return marked;
    }

    private void leavePublished(
            LockedRoster locked, Roster roster, RosterTeam team, UUID actor, RosterMember member, Instant now) {
        if (removeUpcomingShifts(locked, roster, member.memberId(), actor, now) == 0) {
            return;
        }
        UUID userId = member.accountId();
        if (!userId.equals(actor) && team.memberIds().contains(userId)) {
            events.announce(new RosterAnnouncement(
                    roster.id(),
                    roster.teamId(),
                    roster.title(),
                    roster.draftRevision(),
                    actor,
                    List.of(new RosterNotice(userId, RosterNotice.Kind.REMOVED, 0, List.of()))));
        }
    }

    /** 게시된 revision에서 이 사람(근무 멤버 번호)의 앞으로 근무를 지운다. @return 게시된 revision에 있던 이 사람의 칸 수 */
    private int removeUpcomingShifts(LockedRoster locked, Roster roster, UUID memberId, UUID by, Instant now) {
        UUID ownerId = locked.snapshot().accountOf(memberId).orElseThrow();
        List<LinkedCell> mine = locked.linkedCells(roster.publishedRevision()).stream()
                .filter(linked -> linked.cell().memberId().equals(memberId))
                .toList();
        mine.stream()
                .filter(linked -> linked.scheduleId() != null)
                .filter(linked -> ShiftEntry.of(roster, linked.cell(), ownerId, roster.timezone())
                        .startAt()
                        .toInstant()
                        .isAfter(now))
                .forEach(linked -> calendar.remove(linked.scheduleId(), by));
        return mine.size();
    }

    /**
     * 근무표를 만들 때 근무 규칙의 짝은 둘 다 근무할 멤버인 것만 담긴다 — 나중에 든 사람의 짝은 그때 빠졌다. 근무 규칙의 지금 판에서 그 사람이 든 짝 중
     * 상대도 지금 근무할 회원 멤버인 것을 근무 멤버 번호로 옮겨 뒤에 붙인다. 같은 두 사람·같은 종류의 짝이 이미 있으면 건너뛰고, 짝 상한
     * ({@link RuleBook#MAX_PAIRS})에서 멈춘다. 임시 멤버를 회원으로 전환할 때({@link ConvertRosterGuest})도 같은 길이다.
     */
    static void copyTemplatePairs(
            RosterTemplates templates, LockedRoster locked, Roster roster, RosterMember added, Instant now) {
        if (added.accountId() == null || roster.templateId() == null) {
            return;
        }
        Optional<RosterTemplate> template = templates.find(roster.teamId(), roster.templateId());
        if (template.isEmpty()) {
            return;
        }
        List<RosterMember> working = locked.snapshot().members().stream()
                .filter(member -> !member.left())
                .toList();
        List<Pair> pairs = new ArrayList<>(roster.rules().pairs());
        int before = pairs.size();
        for (Pair pair : template.get().body().pairs()) {
            if (pairs.size() >= RuleBook.MAX_PAIRS) {
                break;
            }
            if (!pair.involves(added.accountId())) {
                continue;
            }
            pair.toMembers(working)
                    .filter(copied -> pairs.stream().noneMatch(kept -> kept.samePeopleAs(copied)))
                    .ifPresent(pairs::add);
        }
        if (pairs.size() > before) {
            locked.replacePairs(roster.rules().withPairs(pairs).pairs(), now);
        }
    }

    /**
     * 만드는 중·다듬기·게시 뒤 편집, 그리고 대안 고르기(신청을 닫은 뒤) — 신청 때문에 부족한 칸을 멤버를 더하거나 그날 인원을 줄여 푼다(화면 4-1
     * ②). 신청을 받는 중에는 바꾸지 않는다.
     */
    static Roster requireChangeable(Roster roster) {
        if (roster.status() != RosterStatus.DRAFT
                && roster.status() != RosterStatus.EDITING
                && roster.status() != RosterStatus.PUBLISHED
                && roster.status() != RosterStatus.CHOOSING) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
        }
        return roster;
    }
}

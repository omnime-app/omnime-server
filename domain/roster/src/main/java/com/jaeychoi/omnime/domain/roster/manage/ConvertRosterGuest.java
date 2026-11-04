package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.publish.RosterGuestConverted;
import com.jaeychoi.omnime.domain.roster.publish.ShiftEntry;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 임시 멤버를 회원으로 전환한다(임시 멤버 서버 3, 설계 3절 — 한 트랜잭션). 근무 멤버 번호는 그대로 두고 곁 표 줄만 바꾼다 — 임시 멤버 줄을
 * 지우고 같은 번호로 회원 줄을 넣는다. 칸·신청·짝·포지션·대안은 근무 멤버 번호라 고칠 줄이 없다. 임시 멤버 이름은 사라지고 그 뒤로는 보통 회원
 * 멤버다(신청 알림·미신청 수·근무 바꾸기·물어보기에 든다).
 *
 * <ul>
 *   <li><b>막기</b> — 모임장만, 지금 근무하는 임시 멤버만, 근무표 마지막 날까지(신청 받는 중 포함, S3), 계산이 대기·실행 중이면 안 된다(S4).
 *       대상은 지금 모임 멤버이고 이 근무표에 아직 없는 사람(빠진 줄 포함 — 회원 줄은 근무표마다 회원 하나다)이다. 근무표에 멤버를 넣을 때처럼
 *       차단 관계는 보지 않는다.
 *   <li><b>다시 셈</b> — 전환하면 대상 회원의 게시된 앞뒤 근무표가 이어 세어진다. 새로 생기는 어김(허용되지 않은 것)의 수가 확인 창이 본 수와
 *       다르면 지금 어김과 함께 막는다. 같으면 전환하고 그 어김이 든 칸에 "조건 어김"(forced) 표시를 남긴다(Q7, 조건 무시하고 추가와 같다).
 *   <li><b>게시된 근무표</b> — 게시본의 오늘(근무표 시간대, 바꿀 수 있는 첫날 {@link Roster#firstChangeableDay}) 이후 칸만 그 회원의 캘린더에
 *       근무 일정을 만들고 한 번 알린다(S5·Q5·Q6). 지난 칸은 일정·알림 없이 그 회원의 기록이 될 뿐이다. 게시 전이면 일정·알림이 없다.
 *   <li><b>근무 짝</b> — 근무표의 근무 규칙(지금 판)에서 그 회원이 든 짝 중 상대도 지금 근무할 회원 멤버인 것을 다시 담는다(멤버 넣기와 같다).
 *   <li><b>다시 하기</b> — 같은 요청이 다시 오면(그 근무 멤버가 이미 그 회원이다) 아무것도 하지 않고 지금 근무표로 끝난다. 알림 열쇠도
 *       근무표 × 근무 멤버라 두 번 가지 않는다.
 * </ul>
 */
@RequiredArgsConstructor
public class ConvertRosterGuest {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTemplates templates;
    private final CheckRoster check;
    private final RosterSolveRuns runs;
    private final RosterCalendar calendar;
    private final RosterEvents events;
    private final Clock clock;

    /**
     * 전환해 보면 — 쓰지 않는다. 확인 창(앱·Omni 카드)이 보여 줄 수.
     *
     * @param published 게시된 근무표다 — 오늘 이후 칸에 캘린더 일정·알림이 간다
     * @param upcomingShifts 오늘 이후 칸 수(게시 전이면 이 사람의 칸 전부)
     * @param pastShifts 이전 칸 수 — 기록으로 함께 옮긴다(게시 전이면 0)
     * @param violations 전환하면 새로 생기는 허용되지 않은 어김, 첫 날 차례 — 이 수를 {@code seenViolations}로 보낸다
     * @param accounts 어김의 사람을 응답 번호로 싣는 짝 — 전환한 뒤의 것
     * @param already 이미 그 회원으로 전환했다 — 다시 보내면 아무것도 하지 않는다
     */
    public record Conversion(
            Roster roster,
            RosterMember guest,
            UUID targetUserId,
            boolean published,
            int upcomingShifts,
            int pastShifts,
            List<ConditionViolation> violations,
            MemberAccounts accounts,
            boolean already) {

        public Conversion {
            violations = List.copyOf(violations);
        }
    }

    /**
     * @param memberId 임시 멤버의 근무 멤버 번호
     * @param targetUserId 전환받을 모임 멤버
     * @throws InvalidRosterException 근무하는 임시 멤버가 아니거나({@code NOT_ROSTER_MEMBER}·{@code NOT_GUEST}), 대상이 모임 멤버가
     *     아니거나({@code NOT_TEAM_MEMBER}), 이미 이 근무표에 있다({@code ALREADY_ROSTER_MEMBER})
     * @throws RosterStateException 근무표가 끝났거나({@code ENDED}) 계산 중이다({@code SOLVING})
     */
    public Conversion preview(UUID ownerId, UUID rosterId, UUID memberId, UUID targetUserId) {
        RosterTeam team = gate.writable(ownerId, rosterId);
        RosterSnapshot snapshot = rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        Instant now = clock.instant();
        RosterMember guest = requireConvertible(team, snapshot, memberId, targetUserId, now);
        if (guest.isAccount(targetUserId)) {
            return already(snapshot, guest, targetUserId);
        }
        List<RosterAssignment> published = snapshot.roster().isPublished()
                ? rosters.publishedSnapshot(rosterId)
                        .map(RosterSnapshot::assignments)
                        .orElse(List.of())
                : List.of();
        return evaluate(snapshot, guest, targetUserId, published, now);
    }

    /**
     * 근무표를 잠그고 다시 본 뒤 전환한다.
     *
     * @param seenViolations 확인 창이 보여 준 새로 생기는 어김 수. 비면 0이다
     * @throws RosterConversionUnconfirmedException 다시 센 어김 수가 {@code seenViolations}와 다르다(409)
     */
    public Conversion convert(UUID ownerId, UUID rosterId, UUID memberId, UUID targetUserId, Integer seenViolations) {
        gate.writable(ownerId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(ownerId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Instant now = clock.instant();
                    RosterMember guest = requireConvertible(team, snapshot, memberId, targetUserId, now);
                    if (guest.isAccount(targetUserId)) {
                        return already(snapshot, guest, targetUserId);
                    }
                    Roster roster = snapshot.roster();
                    List<LinkedCell> published =
                            roster.isPublished() ? locked.linkedCells(roster.publishedRevision()) : List.of();
                    Conversion conversion = evaluate(
                            snapshot,
                            guest,
                            targetUserId,
                            published.stream().map(LinkedCell::cell).toList(),
                            now);
                    int seen = seenViolations == null ? 0 : seenViolations;
                    if (conversion.violations().size() != seen) {
                        throw new RosterConversionUnconfirmedException(conversion.violations(), conversion.accounts());
                    }
                    locked.convertGuest(memberId, targetUserId, now);
                    markForced(locked, roster, conversion.violations(), memberId, now);
                    Roster current = locked.snapshot().roster();
                    RosterMember account = locked.snapshot().member(memberId).orElseThrow();
                    EditRosterMembers.copyTemplatePairs(templates, locked, current, account, now);
                    if (roster.isPublished()) {
                        int added = addUpcomingShifts(locked, roster, published, memberId, targetUserId, now);
                        if (added > 0 && !targetUserId.equals(ownerId)) {
                            events.guestConverted(new RosterGuestConverted(
                                    roster.id(), roster.teamId(), roster.title(), memberId, targetUserId, added));
                        }
                    }
                    return conversion;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 전환해도 되는 임시 멤버 줄. 이미 그 회원으로 전환한 줄이면 그대로 돌려준다(다시 하기 — 부르는 쪽이 아무것도 하지 않는다).
     */
    private RosterMember requireConvertible(
            RosterTeam team, RosterSnapshot snapshot, UUID memberId, UUID targetUserId, Instant now) {
        Roster roster = snapshot.roster();
        RosterMember row = snapshot.member(memberId)
                .orElseThrow(() -> new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster"));
        if (targetUserId != null && row.isAccount(targetUserId)) {
            return row;
        }
        if (!row.guest()) {
            throw new InvalidRosterException(Reason.NOT_GUEST, "not a guest of this roster");
        }
        if (row.left()) {
            throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
        }
        LocalDate today = LocalDate.ofInstant(now, roster.timezone() == null ? ZoneOffset.UTC : roster.timezone());
        if (today.isAfter(roster.endDate())) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.ENDED);
        }
        if (!runs.active(roster.id()).isEmpty()) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.SOLVING);
        }
        if (targetUserId == null || !team.memberIds().contains(targetUserId)) {
            throw new InvalidRosterException(Reason.NOT_TEAM_MEMBER, "roster members must be team members");
        }
        if (snapshot.memberOf(targetUserId).isPresent()) {
            throw new InvalidRosterException(Reason.ALREADY_ROSTER_MEMBER, "already on this roster");
        }
        return row;
    }

    private static Conversion already(RosterSnapshot snapshot, RosterMember member, UUID targetUserId) {
        return new Conversion(
                snapshot.roster(),
                member,
                targetUserId,
                snapshot.roster().isPublished(),
                0,
                0,
                List.of(),
                snapshot.accounts(),
                true);
    }

    /**
     * 다듬기(모임장이 보는 표)로 센다 — 전환 전(임시 멤버, 이웃 없음)과 전환 뒤(대상 회원의 이웃)의 차이. 칸 수는 게시됐으면 게시본으로 센다.
     */
    private Conversion evaluate(
            RosterSnapshot snapshot,
            RosterMember guest,
            UUID targetUserId,
            List<RosterAssignment> published,
            Instant now) {
        Roster roster = snapshot.roster();
        RosterMember account = asAccount(guest, targetUserId);
        RosterSnapshot after = new RosterSnapshot(
                roster,
                snapshot.members().stream()
                        .map(member -> member.memberId().equals(guest.memberId()) ? account : member)
                        .toList(),
                snapshot.dayDemands(),
                snapshot.assignments());
        RosterRules before = new RosterRules(check.sheetOf(snapshot));
        List<ConditionViolation> added = new RosterRules(check.sheetOf(after))
                .addedSince(before, guest.memberId()).stream()
                        .filter(violation -> !violation.waived())
                        .toList();
        int upcoming;
        int past;
        if (roster.isPublished()) {
            LocalDate from = roster.firstChangeableDay(now);
            List<RosterAssignment> mine = published.stream()
                    .filter(cell -> cell.memberId().equals(guest.memberId()))
                    .toList();
            upcoming = (int)
                    mine.stream().filter(cell -> !cell.date().isBefore(from)).count();
            past = mine.size() - upcoming;
        } else {
            upcoming = (int) snapshot.assignments().stream()
                    .filter(cell -> cell.memberId().equals(guest.memberId()))
                    .count();
            past = 0;
        }
        return new Conversion(
                roster, guest, targetUserId, roster.isPublished(), upcoming, past, added, after.accounts(), false);
    }

    private static RosterMember asAccount(RosterMember guest, UUID targetUserId) {
        return new RosterMember(
                guest.memberId(), targetUserId, guest.positionIds(), guest.weeklyMaxDays(), guest.joined());
    }

    /** 새로 생긴 어김이 든 이 사람의 칸에 "조건 어김" 표시 — 다듬기와, 게시됐으면 게시본에도. */
    private static void markForced(
            LockedRoster locked, Roster roster, List<ConditionViolation> violations, UUID memberId, Instant now) {
        Set<CellKey> cells = new LinkedHashSet<>();
        violations.forEach(violation -> violation.cells().stream()
                .filter(cell -> cell.memberId().equals(memberId))
                .map(RosterAssignment::key)
                .forEach(cells::add));
        if (cells.isEmpty()) {
            return;
        }
        locked.markForced(roster.draftRevision(), cells, now);
        if (roster.isPublished()) {
            locked.markForced(roster.publishedRevision(), cells, now);
        }
    }

    /**
     * 게시본의 오늘 이후 칸에 그 회원의 근무 일정을 만든다 — 게시할 때와 같은 {@link ShiftEntry}. 지난 칸은 일정을 만들지 않는다("지난날은 바뀌지
     * 않는다"). @return 만든 일정 수
     */
    private int addUpcomingShifts(
            LockedRoster locked, Roster roster, List<LinkedCell> published, UUID memberId, UUID userId, Instant now) {
        LocalDate from = roster.firstChangeableDay(now);
        Map<CellKey, UUID> links = new HashMap<>();
        published.stream()
                .filter(linked -> linked.cell().memberId().equals(memberId))
                .filter(linked -> linked.scheduleId() == null)
                .filter(linked -> !linked.cell().date().isBefore(from))
                .forEach(linked -> calendar.create(ShiftEntry.of(roster, linked.cell(), userId, roster.timezone()))
                        .ifPresent(scheduleId -> links.put(linked.cell().key(), scheduleId)));
        if (!links.isEmpty()) {
            locked.linkSchedules(links, now);
        }
        return links.size();
    }
}

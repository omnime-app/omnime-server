package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
                        copyTemplatePairs(locked, roster, member, now);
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
                    if (!roster.isPublished()) {
                        locked.removeMember(row.memberId(), roster.draftRevision(), now);
                        return true;
                    }
                    if (row.left()) {
                        return true;
                    }
                    locked.markLeft(
                            row.memberId(),
                            roster.draftRevision(),
                            roster.firstChangeableDay(now),
                            LeftReason.REMOVED,
                            now);
                    staleSwaps.memberLeft(roster, row.accountId(), now);
                    leavePublished(locked, roster, team, userId, row, now);
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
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
     * ({@link RuleBook#MAX_PAIRS})에서 멈춘다.
     */
    private void copyTemplatePairs(LockedRoster locked, Roster roster, RosterMember added, Instant now) {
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

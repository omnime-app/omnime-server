package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.Shortage;
import com.jaeychoi.omnime.domain.roster.publish.AppliedChange;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 말로 칸을 바꾼다(Omni 근무 에이전트, 기획 2026-10-30 2-1절·Q1). 맞바꾸기·넣기·대신 넣기·비우기·근무나 포지션 바꾸기를 모두 빠지는
 * 칸과 들어오는 칸({@link CellChange})으로 받는다 — 어느 칸인지 고르는 일은 부르는 쪽이 하고, 여기는 그 바꿈이 지금 근무표에 맞는지와 바꾼 뒤
 * 모양을 본다.
 *
 * <ul>
 *   <li><b>게시된 근무표</b> — 누르면 게시본에 그 칸만 얹어 바로 반영한다(Q1, 근무 바꾸기 반영과 같은 {@link PublishRoster#applyEdit}). 바뀐
 *       사람에게만 알림이 가고, 모임장이 다듬던 다른 칸은 초안에 그대로 남는다. 초안이 같은 사람 × 날을 이미 다르게 고쳤으면 초안은 그대로 둔다(W1).
 *   <li><b>게시 전(다듬기)</b> — 다듬기 revision에 쓴다. 바뀐 사람 × 날을 통째로 바꾼다(칠하기와 같다).
 * </ul>
 *
 * <p>검사는 칠하기와 같다 — 근무할 멤버, 기간, 지난날, 근무·포지션, 할 수 있는 포지션, "안 돼요". 빠지는 칸은 지금 근무표에 그대로 있어야 하고
 * (아니면 그사이 바뀐 것이다, {@code ROSTER_CELLS_CHANGED}), 들어오는 칸의 자리는 비어 있어야 한다. 바꾼 뒤 새로 생기는 반드시 지킬 조건의
 * 어김은 미리 보기에 싣고, 반영할 때 잠근 근무표로 다시 세어 있으면 {@code forced}일 때만 한다 — 들어오는 칸에 "조건 어김" 표시가 남는다(다듬기의
 * 조건 무시하고 추가와 같은 뜻, 경고는 그대로 센다).
 */
@RequiredArgsConstructor
public class EditRosterCells {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster check;
    private final PublishRoster publish;
    private final RosterLimits limits;
    private final Clock clock;

    /**
     * 반영한 결과.
     *
     * @param published 게시본에 바로 반영했다(바뀐 사람에게 알림이 갔다). 거짓이면 다듬기에 들어갔다
     * @param draftKept 게시본에 반영했지만 다듬던 초안의 같은 칸은 이미 다르게 고쳐져 있어 그대로 뒀다(W1)
     */
    public record Applied(CellEdit edit, boolean published, boolean draftKept) {}

    /**
     * 바꾸면 어떻게 되는지 — 쓰지 않는다.
     *
     * @throws RosterStateException 다듬기·게시된 근무표가 아니다({@code NOT_EDITING}), 지난날이다({@code DAY_PASSED}), 빠지는 칸이 지금
     *     근무표에 없다({@code CELLS_CHANGED})
     * @throws InvalidRosterException 근무할 멤버가 아니거나, 기간 밖이거나, 없는 근무·포지션이거나, 그 포지션을 할 수 없거나, 그날 "안 돼요"를
     *     냈거나, 같은 칸이 겹친다
     */
    public CellEdit preview(UUID ownerId, UUID rosterId, CellChange change) {
        gate.writable(ownerId, rosterId);
        RosterSnapshot draft = rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        List<RosterAssignment> base = draft.roster().isPublished()
                ? rosters.publishedSnapshot(rosterId)
                        .map(RosterSnapshot::assignments)
                        .orElse(List.of())
                : draft.assignments();
        return evaluate(draft, base, change, clock.instant());
    }

    /**
     * 근무표를 잠그고 다시 본 뒤 반영한다.
     *
     * @param forced 조건을 어기는 것을 알고 바꾼다("조건 무시하고 변경"). 어기지 않으면 보지 않는다
     * @throws RosterEditBreaksConditionsException 바꾸면 조건을 어기는데 {@code forced}가 아니다
     */
    public Applied apply(UUID ownerId, UUID rosterId, CellChange change, boolean forced) {
        return apply(ownerId, rosterId, change, forced, false);
    }

    /**
     * 게시본의 칸만 바로 바꾼다 — 앱 다듬기 화면에서 칸 바꾸기 카드의 [수정하기]로 연 칸을 [저장]할 때(2026-10-31 사용자, Q1과 같은 동작).
     * 카드를 누를 때와 같은 {@link #apply}이고, 잠근 근무표가 게시되지 않았으면 막는다(게시 전 다듬기는 칠하기가 쓴다).
     *
     * @throws RosterStateException 게시되지 않았다({@code NOT_PUBLISHED}) — 그 밖은 {@link #apply}와 같다
     */
    public Applied applyPublished(UUID ownerId, UUID rosterId, CellChange change, boolean forced) {
        return apply(ownerId, rosterId, change, forced, true);
    }

    private Applied apply(UUID ownerId, UUID rosterId, CellChange change, boolean forced, boolean publishedOnly) {
        gate.writable(ownerId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.writable(ownerId, rosterId);
                    RosterSnapshot draft = locked.snapshot();
                    Roster roster = draft.roster();
                    if (publishedOnly && !roster.isPublished()) {
                        throw new RosterStateException(
                                roster.id(), roster.status(), RosterStateException.Reason.NOT_PUBLISHED);
                    }
                    Instant now = clock.instant();
                    List<RosterAssignment> base = roster.isPublished()
                            ? locked.linkedCells(roster.publishedRevision()).stream()
                                    .map(LinkedCell::cell)
                                    .toList()
                            : draft.assignments();
                    CellEdit edit = evaluate(draft, base, change, now);
                    if (edit.breaksConditions() && !forced) {
                        throw new RosterEditBreaksConditionsException(edit.violations(), edit.accounts());
                    }
                    CellChange written = edit.breaksConditions() ? change.forced() : change;
                    if (roster.isPublished()) {
                        AppliedChange applied = publish.applyEdit(locked, written, team, ownerId, now);
                        return new Applied(edit, true, applied.draftKept());
                    }
                    Set<MemberDay> days = written.days();
                    List<RosterAssignment> cells = written.applyTo(base).stream()
                            .filter(cell -> days.contains(new MemberDay(cell.memberId(), cell.date())))
                            .toList();
                    locked.replaceDays(roster.draftRevision(), days, cells, now);
                    return new Applied(edit, false, false);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    private CellEdit evaluate(RosterSnapshot draft, List<RosterAssignment> base, CellChange change, Instant now) {
        Roster roster = draft.roster();
        if (roster.status() != RosterStatus.EDITING && roster.status() != RosterStatus.PUBLISHED) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_EDITING);
        }
        if (change.days().size() > limits.maxMemberDays()) {
            throw new InvalidRosterException(Reason.TOO_MANY_CHANGES, "too many cells in one request");
        }
        Map<UUID, RosterMember> members = draft.members().stream()
                .filter(member -> !member.left())
                .collect(Collectors.toMap(RosterMember::memberId, Function.identity()));
        RosterInputs inputs = new RosterInputs(roster, limits);
        SubmittedRequests requests = check.requestsOf(draft);
        Set<CellKey> leaving = new HashSet<>();
        for (RosterAssignment cell : change.removed()) {
            roster.requireNotPast(cell.date(), now);
            boolean there = base.stream()
                    .anyMatch(current -> current.key().equals(cell.key())
                            && Objects.equals(current.positionId(), cell.positionId()));
            if (!there || !leaving.add(cell.key())) {
                throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.CELLS_CHANGED);
            }
        }
        Set<CellKey> taken = base.stream()
                .map(RosterAssignment::key)
                .filter(key -> !leaving.contains(key))
                .collect(Collectors.toCollection(HashSet::new));
        for (RosterAssignment cell : change.added()) {
            RosterMember member = members.get(cell.memberId());
            if (member == null) {
                throw new InvalidRosterException(Reason.NOT_ROSTER_MEMBER, "not a member of this roster");
            }
            inputs.requireInPeriod(cell.date());
            roster.requireNotPast(cell.date(), now);
            inputs.requireShift(cell.shiftId());
            inputs.requirePosition(cell.positionId());
            if (!member.canDo(cell.positionId())) {
                throw new InvalidRosterException(Reason.POSITION_NOT_ALLOWED, "the member cannot work this position");
            }
            if (requests.has(cell.memberId(), cell.date(), RequestKind.UNAVAILABLE)) {
                throw new InvalidRosterException(Reason.MEMBER_UNAVAILABLE, "the member is unavailable that day");
            }
            if (!taken.add(cell.key())) {
                throw new InvalidRosterException(Reason.DUPLICATE_CELL, "the same shift appears twice");
            }
        }
        RosterRules before = rulesOver(draft, base);
        List<ConditionViolation> violations = before.evaluateChange(base, change);
        List<RosterAssignment> after = change.applyTo(base);
        Set<String> short0 =
                before.check().shortages().stream().map(EditRosterCells::slotOf).collect(Collectors.toSet());
        Set<LocalDate> touched = change.days().stream().map(MemberDay::date).collect(Collectors.toSet());
        List<Shortage> shortages = rulesOver(draft, after).check().shortages().stream()
                .filter(shortage -> touched.contains(shortage.date()) && !short0.contains(slotOf(shortage)))
                .toList();
        return new CellEdit(roster, roster.isPublished(), change, base, violations, shortages, draft.accounts());
    }

    /** 이 칸들로 본 근무표의 규칙 — 근무표 경계와 신청을 다듬기 경고와 같이 함께 본다. */
    private RosterRules rulesOver(RosterSnapshot draft, List<RosterAssignment> cells) {
        return new RosterRules(
                check.sheetOf(new RosterSnapshot(draft.roster(), draft.members(), draft.dayDemands(), cells)));
    }

    private static String slotOf(Shortage shortage) {
        return shortage.date() + "/" + shortage.shiftId() + "/" + Objects.toString(shortage.positionId(), "");
    }
}

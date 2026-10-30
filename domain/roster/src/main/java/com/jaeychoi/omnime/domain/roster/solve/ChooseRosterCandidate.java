package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;

import lombok.RequiredArgsConstructor;

/**
 * 대안을 다듬기로 옮긴다 — 고르기(대안 다섯), 빈 칸만 채우기의 적용과 되돌리기(화면 4·5절).
 *
 * <p><b>고르기는 다듬기를 통째로 바꾼다</b> — 지금 근무할 멤버의 다듬기 칸을 지우고 대안의 칸을 넣는다(출처 SOLVER). 탈퇴한 멤버로 남은 지난
 * 칸은 그대로다. 다듬기에서 직접 고친 칸(MANUAL)이 사라지게 되면 묻는다 — {@code discardEdits: true}가 없으면 409 {@code
 * ROSTER_DRAFT_HAS_EDITS}(화면 1절 "고친 것은 버림 — 묻고"). 대안이 그 칸을 그대로 담고 있으면(직접 고친 칸 남기기) 잃는 것이 없어 묻지 않고, 그
 * 칸은 MANUAL로 남는다. 조건에 가장 부합한 근무표(시간 초과)를 고르면 어긴 칸은 다듬기의 경고로 남는다 — 표시(forced·waived)를 붙이지 않는다.
 *
 * <p><b>지난날은 바꾸지 않는다</b> — 게시된 적이 있는 근무표는 고르기·적용·되돌리기 모두 근무표 시간대의 오늘부터만 바꾸고, 그 전 날의 칸은
 * 다듬기 그대로 둔다(사용자 10-30 "지난날은 수정되면 안 된다"). 대안도 지난날은 다듬기 그대로 담고 있다(계산이 고정한다).
 *
 * <p><b>빈 칸만 채우기는 계산한 다듬기 위에서만</b> 적용한다 — 그사이 다듬기가 바뀌었으면 409 {@code ROSTER_DRAFT_CHANGED}. 적용하면 앞 칸을
 * 대안에 적어 두고 한 번 되돌릴 수 있다. 되돌리기도 적용한 직후의 다듬기 그대로일 때만이다.
 */
@RequiredArgsConstructor
public class ChooseRosterCandidate {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterSolveRuns runs;
    private final CheckRoster check;
    private final Clock clock;

    /**
     * @throws RosterCandidateNotFoundException 그 근무표의 대안이 아니다
     * @throws RosterStateException 대안 다섯의 대안이 아니거나 고를 수 있는 상태가 아니다({@code CANDIDATE_NOT_CHOOSABLE})
     * @throws RosterDraftHasEditsException 직접 고친 칸이 사라지는데 버리기를 확인받지 않았다
     */
    public RosterSnapshot choose(UUID userId, UUID rosterId, UUID candidateId, boolean discardEdits) {
        gate.writable(userId, rosterId);
        RosterCandidate candidate = candidateOf(rosterId, candidateId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    RosterSolveRun run = runs.find(candidate.runId()).orElseThrow();
                    if (run.kind() != SolveKind.FULL || run.status() != RunStatus.DONE || !choosable(roster)) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.CANDIDATE_NOT_CHOOSABLE);
                    }
                    LocalDate from = roster.firstChangeableDay(now);
                    List<RosterAssignment> draft = changeable(QueueRosterSolve.workingCells(snapshot), from);
                    Set<CandidateCell> offered = Set.copyOf(candidate.cells());
                    List<RosterAssignment> lost = draft.stream()
                            .filter(cell -> cell.origin() == AssignmentOrigin.MANUAL)
                            .filter(cell -> !offered.contains(CandidateCell.of(cell)))
                            .toList();
                    if (!lost.isEmpty() && !discardEdits) {
                        throw new RosterDraftHasEditsException(rosterId, lost.size());
                    }
                    Set<CandidateCell> manual = draft.stream()
                            .filter(cell -> cell.origin() == AssignmentOrigin.MANUAL)
                            .map(CandidateCell::of)
                            .collect(Collectors.toSet());
                    List<RosterAssignment> next =
                            usable(snapshot, check.requestsOf(snapshot), candidate.cells(), from).stream()
                                    .map(cell -> cell.toAssignment(
                                            manual.contains(cell) ? AssignmentOrigin.MANUAL : AssignmentOrigin.SOLVER))
                                    .toList();
                    locked.replaceDays(roster.draftRevision(), everyDay(snapshot, from), next, now);
                    runs.markChosen(candidateId, now);
                    if (roster.status() != RosterStatus.PUBLISHED) {
                        locked.updateStatus(RosterStatus.EDITING, now);
                    }
                    return locked.snapshot();
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 빈 칸만 채우기 적용 — 정한 칸은 그 표시(출처·이번만 허용·조건 무시)를 그대로 두고, 새로 채운 칸은 SOLVER다.
     *
     * @throws RosterStateException 다듬기가 아니거나({@code NOT_EDITING}), 빈 칸만 채우기가 아니거나({@code
     *     CANDIDATE_NOT_CHOOSABLE}), 계산한 뒤 다듬기가 바뀌었다({@code DRAFT_CHANGED})
     */
    public RosterSnapshot applyFill(UUID userId, UUID rosterId, UUID candidateId) {
        gate.writable(userId, rosterId);
        RosterCandidate candidate = candidateOf(rosterId, candidateId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireEditing(snapshot.roster());
                    RosterSolveRun run = runs.find(candidate.runId()).orElseThrow();
                    if (run.kind() != SolveKind.FILL
                            || run.status() != RunStatus.DONE
                            || candidate.appliedAt() != null) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.CANDIDATE_NOT_CHOOSABLE);
                    }
                    List<RosterAssignment> draft = QueueRosterSolve.workingCells(snapshot);
                    if (!Objects.equals(run.draftHash(), SolveProblems.fingerprint(draft))) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.DRAFT_CHANGED);
                    }
                    LocalDate from = roster.firstChangeableDay(now);
                    Map<CandidateCell, RosterAssignment> kept = new HashMap<>();
                    draft.forEach(cell -> kept.put(CandidateCell.of(cell), cell));
                    List<RosterAssignment> next = new ArrayList<>();
                    for (CandidateCell cell : usable(snapshot, check.requestsOf(snapshot), candidate.cells(), from)) {
                        RosterAssignment existing = kept.get(cell);
                        next.add(existing != null ? existing : cell.toAssignment(AssignmentOrigin.SOLVER));
                    }
                    locked.replaceDays(roster.draftRevision(), everyDay(snapshot, from), next, now);
                    RosterSnapshot after = locked.snapshot();
                    runs.markApplied(
                            candidateId, draft, SolveProblems.fingerprint(QueueRosterSolve.workingCells(after)), now);
                    return after;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 빈 칸만 채우기 되돌리기 — 한 번, 적용한 직후의 다듬기 그대로일 때만.
     *
     * @throws RosterStateException 되돌릴 수 없다({@code FILL_NOT_UNDOABLE})
     */
    public RosterSnapshot undoFill(UUID userId, UUID rosterId, UUID candidateId) {
        gate.writable(userId, rosterId);
        RosterCandidate candidate = candidateOf(rosterId, candidateId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = requireEditing(snapshot.roster());
                    RosterCandidate current = runs.candidate(candidateId).orElseThrow();
                    boolean undoable = current.appliedAt() != null
                            && current.undoneAt() == null
                            && current.previous() != null
                            && Objects.equals(
                                    current.appliedHash(),
                                    SolveProblems.fingerprint(QueueRosterSolve.workingCells(snapshot)));
                    if (!undoable || !runs.markUndone(candidateId, now)) {
                        throw new RosterStateException(
                                rosterId, roster.status(), RosterStateException.Reason.FILL_NOT_UNDOABLE);
                    }
                    LocalDate from = roster.firstChangeableDay(now);
                    locked.replaceDays(
                            roster.draftRevision(),
                            everyDay(snapshot, from),
                            changeable(current.previous(), from),
                            now);
                    return locked.snapshot();
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    private RosterCandidate candidateOf(UUID rosterId, UUID candidateId) {
        return runs.candidate(candidateId)
                .filter(found -> found.rosterId().equals(rosterId))
                .orElseThrow(() -> new RosterCandidateNotFoundException(candidateId));
    }

    /** 대안 고르기, 다듬기, 게시 뒤 편집. */
    private static boolean choosable(Roster roster) {
        return switch (roster.status()) {
            case CHOOSING, EDITING, PUBLISHED -> true;
            case DRAFT, REQUESTING -> false;
        };
    }

    private static Roster requireEditing(Roster roster) {
        if (roster.status() != RosterStatus.EDITING && roster.status() != RosterStatus.PUBLISHED) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_EDITING);
        }
        return roster;
    }

    /**
     * 대안의 칸 중 지금도 넣을 수 있는 것 — 계산한 뒤 멤버가 빠졌거나 포지션이 바뀌었거나 그날 "안 돼요"가 생긴(물어보기 거절 등) 칸은 넣지 않는다.
     * "안 돼요"인 날에 칸이 있는 상태는 만들지 않는다.
     */
    private static List<CandidateCell> usable(
            RosterSnapshot snapshot, SubmittedRequests requests, List<CandidateCell> cells, LocalDate from) {
        Map<UUID, RosterMember> working = new HashMap<>();
        snapshot.members().stream()
                .filter(member -> !member.left())
                .forEach(member -> working.put(member.userId(), member));
        Roster roster = snapshot.roster();
        Set<String> shifts =
                roster.rules().shifts().stream().map(shift -> shift.id()).collect(Collectors.toSet());
        return cells.stream()
                .filter(cell -> working.containsKey(cell.userId()))
                .filter(cell -> working.get(cell.userId()).canDo(cell.positionId()))
                .filter(cell -> roster.contains(cell.date()) && shifts.contains(cell.shiftId()))
                .filter(cell -> !cell.date().isBefore(from))
                .filter(cell -> !requests.has(cell.userId(), cell.date(), RequestKind.UNAVAILABLE))
                .toList();
    }

    /** 바꿀 수 있는 날({@code from}부터)의 칸만. */
    private static List<RosterAssignment> changeable(List<RosterAssignment> cells, LocalDate from) {
        return cells.stream().filter(cell -> !cell.date().isBefore(from)).toList();
    }

    /** 지금 근무할 멤버 × 바꿀 수 있는 날({@code from}부터 기간 끝까지) — 다듬기를 통째로 바꾸는 범위. 지난날은 들지 않는다. */
    private static List<MemberDay> everyDay(RosterSnapshot snapshot, LocalDate from) {
        List<MemberDay> days = new ArrayList<>();
        List<LocalDate> dates =
                from.datesUntil(snapshot.roster().endDate().plusDays(1)).toList();
        snapshot.members().stream()
                .filter(member -> !member.left())
                .forEach(member -> dates.forEach(date -> days.add(new MemberDay(member.userId(), date))));
        return days;
    }
}

package com.jaeychoi.omnime.domain.roster.solve;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;

import lombok.RequiredArgsConstructor;

/** 계산과 대안 보기 — 모임장만(게시 전 근무표는 모임장만 본다). */
@RequiredArgsConstructor
public class ViewRosterSolve {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterSolveRuns runs;
    private final CheckRoster check;

    /**
     * 계산 하나와 그 대안.
     *
     * @param accounts 근무표의 근무 멤버 번호 ↔ 회원 번호 — 부족 칸의 사람을 응답에 회원 번호로 싣는다
     */
    public record RunView(RosterSolveRun run, List<RosterCandidate> candidates, MemberAccounts accounts) {}

    /**
     * 대안 미리 보기(화면 4절).
     *
     * @param relax 이 대안을 만든 계산이 푼 조건(근무표 규칙은 그대로다). 없으면 비어 있다
     * @param differsFrom 비교 대상과 다른 사람 × 날 — 대안 다섯이면 같은 계산의 1번, 빈 칸만 채우기면 지금 다듬기
     * @param changes 빈 칸만 채우기가 사람(근무 멤버 번호)마다 바꾸는 날 수("나 2칸 · 하은 9칸"). 대안 다섯이면 비어 있다
     * @param accounts 근무 멤버 번호 ↔ 회원 번호 — 칸·사람을 응답에 회원 번호로 싣는다
     */
    public record CandidateView(
            RosterCandidate candidate,
            SolveKind kind,
            SolveRelax relax,
            List<MemberSummary> members,
            List<MemberDay> differsFrom,
            Map<UUID, Integer> changes,
            MemberAccounts accounts) {}

    /**
     * 사람 한 줄 — "민지 근무 19일 · 쉬고 싶은 날 1번 못 들어줌", "지훈 근무 18일 · 미신청".
     *
     * @param unmetCount 들어주지 못한 휴무 희망·원해요 수
     * @param offWishMissed 그중 휴무 희망("쉬고 싶은 날 1번 못 들어줌")
     * @param shiftWishMissed 그중 원해요
     * @param unsubmitted 신청을 보내지 않았다(모든 날 괜찮은 것으로 봤다)
     */
    public record MemberSummary(
            UUID memberId,
            int workDays,
            int requestsMet,
            int requestsTotal,
            int unmetCount,
            int offWishMissed,
            int shiftWishMissed,
            boolean unsubmitted) {}

    /** @throws RosterSolveRunNotFoundException 그 근무표의 계산이 아니다 */
    public RunView run(UUID userId, UUID rosterId, UUID runId) {
        gate.readable(userId, rosterId);
        RosterSolveRun run = runs.find(runId)
                .filter(found -> found.rosterId().equals(rosterId))
                .orElseThrow(() -> new RosterSolveRunNotFoundException(runId));
        return new RunView(run, runs.candidates(runId), accountsOf(rosterId));
    }

    /** 그 종류(대안 다섯 FULL · 빈 칸만 채우기 FILL)의 가장 최근 계산. 없으면 비어 있다. WHAT_IF는 묻지 않는다. */
    public Optional<RunView> latest(UUID userId, UUID rosterId, SolveKind kind) {
        gate.readable(userId, rosterId);
        if (kind == SolveKind.WHAT_IF) {
            return Optional.empty();
        }
        return runs.latest(rosterId, java.util.Set.of(kind))
                .map(run -> new RunView(run, runs.candidates(run.id()), accountsOf(rosterId)));
    }

    /** 계산 하나를 보기로 — 막 만든 계산을 돌려줄 때. 사람을 옮길 짝은 근무표에서 읽는다. */
    public RunView viewOf(RosterSolveRun run) {
        return new RunView(run, runs.candidates(run.id()), accountsOf(run.rosterId()));
    }

    private MemberAccounts accountsOf(UUID rosterId) {
        return rosters.snapshot(rosterId).map(RosterSnapshot::accounts).orElse(MemberAccounts.NONE);
    }

    /** @throws RosterCandidateNotFoundException 그 근무표의 대안이 아니거나 지웠다 */
    public CandidateView candidate(UUID userId, UUID rosterId, UUID candidateId) {
        gate.readable(userId, rosterId);
        RosterCandidate candidate = runs.candidate(candidateId)
                .filter(found -> found.rosterId().equals(rosterId))
                .orElseThrow(() -> new RosterCandidateNotFoundException(candidateId));
        RosterSolveRun run =
                runs.find(candidate.runId()).orElseThrow(() -> new RosterCandidateNotFoundException(candidateId));
        RosterSnapshot snapshot = rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        RosterSheet sheet = check.sheetOf(snapshot);
        List<MemberSummary> members = new ArrayList<>();
        for (MemberTally tally :
                CandidateScoring.check(sheet, candidate.cells()).tallies()) {
            boolean unsubmitted = sheet.requests()
                    .of(tally.memberId())
                    .map(request -> !request.submitted())
                    .orElse(true);
            members.add(new MemberSummary(
                    tally.memberId(),
                    tally.days(),
                    tally.requestsMet(),
                    tally.requestsTotal(),
                    tally.unmet().size(),
                    (int) tally.unmet().stream()
                            .filter(unmet -> unmet.kind() == RequestKind.OFF_WISH)
                            .count(),
                    (int) tally.unmet().stream()
                            .filter(unmet -> unmet.kind() == RequestKind.SHIFT_WISH)
                            .count(),
                    unsubmitted));
        }
        List<CandidateCell> basis;
        if (run.kind() == SolveKind.FILL) {
            basis = QueueRosterSolve.workingCells(snapshot).stream()
                    .map(CandidateCell::of)
                    .toList();
        } else {
            basis = runs.candidates(run.id()).stream()
                    .filter(other -> other.rank() == 1)
                    .findFirst()
                    .filter(first -> !first.id().equals(candidate.id()))
                    .map(RosterCandidate::cells)
                    .orElse(candidate.cells());
        }
        List<MemberDay> differs = differences(candidate.cells(), basis);
        Map<UUID, Integer> changes = new LinkedHashMap<>();
        if (run.kind() == SolveKind.FILL) {
            differs.forEach(day -> changes.merge(day.memberId(), 1, Integer::sum));
        }
        return new CandidateView(
                candidate, run.kind(), run.options().relax(), members, differs, changes, snapshot.accounts());
    }

    /** 사람 × 날마다 근무·포지션이 다른 칸. */
    static List<MemberDay> differences(List<CandidateCell> cells, List<CandidateCell> basis) {
        Map<MemberDay, Set<String>> mine = byDay(cells);
        Map<MemberDay, Set<String>> theirs = byDay(basis);
        Set<MemberDay> days = new HashSet<>(mine.keySet());
        days.addAll(theirs.keySet());
        return days.stream()
                .filter(day -> !Objects.equals(mine.get(day), theirs.get(day)))
                .sorted(java.util.Comparator.comparing(MemberDay::date).thenComparing(MemberDay::memberId))
                .toList();
    }

    private static Map<MemberDay, Set<String>> byDay(List<CandidateCell> cells) {
        Map<MemberDay, Set<String>> days = new HashMap<>();
        for (CandidateCell cell : cells) {
            days.computeIfAbsent(new MemberDay(cell.memberId(), cell.date()), any -> new HashSet<>())
                    .add(cell.shiftId() + "/" + Objects.toString(cell.positionId(), ""));
        }
        return days;
    }
}

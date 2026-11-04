package com.jaeychoi.omnime.domain.roster.solve;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;

/**
 * 풀이기 대역 — 네이티브 없이 유스케이스의 길을 시험한다. 고정 칸을 넣고, 칸마다 그날 아직 근무가 없고 그 포지션을 할 수 있고 "안 돼요"가
 * 아닌 사람을 차례로(seed·날로 정한 자리부터) 넣는다. 근무 조건은 보지 않는다 — 조건은 진짜 풀이기의 시험이 본다.
 *
 * <p>{@link #answer}로 모드마다 답을 바꿀 수 있다(답 없음·시간 초과를 흉내).
 */
public class GreedyRosterSolver implements RosterSolver {

    /** 비어 있으면 탐욕 답을 낸다. */
    public volatile Function<SolverCall, SolverAnswer> answer;

    public volatile boolean available = true;

    public final AtomicInteger calls = new AtomicInteger();

    @Override
    public boolean available() {
        return available;
    }

    @Override
    public SolverAnswer solve(SolverCall call) {
        calls.incrementAndGet();
        Function<SolverCall, SolverAnswer> scripted = answer;
        if (scripted != null) {
            SolverAnswer given = scripted.apply(call);
            if (given != null) {
                return given;
            }
        }
        if (call.mode() == SolverMode.EXPLAIN) {
            return new SolverAnswer(SolverStatus.INFEASIBLE, List.of(), List.of(), 0, -1, 0);
        }
        return new SolverAnswer(SolverStatus.FEASIBLE, greedy(call), List.of(), 0, 0, 0);
    }

    private static List<CandidateCell> greedy(SolverCall call) {
        SolveProblem problem = call.problem();
        List<CandidateCell> cells = new ArrayList<>(problem.fixed());
        Set<String> busy = new HashSet<>();
        cells.forEach(cell -> busy.add(cell.memberId() + "/" + cell.date()));
        List<RosterMember> members = problem.members();
        for (SlotDemand slot : problem.demand()) {
            long have = cells.stream()
                    .filter(cell -> cell.date().equals(slot.date())
                            && cell.shiftId().equals(slot.shiftId())
                            && java.util.Objects.equals(cell.positionId(), slot.positionId()))
                    .count();
            int shift = new java.util.SplittableRandom(call.seed() * 1_000_003L
                            + slot.date().toEpochDay() * 7_919L
                            + call.differFrom().size())
                    .nextInt(Math.max(1, members.size()));
            for (int i = 0; i < members.size() && have < slot.count(); i++) {
                RosterMember member = members.get((i + shift) % members.size());
                String key = member.memberId() + "/" + slot.date();
                if (busy.contains(key)
                        || !member.canDo(slot.positionId())
                        || problem.requests().has(member.memberId(), slot.date(), RequestKind.UNAVAILABLE)) {
                    continue;
                }
                busy.add(key);
                cells.add(new CandidateCell(member.memberId(), slot.date(), slot.shiftId(), slot.positionId()));
                have++;
            }
        }
        cells.sort(CandidateCell.ORDER);
        return cells;
    }
}

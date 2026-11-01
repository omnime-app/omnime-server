package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 계산을 시작한다 — 대안 다섯(처음부터 다시 짜기·다른 대안 더 보기·더 오래 찾아보기), 빈 칸만 채우기, WHAT_IF. <b>서버는 앱을 믿지
 * 않는다</b>: 모임장인지, 계산할 수 있는 상태인지, 사전 점검을 지나는지, 시간 상한이 범위 안인지 잠근 근무표로 다시 본다.
 *
 * <p>계산할 수 있는 상태: 대안 고르기(신청을 닫은 뒤), 다듬기, 게시 뒤 편집. 빈 칸만 채우기는 다듬을 표가 있어야 한다(다듬기·게시 뒤
 * 편집). 조건 하나를 푼 계산(relax)은 WHAT_IF와 대안 다섯에서 받는다 — 그 계산에만 쓰고 근무표의 규칙은 바꾸지 않는다(화면 4-1 ③에서 "만들 수
 * 있어요"를 본 뒤 그 조건으로 대안 다섯을 만든다). 게시된 근무표는 근무표 시간대의 오늘부터만 푼다 — 지난날은 다듬기 그대로 고정된다.
 */
@RequiredArgsConstructor
public class StartRosterSolve {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster check;
    private final RosterSolveRuns runs;
    private final QueueRosterSolve queue;
    private final RosterSolveSettings settings;
    private final Clock clock;

    /**
     * @param keepManual 비면 켬
     * @param timeLimitSeconds 비면 기본(설정). 1초~최대(설정, 60초)
     * @param seedOffset 비면 0
     */
    public record Command(
            SolveKind kind,
            Boolean keepManual,
            Boolean allowShortCells,
            SolveRelax relax,
            Integer seedOffset,
            Integer timeLimitSeconds) {}

    /**
     * @throws RosterStateException 계산할 수 없는 상태({@code NOT_SOLVABLE}), 게시된 근무표의 기간이 다 지났다({@code DAY_PASSED}),
     *     WHAT_IF가 너무 많다({@code TOO_MANY_RUNS})
     * @throws com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException 사전 점검에서 모자람이 나왔다
     * @throws InvalidRosterException 요청이 맞지 않다({@code INVALID_SOLVE_REQUEST}, {@code INVALID_RELAX})
     */
    public RosterSolveRun start(UUID userId, UUID rosterId, Command command) {
        SolveOptions options = optionsOf(command);
        gate.writable(userId, rosterId);
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    requireSolvable(roster, command.kind(), now);
                    RosterSnapshot checked = snapshot;
                    if (options.relax() != null) {
                        RuleBook relaxed = SolveProblems.relaxed(
                                roster.rules(),
                                options.relax().conditionType(),
                                options.relax().value());
                        checked = withRules(snapshot, relaxed);
                    }
                    if (command.kind() == SolveKind.WHAT_IF) {
                        long whatIfs = runs.active(rosterId).stream()
                                .filter(run -> run.kind() == SolveKind.WHAT_IF)
                                .count();
                        if (whatIfs >= settings.maxActiveWhatIfs()) {
                            throw new RosterStateException(
                                    rosterId, roster.status(), RosterStateException.Reason.TOO_MANY_RUNS);
                        }
                    }
                    check.requirePrecheckPasses(checked);
                    return queue.queue(snapshot, command.kind(), options, RunTrigger.OWNER, userId, now);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    private SolveOptions optionsOf(Command command) {
        if (command == null || command.kind() == null) {
            throw new InvalidRosterException(Reason.INVALID_SOLVE_REQUEST, "solve kind is required");
        }
        int limit =
                command.timeLimitSeconds() == null ? settings.defaultTimeLimitSeconds() : command.timeLimitSeconds();
        if (limit < 1 || limit > settings.maxTimeLimit().toSeconds()) {
            throw new InvalidRosterException(
                    Reason.INVALID_SOLVE_REQUEST,
                    "time limit must be between 1 and "
                            + settings.maxTimeLimit().toSeconds() + " seconds",
                    (int) settings.maxTimeLimit().toSeconds());
        }
        int seed = command.seedOffset() == null ? 0 : command.seedOffset();
        if (seed < 0 || seed > 1_000_000) {
            throw new InvalidRosterException(Reason.INVALID_SOLVE_REQUEST, "seed offset is out of range");
        }
        boolean whatIf = command.kind() == SolveKind.WHAT_IF;
        if (whatIf && command.relax() == null) {
            throw new InvalidRosterException(Reason.INVALID_SOLVE_REQUEST, "relax is required for WHAT_IF");
        }
        if (command.kind() == SolveKind.FILL && command.relax() != null) {
            throw new InvalidRosterException(Reason.INVALID_SOLVE_REQUEST, "relax is not for FILL");
        }
        if (command.relax() != null && command.relax().conditionType() == null) {
            throw new InvalidRosterException(Reason.INVALID_RELAX, "relax needs a condition type");
        }
        return new SolveOptions(
                command.keepManual() == null || command.keepManual(),
                Boolean.TRUE.equals(command.allowShortCells()),
                command.relax(),
                seed,
                limit);
    }

    /** 계산할 수 있는 상태인가. */
    static void requireSolvable(Roster roster, SolveKind kind, Instant now) {
        boolean ok =
                switch (roster.status()) {
                    case DRAFT -> false;
                    case REQUESTING -> false;
                    case CHOOSING -> kind != SolveKind.FILL;
                    case EDITING, PUBLISHED -> true;
                };
        if (!ok) {
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.NOT_SOLVABLE);
        }
        if (roster.firstChangeableDay(now).isAfter(roster.endDate())) {
            // 게시된 근무표의 기간이 다 지났다 — 바꿀 수 있는 날이 없다.
            throw new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.DAY_PASSED);
        }
    }

    /** 규칙만 바꾼 근무표 — WHAT_IF의 사전 점검과 문제가 쓴다. */
    static RosterSnapshot withRules(RosterSnapshot snapshot, RuleBook rules) {
        Roster roster = snapshot.roster();
        Roster relaxed = new Roster(
                roster.id(),
                roster.teamId(),
                roster.title(),
                roster.startDate(),
                roster.endDate(),
                roster.mode(),
                roster.status(),
                roster.requestDeadline(),
                rules,
                roster.templateId(),
                roster.publishedRevision(),
                roster.createdBy(),
                roster.createdAt(),
                roster.updatedAt(),
                roster.timezone(),
                roster.details(),
                roster.appliedReminders(),
                roster.draftVersion());
        return new RosterSnapshot(relaxed, snapshot.members(), snapshot.dayDemands(), snapshot.assignments());
    }

    /** 계산이 끝나 대안을 고를 수 있는 근무표 상태로 옮겨도 되나 — 다듬기 전의 근무표만. */
    static boolean movesToChoosing(RosterStatus status) {
        return status == RosterStatus.REQUESTING || status == RosterStatus.EDITING || status == RosterStatus.CHOOSING;
    }
}

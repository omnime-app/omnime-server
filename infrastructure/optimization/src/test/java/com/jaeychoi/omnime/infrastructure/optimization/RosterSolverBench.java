package com.jaeychoi.omnime.infrastructure.optimization;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCharacter;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblem;
import com.jaeychoi.omnime.domain.roster.solve.SolveProblems;
import com.jaeychoi.omnime.domain.roster.solve.SolverAnswer;
import com.jaeychoi.omnime.domain.roster.solve.SolverCall;
import com.jaeychoi.omnime.domain.roster.solve.SolverMode;

/**
 * 풀이기 실측(S4, 설계 10절) — 평소 빌드에서는 돌지 않는다. {@code ./gradlew :infrastructure:optimization:test --tests
 * '*RosterSolverBench' -Domnime.bench.roster=true}로만 돈다.
 *
 * <p>2주·한 달 × 10·20·30·50·100명. 근무 시간대 2개(10·20명) 또는 3개(30명부터, 나이트 포함), 포지션 3개, 기본 근무 조건 전부, 사람 × 날의
 * 약 8%에 "안 돼요"·휴무 희망. 성격 다섯을 운영과 같이 차례로(스레드 1, 대안 하나당 10초, 첫 답을 다음 성격의 출발점으로) 풀고 성격마다 첫 답까지의
 * 시간·시간 안의 결과를 적는다. 한 경우를 푸는 동안 프로세스 RSS를 100ms마다 재어 시작 때보다 가장 많이 는 값(힙 밖 — 풀이기의 네이티브
 * 메모리)을 적는다. 결과는 {@code build/roster-solver-bench.md}.
 */
@Tag("bench")
@EnabledIfSystemProperty(named = "omnime.bench.roster", matches = "true")
class RosterSolverBench {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final LocalDate START = LocalDate.of(2026, 12, 1);

    @Test
    void measures() throws IOException {
        long beforeLoad = rssKb();
        CpSatRosterSolver solver = new CpSatRosterSolver();
        long loadStarted = System.nanoTime();
        solver.warmUp();
        long loadMillis = (System.nanoTime() - loadStarted) / 1_000_000;
        long afterLoad = rssKb();
        StringBuilder out = new StringBuilder();
        out.append("# 근무표 풀이기 실측\n\n")
                .append("- 기계: ")
                .append(System.getProperty("os.name"))
                .append(' ')
                .append(System.getProperty("os.arch"))
                .append(", 코어 ")
                .append(Runtime.getRuntime().availableProcessors())
                .append(", 자바 ")
                .append(System.getProperty("java.version"))
                .append('\n')
                .append("- 네이티브 불러오기 + 작은 모델: ")
                .append(loadMillis)
                .append(" ms, RSS ")
                .append(beforeLoad / 1024)
                .append(" → ")
                .append(afterLoad / 1024)
                .append(" MB\n\n")
                .append("| 기간 | 사람 | 근무×포지션 | 칸 변수 | 성격 | 첫 답(ms) | 결과(10초 안) | 걸린 시간(ms) | 어긴 칸 | 경우 RSS 증가(MB) |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|\n");
        for (int days : new int[] {14, 31}) {
            for (int people : new int[] {10, 20, 30, 50, 100}) {
                measure(solver, days, people, out);
                Files.writeString(Path.of("build/roster-solver-bench.md"), out.toString());
            }
        }
        System.out.println(out);
    }

    private static void measure(CpSatRosterSolver solver, int days, int people, StringBuilder out) {
        Random random = new Random(42L * days + people);
        RuleBook rules = rules(people);
        List<RosterMember> members = members(people, random);
        SubmittedRequests requests = requests(members, days, random);
        RosterSheet sheet = new RosterSheet(
                START,
                START.plusDays(days - 1),
                rules,
                members,
                List.of(),
                List.of(),
                Set.of(),
                PublishedNeighbours.NONE,
                requests);
        SolveProblem problem = SolveProblems.of(sheet, List.of(), false);
        int variables =
                new RosterModel(problem, SolverMode.OPTIMIZE, CandidateCharacter.BALANCED.weights()).cells.size();
        System.gc();
        long base = rssKb();
        AtomicLong peak = new AtomicLong(base);
        AtomicBoolean sampling = new AtomicBoolean(true);
        Thread sampler = Thread.ofPlatform().daemon(true).start(() -> {
            while (sampling.get()) {
                peak.accumulateAndGet(rssKb(), Math::max);
                try {
                    TimeUnit.MILLISECONDS.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        List<String> rows = new ArrayList<>();
        List<CandidateCell> first = List.of();
        for (CandidateCharacter character : CandidateCharacter.values()) {
            SolverAnswer answer = solver.solve(new SolverCall(
                    problem,
                    SolverMode.OPTIMIZE,
                    character.weights(),
                    character.ordinal() + 1,
                    LIMIT,
                    List.of(),
                    first,
                    null));
            if (first.isEmpty() && answer.status().found()) {
                first = answer.cells();
            }
            int violations = answer.status().found()
                    ? new com.jaeychoi.omnime.domain.roster.check.RosterRules(
                                    sheet.withAssignments(answer.cells().stream()
                                            .map(cell -> cell.toAssignment(
                                                    com.jaeychoi.omnime.domain.roster.AssignmentOrigin.SOLVER))
                                            .toList()))
                            .check()
                            .openWarnings()
                    : -1;
            rows.add(character.name() + " | " + (answer.firstSolutionMillis() < 0 ? "—" : answer.firstSolutionMillis())
                    + " | " + answer.status() + " | " + answer.elapsedMillis() + " | "
                    + (violations < 0 ? "—" : violations));
        }
        sampling.set(false);
        sampler.interrupt();
        long increase = Math.max(0, peak.get() - base) / 1024;
        String shape = rules.shifts().size() + "×" + rules.positions().size();
        for (String row : rows) {
            out.append("| ")
                    .append(days == 14 ? "2주" : "한 달")
                    .append(" | ")
                    .append(people)
                    .append(" | ")
                    .append(shape)
                    .append(" | ")
                    .append(variables)
                    .append(" | ")
                    .append(row)
                    .append(" | ")
                    .append(increase)
                    .append(" |\n");
        }
        System.out.println("bench " + days + "d " + people + "p done, rss +" + increase + "MB");
    }

    /** 근무 시간대 2개(오픈·마감) 또는 3개(+나이트), 포지션 3개, 기본 조건 전부. 필요 인원은 사람 수의 약 60%가 하루에 일하게. */
    private static RuleBook rules(int people) {
        List<Position> positions = List.of(
                new Position("barista", "바리스타", "바"),
                new Position("cashier", "캐셔", "캐"),
                new Position("kitchen", "주방", "주"));
        List<ShiftType> shifts = new ArrayList<>();
        shifts.add(ShiftType.of("open", "오픈", "D", LocalTime.of(7, 0), LocalTime.of(15, 0), 60, null, null));
        shifts.add(ShiftType.of("close", "마감", "E", LocalTime.of(15, 0), LocalTime.of(23, 0), 60, null, null));
        boolean night = people >= 30;
        if (night) {
            shifts.add(ShiftType.of("night", "나이트", "N", LocalTime.of(22, 0), LocalTime.of(7, 0), 60, null, null));
        }
        // 하루에 일하는 사람: 한 주 5일 상한·쉬는 날 신청을 고려해 약 60%.
        int daily = Math.max(positions.size() * 2, (int) Math.round(people * 0.6));
        List<Demand> demand = new ArrayList<>();
        int dayShifts = 2;
        int nightCount = night ? Math.max(1, daily / 10) : 0;
        int perDayShift = (daily - nightCount) / dayShifts;
        for (String shift : List.of("open", "close")) {
            int left = perDayShift;
            for (int p = 0; p < positions.size(); p++) {
                int count = p == positions.size() - 1 ? left : Math.max(1, perDayShift / positions.size());
                left -= count;
                int weekend = Math.min(9, count + (p == 0 ? 1 : 0));
                demand.add(new Demand(shift, positions.get(p).id(), Math.min(9, count), weekend));
            }
        }
        if (night) {
            demand.add(new Demand("night", "barista", Math.min(9, nightCount), Math.min(9, nightCount)));
        }
        return RuleBook.of(positions, shifts, demand, HolidayMode.WEEKEND, null, List.of());
    }

    /** 사람마다 포지션 1~2개 — 바리스타 60%, 캐셔 50%, 주방 40% 남짓, 아무것도 없으면 바리스타. */
    private static List<RosterMember> members(int people, Random random) {
        List<RosterMember> members = new ArrayList<>();
        String[] all = {"barista", "cashier", "kitchen"};
        for (int i = 0; i < people; i++) {
            List<String> positions = new ArrayList<>();
            positions.add(all[i % 3]);
            if (random.nextDouble() < 0.5) {
                String extra = all[(i + 1 + random.nextInt(2)) % 3];
                if (!positions.contains(extra)) {
                    positions.add(extra);
                }
            }
            members.add(RosterMember.newAccount(UUID.randomUUID(), positions, null, MemberJoin.START));
        }
        return members;
    }

    /** 사람 × 날의 약 8% — 반은 "안 돼요", 반은 휴무 희망. 상한(휴무 희망 4개)을 넘지 않게. */
    private static SubmittedRequests requests(List<RosterMember> members, int days, Random random) {
        List<MemberRequest> requests = new ArrayList<>();
        for (RosterMember member : members) {
            List<RequestDay> marked = new ArrayList<>();
            int offWishes = 0;
            for (int d = 0; d < days; d++) {
                double roll = random.nextDouble();
                if (roll < 0.04) {
                    marked.add(new RequestDay(START.plusDays(d), RequestKind.UNAVAILABLE, null));
                } else if (roll < 0.08 && offWishes < 4) {
                    marked.add(new RequestDay(START.plusDays(d), RequestKind.OFF_WISH, null));
                    offWishes++;
                }
            }
            requests.add(new MemberRequest(member.memberId(), marked, null, null, java.time.Instant.EPOCH));
        }
        return SubmittedRequests.of(requests);
    }

    /** 프로세스 RSS(KB) — 리눅스는 /proc, 그 밖(macOS)은 ps. */
    static long rssKb() {
        try {
            Path status = Path.of("/proc/self/status");
            if (Files.exists(status)) {
                for (String line : Files.readAllLines(status)) {
                    if (line.startsWith("VmRSS:")) {
                        return Long.parseLong(line.replaceAll("[^0-9]", ""));
                    }
                }
            }
            Process ps = new ProcessBuilder(
                            "ps",
                            "-o",
                            "rss=",
                            "-p",
                            Long.toString(ProcessHandle.current().pid()))
                    .redirectErrorStream(true)
                    .start();
            String text = new String(ps.getInputStream().readAllBytes()).strip();
            ps.waitFor();
            return Long.parseLong(text);
        } catch (IOException | InterruptedException | NumberFormatException e) {
            return 0;
        }
    }
}

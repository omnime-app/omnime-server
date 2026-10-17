package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleMeaningVector;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetResolution;
import com.jaeychoi.omnime.domain.interpretation.ai.TargetMatchingBridge;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

/**
 * <b>변경·취소의 대상 찾기 점수식을 바꾸면 맞게 찾는 것이 늘고 엉뚱한 것을 고르는 일은 늘지 않는가.</b>
 *
 * <p>지어낸 요청과 달력({@code target-matching/cases.json})을 실제 로컬 임베딩 모델로 재고, 지금의 식과
 * 후보 식들을 같은 판정 규칙(유형별 문턱, 1·2위 차 0.1)에 태워 칸별로 센다. {@code PRODUCTION}은 운영 코드
 * {@link ResolveScheduleTarget}을 그대로 돌려 벤치마크가 다시 짠 계산과 한 건도 어긋나지 않는지 먼저
 * 확인한다 — 어긋나면 나머지 표는 믿을 수 없다. M1(요청 기준 저울 · 시각 0.05 · 확정 하한 0.88) 이전의 식은
 * {@code BEFORE_M1}으로 남겨 비교한다.
 *
 * <p>의미 벡터로 먼 일정을 더 모으는 길(3단계 3-5)은 운영 코드에 저장 벡터를 흉내 낸 조회를 물려 따로 잰다
 * — 켜기 전과 뒤의 운영 결과를 사례마다 견준다.
 *
 * <p>기본으로 돌지 않는다. 모델 파일이 {@code ~/.omnime/models/multilingual-e5-small}에 있어야 하고
 * 무엇이 옳은지 판정하지 않는 측정이라 CI 목록에 있을 것이 아니다.
 * <pre>
 * ./gradlew :infrastructure:ai:test --tests '*TargetMatchingBenchmark' -Domnime.bench=true
 * </pre>
 * 표는 표준 출력과 {@code infrastructure/ai/build/target-matching-benchmark.txt}(또는
 * {@code -Domnime.bench.out=경로})에 남는다.
 */
@EnabledIfSystemProperty(named = "omnime.bench", matches = "true")
class TargetMatchingBenchmark {

    private static final ZoneOffset SEOUL = ZoneOffset.ofHours(9);

    /** 운영 값({@code application-interpretation.yml}의 target-matching)과 같다. */
    private static final Duration PROXIMITY_WINDOW = Duration.ofDays(7);

    private static final double MINIMUM_SCORE = 0.6;
    private static final double CANCEL_MINIMUM_SCORE = 0.7;
    private static final double MINIMUM_MARGIN = 0.1;
    private static final int FETCH_LIMIT = 20;
    private static final int MAXIMUM_TARGETS = 5;
    private static final int MAXIMUM_CANDIDATES = 5;

    private final EmbeddingGateway gateway = new CachingGateway(new LocalEmbeddingGateway(new AiProperties.Embedding(
            "multilingual-e5-small",
            System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small",
            "intfloat/multilingual-e5-small",
            "onnx/model_qint8_avx512_vnni.onnx",
            384,
            256,
            false)));

    // ---------------------------------------------------------------- 점수식

    /** 질의·시각·출처의 몫. */
    record Weights(double query, double time, double origin) {}

    /**
     * 점수식 하나와 그 문턱. {@code weights}는 (범위를 말했는가, 요청 출처, 후보 출처)를 받는다.
     */
    record Variant(
            String name,
            WeightRule weights,
            boolean rescale,
            double updateThreshold,
            double cancelThreshold,
            double margin,
            double confirmBar,
            boolean productionRules) {

        /**
         * {@code productionRules}가 참이면 운영에만 있는 두 규칙을 더 건다 — 날짜 없는 요청에서 지난 일정 낮추기
         * (past-penalty 0.1)와 말한 기간이 비었을 때 앞뒤 3일로 넓혀 "비슷한 일정"만 내밀기.
         */
        Variant(
                String name,
                WeightRule weights,
                boolean rescale,
                double updateThreshold,
                double cancelThreshold,
                double margin,
                double confirmBar) {
            this(name, weights, rescale, updateThreshold, cancelThreshold, margin, confirmBar, false);
        }

        Variant(String name, WeightRule weights, double cancelThreshold) {
            this(name, weights, cancelThreshold, 0);
        }

        Variant(String name, WeightRule weights, double cancelThreshold, double confirmBar) {
            this(name, weights, false, MINIMUM_SCORE, cancelThreshold, MINIMUM_MARGIN, confirmBar);
        }

        /** 유사도를 다시 편 식. 문턱과 차는 지금 값 그대로. */
        static Variant rescaled(String name, WeightRule weights) {
            return new Variant(name, weights, true, MINIMUM_SCORE, CANCEL_MINIMUM_SCORE, MINIMUM_MARGIN, 0);
        }
    }

    @FunctionalInterface
    interface WeightRule {
        Weights of(boolean ranged, InterpretationOrigin request, InterpretationOrigin candidate);
    }

    private static final WeightRule BEFORE_M1_RULE =
            (ranged, request, candidate) -> ranged ? new Weights(0.75, 0, 0.25) : new Weights(0.6, 0.2, 0.2);

    /** M1(짝 기준): 요청과 후보가 <b>둘 다</b> 표시 없는 경로일 때만 출처 몫을 빼고 나머지를 키운다. */
    private static final WeightRule M1_PAIR_RULE = (ranged, request, candidate) ->
            TargetMatchingBridge.silentUserPath(request) && TargetMatchingBridge.silentUserPath(candidate)
                    ? (ranged ? new Weights(1.0, 0, 0) : new Weights(0.75, 0.25, 0))
                    : BEFORE_M1_RULE.of(ranged, request, candidate);

    /** M1(요청 기준): 요청이 표시 없는 경로면 후보가 어디서 왔든 출처 몫을 뺀다. */
    private static final WeightRule M1_REQUEST_RULE =
            (ranged, request, candidate) -> TargetMatchingBridge.silentUserPath(request)
                    ? (ranged ? new Weights(1.0, 0, 0) : new Weights(0.75, 0.25, 0))
                    : BEFORE_M1_RULE.of(ranged, request, candidate);

    /**
     * M1req에서 범위 없는 요청의 시각 몫만 {@code timeWeight}로 바꾼다. 가까운 날이 이름 맞는 일정을 이기는 문제
     * ("이사 준비"가 가장 가까운 "마트 장보기"로 가는 것)를 누르려는 것이다.
     */
    private static WeightRule m1Request(double timeWeight) {
        return (ranged, request, candidate) -> TargetMatchingBridge.silentUserPath(request)
                ? (ranged ? new Weights(1.0, 0, 0) : new Weights(1.0 - timeWeight, timeWeight, 0))
                : BEFORE_M1_RULE.of(ranged, request, candidate);
    }

    private static final WeightRule M1_REQUEST_TIME_010 = m1Request(0.1);
    private static final WeightRule M1_REQUEST_TIME_005 = m1Request(0.05);

    /** 이 모델의 유사도 바닥. 관계없는 일정끼리도 이 아래로 거의 내려가지 않는다(첫 실측). */
    private static final double SIMILARITY_FLOOR = 0.75;

    /** 운영에서 날짜 없는 요청의 지난 일정·해낸 할 일에서 빼는 값({@code past-penalty}). */
    private static final double PAST_PENALTY = 0.1;

    /** 운영에서 말한 기간이 비었을 때 앞뒤로 넓히는 날 수({@code widen-days}). */
    private static final int WIDEN_DAYS = 3;

    /** 지금 운영(M1 이후): 요청 기준 저울 + 범위 없는 요청의 시각 0.05 + 확정 하한 0.88 + 지난 일정 낮추기 + 넓히기. */
    private static final Variant PRODUCTION = new Variant(
            "PRODUCTION", m1Request(0.05), false, MINIMUM_SCORE, CANCEL_MINIMUM_SCORE, MINIMUM_MARGIN, 0.88, true);

    private static final List<Variant> VARIANTS = List.of(
            PRODUCTION,
            new Variant("BEFORE_M1", BEFORE_M1_RULE, CANCEL_MINIMUM_SCORE),
            new Variant("M1", M1_PAIR_RULE, CANCEL_MINIMUM_SCORE),
            new Variant("M1+취소0.75", M1_PAIR_RULE, 0.75),
            new Variant("M1req", M1_REQUEST_RULE, CANCEL_MINIMUM_SCORE),
            new Variant("M1req+취소0.75", M1_REQUEST_RULE, 0.75),
            // 문턱은 그대로 두고, 1위가 이 점수에 못 미치면 확정하지 않고 고르게 한다(홀로 남은 후보 포함).
            new Variant("M1req+확정0.85", M1_REQUEST_RULE, CANCEL_MINIMUM_SCORE, 0.85),
            new Variant("M1req+확정0.88", M1_REQUEST_RULE, CANCEL_MINIMUM_SCORE, 0.88),
            new Variant("M1req+시각0.1", M1_REQUEST_TIME_010, CANCEL_MINIMUM_SCORE),
            new Variant("M1req+시각0.05", M1_REQUEST_TIME_005, CANCEL_MINIMUM_SCORE),
            new Variant("M1req+시각0.05+확정0.88", M1_REQUEST_TIME_005, CANCEL_MINIMUM_SCORE, 0.88),
            // 유사도를 (sim − 0.75) / 0.25로 다시 펴서 0~1을 실제로 쓰게 한다. 문턱·차는 지금 값.
            Variant.rescaled("R-CURRENT", BEFORE_M1_RULE),
            Variant.rescaled("R-M1req", M1_REQUEST_RULE),
            Variant.rescaled("R-M1req+시각0.05", M1_REQUEST_TIME_005),
            // 아래는 훑기에서 고른 값이다 — 120건 지어낸 데이터에 맞췄으므로 과적합 위험이 크다.
            new Variant("R-M1req+시각0.05 튜닝(변경0.35/취소0.45/차0.10)", M1_REQUEST_TIME_005, true, 0.35, 0.45, 0.10, 0),
            new Variant("R-M1req+시각0.05 튜닝(변경0.35/취소0.45/차0.20)", M1_REQUEST_TIME_005, true, 0.35, 0.45, 0.20, 0),
            new Variant("R-M1req+시각0.05 여유(변경0.40/취소0.50/차0.15)", M1_REQUEST_TIME_005, true, 0.40, 0.50, 0.15, 0));

    // ---------------------------------------------------------------- 데이터

    record Event(String id, ScheduleTargetCandidate candidate, List<DayOfWeek> repeat, boolean todo) {}

    record Case(
            String id,
            String calendar,
            ProposalType type,
            ScheduleReference reference,
            InterpretationOrigin origin,
            String originLabel,
            String expect,
            String tag) {

        boolean hasRangeCase() {
            return reference.hasRange();
        }

        boolean expectsNone() {
            return "NONE".equals(expect);
        }

        String originGroup() {
            if (originLabel == null || List.of("text", "voice", "image").contains(originLabel)) {
                return "앱 입력";
            }
            return "share".equals(originLabel) ? "공유하기" : "메신저";
        }
    }

    enum Outcome {
        CORRECT("맞게 확정"),
        WRONG("엉뚱하게 확정"),
        AMBIG_WITH("고르기(정답 있음)"),
        AMBIG_WITHOUT("고르기(정답 없음)"),
        MISSED("있는데 못 찾음"),
        CORRECT_NONE("없어서 못 찾음(정답)");

        final String label;

        Outcome(String label) {
            this.label = label;
        }
    }

    /** 못 찾았을 때 {@code ids}는 "비슷한 일정"으로 싣는 것들이다(운영의 weakCandidates). */
    record Decision(String kind, List<String> ids) {}

    /** 운영과 같다 — 못 찾았을 때 이 점수 이상인 것을 이 수만큼 "비슷한 일정"으로 싣는다. */
    private static final double WEAK_CANDIDATE_FLOOR = 0.35;

    private static final int WEAK_CANDIDATE_COUNT = 3;

    record ScoredEvent(Event event, double similarity, double time, double affinity, double score) {}

    private OffsetDateTime now;
    private final Map<String, List<Event>> calendars = new LinkedHashMap<>();
    private final Map<UUID, String> idOf = new HashMap<>();
    private final List<Case> cases = new ArrayList<>();

    /** 관련 하한(검색어 유사도가 이 아래면 후보가 아님)을 훑는다 — 운영 코드 그대로, 의미 벡터로 더 모으기 켬(2026-10-17). */
    private static final double[] RELEVANCE_FLOORS = {0, 0.80, 0.82, 0.83, 0.84, 0.85, 0.86};

    @Test
    void relevanceFloors() throws IOException {
        load();
        StringBuilder out = new StringBuilder("## 관련 하한 훑기 (운영 코드, 의미 벡터 켬)\n");
        out.append("| 하한 | 맞게 확정 | 엉뚱하게 확정 | 고르기(정답 있음) | 고르기(정답 없음) | 비슷한 일정에 정답 | 있는데 못 찾음 |"
                + " 정말 없음 → 못 찾음 | 정말 없음 → 고르기 | 나쁨 |\n|---|---|---|---|---|---|---|---|---|---|\n");
        StringBuilder changed = new StringBuilder("\n### 하한 0.84에서 바뀐 사례\n");
        Map<String, String> before = new LinkedHashMap<>();
        for (double floor : RELEVANCE_FLOORS) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Case c : cases) {
                String label = floorLabel(c, productionWithFloor(c, floor));
                counts.merge(label, 1, Integer::sum);
                if (floor == 0) {
                    before.put(c.id(), label);
                } else if (floor == 0.84 && !label.equals(before.get(c.id()))) {
                    changed.append("- ")
                            .append(c.id())
                            .append(" \"")
                            .append(c.reference().query())
                            .append("\" ")
                            .append(before.get(c.id()))
                            .append(" → ")
                            .append(label)
                            .append('\n');
                }
            }
            int bad = counts.getOrDefault("엉뚱하게 확정", 0)
                    + counts.getOrDefault("고르기(정답 없음)", 0)
                    + counts.getOrDefault("있는데 못 찾음", 0)
                    + counts.getOrDefault("정말 없음 → 고르기", 0);
            out.append(String.format("| %.2f |", floor));
            for (String label : List.of(
                    "맞게 확정",
                    "엉뚱하게 확정",
                    "고르기(정답 있음)",
                    "고르기(정답 없음)",
                    "비슷한 일정에 정답",
                    "있는데 못 찾음",
                    "정말 없음 → 못 찾음",
                    "정말 없음 → 고르기")) {
                out.append(' ').append(counts.getOrDefault(label, 0)).append(" |");
            }
            out.append(' ').append(bad).append(" |\n");
        }
        String text = out.append(changed).toString();
        System.out.println(text);
        Files.writeString(
                Path.of(System.getProperty("omnime.bench.out", "build/target-matching-benchmark.txt")
                        .replace(".txt", "-floors.txt")),
                text);
    }

    private Decision productionWithFloor(Case c, double floor) {
        ScheduleTargetFinder nearest = (userId, reference, limit) ->
                candidatesOf(c, reference).stream().map(Event::candidate).toList();
        ResolveScheduleTarget resolver = new ResolveScheduleTarget(
                withStoredMeanings(c, nearest),
                gateway,
                PROXIMITY_WINDOW,
                MINIMUM_SCORE,
                CANCEL_MINIMUM_SCORE,
                MINIMUM_MARGIN,
                FETCH_LIMIT,
                MAXIMUM_TARGETS,
                MAXIMUM_CANDIDATES,
                WEAK_CANDIDATE_FLOOR,
                WEAK_CANDIDATE_COUNT,
                3,
                0.1,
                null,
                0.88,
                5000,
                20,
                null,
                Duration.ofMinutes(30),
                Duration.ofDays(1),
                floor);
        ScheduleTargetResolution resolution =
                resolver.resolve(UUID.randomUUID(), c.type(), c.reference(), now, c.origin());
        if (resolution.isResolved()) {
            return new Decision(
                    "RESOLVED", resolution.scheduleIds().stream().map(idOf::get).toList());
        }
        if (resolution.isAmbiguous()) {
            return new Decision(
                    "AMBIGUOUS",
                    resolution.candidates().stream()
                            .map(candidate -> idOf.get(candidate.scheduleId()))
                            .toList());
        }
        return new Decision(
                "NOT_FOUND",
                resolution.weakCandidates().stream()
                        .map(candidate -> idOf.get(candidate.scheduleId()))
                        .toList());
    }

    /** 못 찾았을 때 비슷한 일정에 정답이 있으면 사용자가 거기서 고른다 — 잘 된 것으로 센다. */
    private static String floorLabel(Case c, Decision d) {
        if (c.expectsNone()) {
            return "AMBIGUOUS".equals(d.kind()) || "RESOLVED".equals(d.kind()) ? "정말 없음 → 고르기" : "정말 없음 → 못 찾음";
        }
        return switch (d.kind()) {
            case "RESOLVED" -> d.ids().getFirst().equals(c.expect()) ? "맞게 확정" : "엉뚱하게 확정";
            case "AMBIGUOUS" -> d.ids().contains(c.expect()) ? "고르기(정답 있음)" : "고르기(정답 없음)";
            default -> d.ids().contains(c.expect()) ? "비슷한 일정에 정답" : "있는데 못 찾음";
        };
    }

    @Test
    void compareFormulas() throws IOException {
        load();
        StringBuilder out = new StringBuilder();

        // 1) 운영 코드와 같은 계산인지 먼저 확인한다.
        int mismatches = 0;
        for (Case c : cases) {
            Decision mine = decide(c, PRODUCTION);
            Decision real = production(c, false);
            if (!mine.equals(real)) {
                mismatches++;
                out.append("운영과 어긋남 ")
                        .append(c.id())
                        .append(": 벤치 ")
                        .append(mine)
                        .append(" / 운영 ")
                        .append(real)
                        .append('\n');
            }
        }
        out.append(String.format(
                "운영 코드(ResolveScheduleTarget) 대조 — PRODUCTION: %d건 중 어긋남 %d건%n%n", cases.size(), mismatches));

        // 2) 데이터 개요.
        out.append(String.format(
                "사례 %d건 — 정답 있음 %d / 정말 없음 %d%n",
                cases.size(),
                cases.stream().filter(c -> !c.expectsNone()).count(),
                cases.stream().filter(Case::expectsNone).count()));
        out.append("유형: ").append(countBy(cases, c -> c.type().name())).append('\n');
        out.append("범위: ")
                .append(countBy(cases, TargetMatchingBenchmark::rangeLabel))
                .append('\n');
        out.append("출처: ").append(countBy(cases, Case::originGroup)).append("\n\n");

        // 3) 식별 칸 집계.
        Map<String, Map<String, Outcome>> outcomes = new LinkedHashMap<>();
        for (Variant v : VARIANTS) {
            Map<String, Outcome> perCase = new LinkedHashMap<>();
            for (Case c : cases) {
                perCase.put(c.id(), classify(c, decide(c, v)));
            }
            outcomes.put(v.name(), perCase);
        }
        out.append(keyNumbers(outcomes));
        out.append(table("전체", cases, outcomes));
        for (String type : List.of("UPDATE", "CANCEL", "ADD_STEPS")) {
            out.append(table("유형 " + type, filter(c -> c.type().name().equals(type)), outcomes));
        }
        out.append(table("범위 있음", filter(Case::hasRangeCase), outcomes));
        out.append(table("범위 없음", filter(c -> !c.hasRangeCase()), outcomes));
        for (String group : List.of("앱 입력", "공유하기", "메신저")) {
            out.append(table("출처 " + group, filter(c -> c.originGroup().equals(group)), outcomes));
        }
        out.append(table("정답 있음", filter(c -> !c.expectsNone()), outcomes));
        out.append(table("정말 없음(오탐 측정)", filter(Case::expectsNone), outcomes));
        out.append("## '있는데 못 찾음' 가운데 \"비슷한 일정\" 3건에 정답이 들어 있던 수\n");
        for (Variant v : VARIANTS) {
            long missed = 0;
            long offered = 0;
            for (Case c : cases) {
                if (outcomes.get(v.name()).get(c.id()) == Outcome.MISSED) {
                    missed++;
                    if (decide(c, v).ids().contains(c.expect())) {
                        offered++;
                    }
                }
            }
            out.append(String.format("%-16s %d건 중 %d건%n", v.name(), missed, offered));
        }
        out.append('\n');

        // 4) 식마다 결과가 달라진 사례.
        out.append("## 식마다 결과가 달라진 사례\n");
        for (Case c : cases) {
            List<String> row = new ArrayList<>();
            boolean differs = false;
            Outcome first = outcomes.get("BEFORE_M1").get(c.id());
            for (Variant v : VARIANTS) {
                Outcome o = outcomes.get(v.name()).get(c.id());
                differs |= o != first;
                row.add(v.name() + "=" + o.label);
            }
            if (differs) {
                out.append(String.format(
                        "%s [%s/%s/%s] \"%s\" 정답 %s — %s%n",
                        c.id(),
                        c.type(),
                        rangeLabel(c),
                        c.originGroup(),
                        c.reference().query(),
                        c.expect(),
                        String.join(", ", row)));
            }
        }
        out.append('\n');

        // 5) 엉뚱하게 확정된 사례.
        out.append("## 엉뚱하게 확정된 사례 (식별)\n");
        for (Variant v : VARIANTS) {
            for (Case c : cases) {
                if (outcomes.get(v.name()).get(c.id()) == Outcome.WRONG) {
                    out.append(String.format("%-14s %s\n", v.name(), describe(c, v)));
                }
            }
        }
        out.append('\n');

        // 6) 유사도 분포.
        out.append(similarityDistribution());

        // 7) 문턱을 옮겨 보면 (M1, 유형별).
        out.append(thresholdSweep());
        out.append(cancelSweep());
        out.append(robustnessGrid());

        // 8) 사례별 상세.
        out.append(meaningRecall());

        out.append("## 사례별 상세 (상위 3건, sim=질의 유사도, 점수는 BEFORE_M1 / M1)\n");
        for (Case c : cases) {
            out.append(detail(c));
        }

        String text = out.toString();
        System.out.println(text);
        Path path = Path.of(System.getProperty("omnime.bench.out", "build/target-matching-benchmark.txt"));
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Files.writeString(path, text, StandardCharsets.UTF_8);
        System.out.println("written to " + path.toAbsolutePath());

        assertThat(mismatches)
                .as("벤치의 PRODUCTION 계산이 운영 코드와 같아야 나머지 표를 믿을 수 있다")
                .isZero();
    }

    // ---------------------------------------------------------------- 판정

    /**
     * 운영의 판정 규칙을 식 하나로 돌린다 — 문턱 → 정렬 → 하나면 확정, 1·2위 차가 0.1 이상이면 확정, 아니면 고르기.
     * {@code confirmBar}가 있으면 확정 자리에서 1위가 그 점수에 못 미칠 때 고르기로 내린다(운영에는 없는 규칙).
     */
    private Decision decide(Case c, Variant v) {
        double threshold = c.type() == ProposalType.CANCEL ? v.cancelThreshold() : v.updateThreshold();
        if (v.productionRules()) {
            return decideLikeProduction(c, v, threshold);
        }
        return decide(c, v.weights(), v.rescale(), threshold, v.margin(), v.confirmBar());
    }

    /**
     * 운영에만 있는 두 규칙을 더한 판정. 말한 기간에 후보가 없으면 앞뒤 {@link #WIDEN_DAYS}일로 넓혀 재고, 거기서 찾은
     * 것은 문턱을 넘었어도 "비슷한 일정"으로만 싣는다. 날짜 없는 요청은 지난 일정 점수에서 {@link #PAST_PENALTY}를 뺀다.
     */
    private Decision decideLikeProduction(Case c, Variant v, double threshold) {
        ScheduleReference r = c.reference();
        if (r.hasRange() && candidatesOf(c, r).isEmpty()) {
            ScheduleReference wide = r.widened(WIDEN_DAYS);
            return new Decision(
                    "NOT_FOUND",
                    computeScore(c, candidatesOf(c, wide), v.weights(), false, true).stream()
                            .sorted(Comparator.comparingDouble(ScoredEvent::score)
                                    .reversed())
                            .filter(s -> s.score() >= WEAK_CANDIDATE_FLOOR)
                            .limit(WEAK_CANDIDATE_COUNT)
                            .map(s -> s.event().id())
                            .toList());
        }
        List<ScoredEvent> all = score(c, v.weights(), false, true).stream()
                .sorted(Comparator.comparingDouble(ScoredEvent::score).reversed())
                .toList();
        return judge(all, threshold, v.margin(), v.confirmBar());
    }

    private Decision decide(Case c, WeightRule rule, double threshold, double confirmBar) {
        return decide(c, rule, false, threshold, MINIMUM_MARGIN, confirmBar);
    }

    private Decision decide(
            Case c, WeightRule rule, boolean rescale, double threshold, double margin, double confirmBar) {
        List<ScoredEvent> all = score(c, rule, rescale).stream()
                .sorted(Comparator.comparingDouble(ScoredEvent::score).reversed())
                .toList();
        return judge(all, threshold, margin, confirmBar);
    }

    private static Decision judge(List<ScoredEvent> all, double threshold, double margin, double confirmBar) {
        List<ScoredEvent> qualified =
                all.stream().filter(s -> s.score() >= threshold).toList();
        if (qualified.isEmpty()) {
            return new Decision(
                    "NOT_FOUND",
                    all.stream()
                            .filter(s -> s.score() >= WEAK_CANDIDATE_FLOOR)
                            .limit(WEAK_CANDIDATE_COUNT)
                            .map(s -> s.event().id())
                            .toList());
        }
        boolean clear = qualified.size() == 1
                || qualified.get(0).score() - qualified.get(1).score() >= margin;
        if (clear && qualified.getFirst().score() >= confirmBar) {
            return new Decision("RESOLVED", List.of(qualified.getFirst().event().id()));
        }
        return new Decision(
                "AMBIGUOUS",
                qualified.stream()
                        .limit(MAXIMUM_CANDIDATES)
                        .map(s -> s.event().id())
                        .toList());
    }

    /**
     * 운영 코드로 판정한다. 조회는 조건(기간)을 따르므로 운영의 넓혀 보기도 그대로 돈다. {@code meaning}이면 저장된
     * 의미 벡터(달력 전체, 하위 작업이면 작업만)를 내주는 조회를 물린다 — 운영에서 벡터가 다 채워진 상태다.
     */
    private Decision production(Case c, boolean meaning) {
        ScheduleTargetFinder nearest = (userId, reference, limit) ->
                candidatesOf(c, reference).stream().map(Event::candidate).toList();
        ScheduleTargetFinder finder = meaning ? withStoredMeanings(c, nearest) : nearest;
        ResolveScheduleTarget resolver = new ResolveScheduleTarget(
                finder,
                gateway,
                PROXIMITY_WINDOW,
                MINIMUM_SCORE,
                CANCEL_MINIMUM_SCORE,
                MINIMUM_MARGIN,
                FETCH_LIMIT,
                MAXIMUM_TARGETS,
                MAXIMUM_CANDIDATES);
        ScheduleTargetResolution resolution =
                resolver.resolve(UUID.randomUUID(), c.type(), c.reference(), now, c.origin());
        if (resolution.isResolved()) {
            return new Decision(
                    "RESOLVED", resolution.scheduleIds().stream().map(idOf::get).toList());
        }
        if (resolution.isAmbiguous()) {
            return new Decision(
                    "AMBIGUOUS",
                    resolution.candidates().stream()
                            .map(candidate -> idOf.get(candidate.scheduleId()))
                            .toList());
        }
        return new Decision(
                "NOT_FOUND",
                resolution.weakCandidates().stream()
                        .map(candidate -> idOf.get(candidate.scheduleId()))
                        .toList());
    }

    private static Outcome classify(Case c, Decision d) {
        return switch (d.kind()) {
            case "RESOLVED" -> d.ids().getFirst().equals(c.expect()) ? Outcome.CORRECT : Outcome.WRONG;
            case "AMBIGUOUS" -> d.ids().contains(c.expect()) ? Outcome.AMBIG_WITH : Outcome.AMBIG_WITHOUT;
            default -> c.expectsNone() ? Outcome.CORRECT_NONE : Outcome.MISSED;
        };
    }

    private List<ScoredEvent> score(Case c, WeightRule rule) {
        return score(c, rule, false);
    }

    private final Map<String, List<ScoredEvent>> scoreCache = new HashMap<>();

    /** 같은 식·같은 사례는 한 번만 잰다 — 문턱 훑기가 수천 번 부른다. */
    private List<ScoredEvent> score(Case c, WeightRule rule, boolean rescale) {
        return score(c, rule, rescale, false);
    }

    private List<ScoredEvent> score(Case c, WeightRule rule, boolean rescale, boolean pastPenalty) {
        String key = System.identityHashCode(rule) + "/" + rescale + "/" + pastPenalty + "/" + c.id();
        return scoreCache.computeIfAbsent(
                key, k -> computeScore(c, candidatesOf(c, c.reference()), rule, rescale, pastPenalty));
    }

    private List<ScoredEvent> computeScore(
            Case c, List<Event> found, WeightRule rule, boolean rescale, boolean pastPenalty) {
        if (found.isEmpty()) {
            return List.of();
        }
        List<Float> query = gateway.embedAll(List.of(c.reference().query()), EmbeddingRole.QUERY)
                .getFirst();
        List<List<Float>> passages = gateway.embedAll(
                found.stream()
                        .map(e -> TargetMatchingBridge.matchableText(e.candidate()))
                        .toList(),
                EmbeddingRole.PASSAGE);
        boolean ranged = c.reference().hasRange();
        OffsetDateTime anchor = c.reference().anchor(now);
        List<ScoredEvent> scored = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            Event e = found.get(i);
            Weights w = rule.of(ranged, c.origin(), e.candidate().origin());
            double similarity = TargetMatchingBridge.similarity(query, passages.get(i));
            double time = timeCloseness(anchor, e.candidate());
            double affinity = TargetMatchingBridge.originAffinity(
                    c.origin(), e.candidate().origin());
            // 운영과 같은 순서로 더한다 — 부동소수 끝자리가 문턱에 걸릴 수 있다.
            double measured = rescale
                    ? Math.max(0, Math.min(1, (similarity - SIMILARITY_FLOOR) / (1 - SIMILARITY_FLOOR)))
                    : similarity;
            double penalty = pastPenalty && !ranged && TargetMatchingBridge.finishedBefore(e.candidate(), now)
                    ? PAST_PENALTY
                    : 0;
            double score = w.query() * measured + w.time() * time + w.origin() * affinity - penalty;
            scored.add(new ScoredEvent(e, similarity, time, affinity, score));
        }
        return scored;
    }

    private static double timeCloseness(OffsetDateTime anchor, ScheduleTargetCandidate candidate) {
        if (candidate.recurring()) {
            return 1;
        }
        if (candidate.startAt() == null) {
            return 0;
        }
        long apart = Math.abs(ChronoUnit.MINUTES.between(anchor, candidate.startAt()));
        long span = Math.max(1, PROXIMITY_WINDOW.toMinutes());
        return Math.max(0, 1 - (double) apart / span);
    }

    /**
     * 조회가 돌려줄 후보. 범위를 말했으면 그 안에 시작하는 것(반복은 그 요일이 범위에 들면), 하위 작업이면
     * 할 일만. 명령이 가리킨 날에 가까운 순으로 상한까지 — 운영 조회와 같은 모양이다.
     */
    private List<Event> candidatesOf(Case c, ScheduleReference r) {
        OffsetDateTime anchor = r.anchor(now);
        return calendars.get(c.calendar()).stream()
                .filter(e -> !c.type().touchesSteps() || e.todo())
                .filter(e -> !r.hasRange() || inRange(e, r.from(), r.to()))
                .sorted(Comparator.comparingLong(e -> e.candidate().recurring()
                        ? 0
                        : Math.abs(
                                ChronoUnit.MINUTES.between(anchor, e.candidate().startAt()))))
                .limit(FETCH_LIMIT)
                .toList();
    }

    private static boolean inRange(Event e, OffsetDateTime from, OffsetDateTime to) {
        OffsetDateTime start = e.candidate().startAt();
        if (e.repeat().isEmpty()) {
            return (from == null || !start.isBefore(from)) && (to == null || start.isBefore(to));
        }
        LocalDate day = from.toLocalDate();
        LocalDate end = to.toLocalDate();
        for (; day.isBefore(end); day = day.plusDays(1)) {
            if (!day.isBefore(start.toLocalDate()) && e.repeat().contains(day.getDayOfWeek())) {
                return true;
            }
        }
        return false;
    }

    /** 운영 조회에 저장된 의미 벡터를 더한다. 벡터는 운영과 같은 규칙(제목 + 설명, 찾히는 쪽)으로 뜬다. */
    private ScheduleTargetFinder withStoredMeanings(Case c, ScheduleTargetFinder nearest) {
        Map<UUID, Event> byId = calendars.get(c.calendar()).stream()
                .collect(Collectors.toMap(e -> e.candidate().scheduleId(), e -> e));
        return new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return nearest.findCandidates(userId, reference, limit);
            }

            @Override
            public List<ScheduleMeaningVector> findMeaningVectors(
                    UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
                List<Event> pool = calendars.get(c.calendar()).stream()
                        .filter(e -> !todosOnly || e.todo())
                        .toList();
                List<List<Float>> vectors = gateway.embedAll(
                        pool.stream()
                                .map(e -> TargetMatchingBridge.matchableText(e.candidate()))
                                .toList(),
                        EmbeddingRole.PASSAGE);
                List<ScheduleMeaningVector> stored = new ArrayList<>();
                for (int i = 0; i < pool.size(); i++) {
                    float[] array = new float[vectors.get(i).size()];
                    for (int d = 0; d < array.length; d++) {
                        array[d] = vectors.get(i).get(d);
                    }
                    stored.add(new ScheduleMeaningVector(pool.get(i).candidate().scheduleId(), array));
                }
                return stored;
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                return scheduleIds.stream()
                        .map(byId::get)
                        .filter(e -> e != null)
                        .map(Event::candidate)
                        .toList();
            }
        };
    }

    /** 의미 벡터로 더 모으기 전과 뒤의 운영 결과. 날짜 없이 말한 요청만 달라질 수 있다. */
    private String meaningRecall() {
        List<Case> undated = filter(c -> !c.hasRangeCase());
        Map<String, Outcome> before = new LinkedHashMap<>();
        Map<String, Outcome> after = new LinkedHashMap<>();
        Map<String, Decision> afterDecision = new LinkedHashMap<>();
        for (Case c : cases) {
            before.put(c.id(), classify(c, production(c, false)));
            Decision d = production(c, true);
            afterDecision.put(c.id(), d);
            after.put(c.id(), classify(c, d));
        }
        StringBuilder sb = new StringBuilder("## 의미 벡터로 먼 일정 더 모으기 (3단계 3-5, 운영 코드 그대로)\n");
        sb.append("| 무리 | 식 |");
        for (Outcome o : Outcome.values()) {
            sb.append(' ').append(o.label).append(" |");
        }
        sb.append("\n|---|---").append("|---".repeat(Outcome.values().length)).append("|\n");
        for (Map.Entry<String, List<Case>> group : List.of(
                Map.entry("전체 " + cases.size(), cases),
                Map.entry("범위 없음 " + undated.size(), undated),
                Map.entry(
                        "먼 일정(many) " + filter(c -> c.calendar().equals("many")).size(),
                        filter(c -> c.calendar().equals("many"))))) {
            for (Map.Entry<String, Map<String, Outcome>> run :
                    List.of(Map.entry("가까운 20건만", before), Map.entry("+의미 벡터", after))) {
                Map<Outcome, Long> counts = group.getValue().stream()
                        .collect(Collectors.groupingBy(c -> run.getValue().get(c.id()), Collectors.counting()));
                sb.append("| ")
                        .append(group.getKey())
                        .append(" | ")
                        .append(run.getKey())
                        .append(" |");
                for (Outcome o : Outcome.values()) {
                    sb.append(' ').append(counts.getOrDefault(o, 0L)).append(" |");
                }
                sb.append('\n');
            }
        }
        sb.append("\n달라진 사례:\n");
        for (Case c : cases) {
            if (before.get(c.id()) != after.get(c.id())) {
                sb.append(String.format(
                        "%s [%s/%s] \"%s\" 정답 %s — %s → %s %s%n",
                        c.id(),
                        c.type(),
                        rangeLabel(c),
                        c.reference().query(),
                        c.expect(),
                        before.get(c.id()).label,
                        after.get(c.id()).label,
                        afterDecision.get(c.id())));
            }
        }
        return sb.append('\n').toString();
    }

    // ---------------------------------------------------------------- 출력

    private String table(String title, List<Case> subset, Map<String, Map<String, Outcome>> outcomes) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("## %s (%d건)%n", title, subset.size()));
        sb.append(String.format("| %-16s |", "식"));
        for (Outcome o : Outcome.values()) {
            sb.append(' ').append(o.label).append(" |");
        }
        sb.append('\n');
        sb.append("|---".repeat(Outcome.values().length + 1)).append("|\n");
        for (Variant v : VARIANTS) {
            Map<Outcome, Long> counts = subset.stream()
                    .collect(Collectors.groupingBy(c -> outcomes.get(v.name()).get(c.id()), Collectors.counting()));
            sb.append(String.format("| %-16s |", v.name()));
            for (Outcome o : Outcome.values()) {
                sb.append(' ').append(counts.getOrDefault(o, 0L)).append(" |");
            }
            sb.append('\n');
        }
        return sb.append('\n').toString();
    }

    /** 식마다 핵심 수 한 줄. */
    private String keyNumbers(Map<String, Map<String, Outcome>> outcomes) {
        StringBuilder sb = new StringBuilder("## 핵심 수 (식마다 한 줄)\n");
        sb.append("| 식 | 맞게 확정 | 엉뚱하게 확정(전체) | 엉뚱하게 확정(취소) | 고르기(정답 있음) | 고르기(정답 없음)"
                + " | 있는데 못 찾음 | 없어서 못 찾음 |\n|---|---|---|---|---|---|---|---|\n");
        for (Variant v : VARIANTS) {
            Map<String, Outcome> o = outcomes.get(v.name());
            long wrongCancel = cases.stream()
                    .filter(c -> c.type() == ProposalType.CANCEL && o.get(c.id()) == Outcome.WRONG)
                    .count();
            sb.append(String.format(
                    "| %s | %d | %d | %d | %d | %d | %d | %d |%n",
                    v.name(),
                    count(o, Outcome.CORRECT),
                    count(o, Outcome.WRONG),
                    wrongCancel,
                    count(o, Outcome.AMBIG_WITH),
                    count(o, Outcome.AMBIG_WITHOUT),
                    count(o, Outcome.MISSED),
                    count(o, Outcome.CORRECT_NONE)));
        }
        return sb.append('\n').toString();
    }

    private static long count(Map<String, Outcome> outcomes, Outcome kind) {
        return outcomes.values().stream().filter(o -> o == kind).count();
    }

    /**
     * 유형 하나에 대해 (문턱, 1·2위 차)를 훑어 <b>엉뚱한 확정 0건</b> 가운데 맞게 확정이 가장 많은 조합을 찾는다.
     * 120건 지어낸 데이터에 맞춘 값이라 과적합 위험이 크다 — 방향을 보는 용도다.
     */
    private String cancelSweep() {
        record Formula(String name, WeightRule rule, boolean rescale) {}
        record Row(double threshold, double margin, Map<Outcome, Long> counts) {}
        List<Formula> formulas = List.of(
                new Formula("M1req", M1_REQUEST_RULE, false),
                new Formula("M1req+시각0.05", M1_REQUEST_TIME_005, false),
                new Formula("R-CURRENT", BEFORE_M1_RULE, true),
                new Formula("R-M1req", M1_REQUEST_RULE, true),
                new Formula("R-M1req+시각0.05", M1_REQUEST_TIME_005, true));
        StringBuilder sb = new StringBuilder();
        for (ProposalType type : List.of(ProposalType.CANCEL, ProposalType.UPDATE, ProposalType.ADD_STEPS)) {
            List<Case> subset = filter(c -> c.type() == type);
            sb.append("## 문턱·차 훑기 — ")
                    .append(type)
                    .append(" ")
                    .append(subset.size())
                    .append("건, 엉뚱한 확정 0건 중 맞게 확정이 많은 순 (상위 5)\n");
            sb.append("| 식 | 문턱 | 1·2위 차 | 맞게 확정 | 고르기(정답 있음) | 고르기(정답 없음) | 있는데 못 찾음 | 없어서 못 찾음 |\n");
            sb.append("|---|---|---|---|---|---|---|---|\n");
            for (Formula f : formulas) {
                List<Row> rows = new ArrayList<>();
                for (int t = 0; t <= 13; t++) {
                    double threshold = 0.30 + 0.05 * t;
                    for (int m = 0; m <= 5; m++) {
                        double margin = 0.05 + 0.05 * m;
                        Map<Outcome, Long> counts = subset.stream()
                                .collect(Collectors.groupingBy(
                                        c -> classify(c, decide(c, f.rule(), f.rescale(), threshold, margin, 0)),
                                        () -> new java.util.EnumMap<>(Outcome.class),
                                        Collectors.counting()));
                        if (counts.getOrDefault(Outcome.WRONG, 0L) == 0) {
                            rows.add(new Row(threshold, margin, counts));
                        }
                    }
                }
                rows.stream()
                        .sorted(Comparator.<Row>comparingLong(r -> r.counts().getOrDefault(Outcome.CORRECT, 0L))
                                .reversed()
                                .thenComparingLong(r -> r.counts().getOrDefault(Outcome.MISSED, 0L))
                                .thenComparing(Comparator.<Row>comparingLong(
                                                r -> r.counts().getOrDefault(Outcome.AMBIG_WITH, 0L))
                                        .reversed()))
                        .limit(5)
                        .forEach(r -> sb.append(String.format(
                                "| %s | %.2f | %.2f | %d | %d | %d | %d | %d |%n",
                                f.name(),
                                r.threshold(),
                                r.margin(),
                                r.counts().getOrDefault(Outcome.CORRECT, 0L),
                                r.counts().getOrDefault(Outcome.AMBIG_WITH, 0L),
                                r.counts().getOrDefault(Outcome.AMBIG_WITHOUT, 0L),
                                r.counts().getOrDefault(Outcome.MISSED, 0L),
                                r.counts().getOrDefault(Outcome.CORRECT_NONE, 0L))));
                if (rows.isEmpty()) {
                    sb.append("| ").append(f.name()).append(" | 엉뚱한 확정 0건인 조합 없음 | | | | | | |\n");
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** 고른 점 둘레에서 결과가 얼마나 흔들리는지. 한 칸 옆에서 엉뚱한 확정이 생기면 그 값은 칼날 위에 있다. */
    private String robustnessGrid() {
        StringBuilder sb = new StringBuilder("## 둘레 확인 — R-M1req+시각0.05, 칸마다 \"맞게 확정/엉뚱하게 확정/있는데 못 찾음\"\n");
        for (ProposalType type : List.of(ProposalType.CANCEL, ProposalType.UPDATE, ProposalType.ADD_STEPS)) {
            List<Case> subset = filter(c -> c.type() == type);
            sb.append("### ").append(type).append('\n');
            sb.append("| 문턱 \\ 차 | 0.05 | 0.10 | 0.15 | 0.20 | 0.25 |\n|---|---|---|---|---|---|\n");
            for (int t = 0; t <= 6; t++) {
                double threshold = 0.30 + 0.05 * t;
                sb.append(String.format("| %.2f |", threshold));
                for (int m = 0; m <= 4; m++) {
                    double margin = 0.05 + 0.05 * m;
                    Map<Outcome, Long> counts = subset.stream()
                            .collect(Collectors.groupingBy(
                                    c -> classify(c, decide(c, M1_REQUEST_TIME_005, true, threshold, margin, 0)),
                                    Collectors.counting()));
                    sb.append(String.format(
                            " %d/%d/%d |",
                            counts.getOrDefault(Outcome.CORRECT, 0L),
                            counts.getOrDefault(Outcome.WRONG, 0L),
                            counts.getOrDefault(Outcome.MISSED, 0L)));
                }
                sb.append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String describe(Case c, Variant v) {
        List<ScoredEvent> ranked = score(c, v.weights(), v.rescale()).stream()
                .sorted(Comparator.comparingDouble(ScoredEvent::score).reversed())
                .toList();
        ScoredEvent top = ranked.getFirst();
        String expected = c.expectsNone()
                ? "없음"
                : ranked.stream()
                        .filter(s -> s.event().id().equals(c.expect()))
                        .findFirst()
                        .map(s -> String.format(
                                "%s \"%s\" sim %.3f 점수 %.3f",
                                s.event().id(), s.event().candidate().title(), s.similarity(), s.score()))
                        .orElse(c.expect() + " (후보에 없음)");
        String second = ranked.size() > 1 ? String.format("%.3f", ranked.get(1).score()) : "-";
        return String.format(
                "%s [%s/%s/%s] \"%s\" → %s \"%s\" sim %.3f 점수 %.3f (2위 %s) | 정답: %s",
                c.id(),
                c.type(),
                rangeLabel(c),
                c.originGroup(),
                c.reference().query(),
                top.event().id(),
                top.event().candidate().title(),
                top.similarity(),
                top.score(),
                second,
                expected);
    }

    private String similarityDistribution() {
        List<Double> correct = new ArrayList<>();
        List<Double> topDistractor = new ArrayList<>();
        List<Double> gap = new ArrayList<>();
        List<Double> noneTop = new ArrayList<>();
        Map<String, List<Double>> correctByType = new LinkedHashMap<>();
        Map<String, List<Double>> noneByType = new LinkedHashMap<>();
        for (Case c : cases) {
            List<ScoredEvent> scored = score(c, BEFORE_M1_RULE);
            if (scored.isEmpty()) {
                continue;
            }
            if (c.expectsNone()) {
                double top = scored.stream()
                        .mapToDouble(ScoredEvent::similarity)
                        .max()
                        .orElse(0);
                noneTop.add(top);
                noneByType
                        .computeIfAbsent(c.type().name(), k -> new ArrayList<>())
                        .add(top);
                continue;
            }
            double right = scored.stream()
                    .filter(s -> s.event().id().equals(c.expect()))
                    .mapToDouble(ScoredEvent::similarity)
                    .findFirst()
                    .orElse(Double.NaN);
            if (Double.isNaN(right)) {
                continue;
            }
            correct.add(right);
            correctByType
                    .computeIfAbsent(c.type().name(), k -> new ArrayList<>())
                    .add(right);
            scored.stream()
                    .filter(s -> !s.event().id().equals(c.expect()))
                    .mapToDouble(ScoredEvent::similarity)
                    .max()
                    .ifPresent(d -> {
                        topDistractor.add(d);
                        gap.add(right - d);
                    });
        }
        StringBuilder sb = new StringBuilder("## 질의 유사도(sim) 분포 — 가중치를 곱하기 전 값\n");
        sb.append("| 무리 | 건수 | 최소 | 25% | 중앙 | 75% | 최대 |\n|---|---|---|---|---|---|---|\n");
        sb.append(stats("정답 일정", correct));
        sb.append(stats("같은 사례의 가장 가까운 오답", topDistractor));
        sb.append(stats("정답 − 가장 가까운 오답", gap));
        sb.append(stats("정말 없음: 가장 가까운 후보", noneTop));
        correctByType.forEach((type, values) -> sb.append(stats("정답 일정 · " + type, values)));
        noneByType.forEach((type, values) -> sb.append(stats("정말 없음 · " + type, values)));
        sb.append('\n');
        sb.append("정답 sim이 문턱 환산값 아래인 수 (M1 범위 있음은 sim 그대로가 점수): ");
        for (double t : List.of(0.6, 0.7, 0.75, 0.8, 0.85, 0.9, 0.933)) {
            long below = correct.stream().filter(v -> v < t).count();
            long noneAbove = noneTop.stream().filter(v -> v >= t).count();
            sb.append(String.format(
                    "%n  sim %.3f: 정답이 아래 %d/%d, 없는 사례의 최근접이 위 %d/%d",
                    t, below, correct.size(), noneAbove, noneTop.size()));
        }
        return sb.append("\n\n").toString();
    }

    private String thresholdSweep() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, WeightRule> rule :
                Map.of("M1", M1_PAIR_RULE, "M1req", M1_REQUEST_RULE).entrySet().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .toList()) {
            sb.append("## 문턱을 옮겨 보면 (").append(rule.getKey()).append(", 앱 입력 사례만, 유형별)\n");
            sb.append("| 유형 | 문턱 | 맞게 확정 | 엉뚱하게 확정 | 고르기(정답 있음) | 고르기(정답 없음) | 있는데 못 찾음 | 없어서 못 찾음 |\n");
            sb.append("|---|---|---|---|---|---|---|---|\n");
            for (ProposalType type : List.of(ProposalType.UPDATE, ProposalType.CANCEL, ProposalType.ADD_STEPS)) {
                List<Case> subset =
                        filter(c -> c.type() == type && c.originGroup().equals("앱 입력"));
                for (int step = 0; step <= 6; step++) {
                    double threshold = 0.60 + 0.05 * step;
                    Map<Outcome, Long> counts = subset.stream()
                            .collect(Collectors.groupingBy(
                                    c -> classify(c, decide(c, rule.getValue(), threshold, 0)), Collectors.counting()));
                    sb.append(String.format("| %s | %.2f |", type, threshold));
                    for (Outcome o : Outcome.values()) {
                        sb.append(' ').append(counts.getOrDefault(o, 0L)).append(" |");
                    }
                    sb.append('\n');
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private String detail(Case c) {
        List<ScoredEvent> current = score(c, BEFORE_M1_RULE);
        Map<String, Double> m1 = score(c, M1_PAIR_RULE).stream()
                .collect(Collectors.toMap(s -> s.event().id(), ScoredEvent::score));
        String top = current.stream()
                .sorted(Comparator.comparingDouble(ScoredEvent::similarity).reversed())
                .limit(3)
                .map(s -> String.format(
                        "%s%s \"%s\" sim %.3f 점수 %.3f/%.3f",
                        s.event().id().equals(c.expect()) ? "*" : "",
                        s.event().id(),
                        s.event().candidate().title(),
                        s.similarity(),
                        s.score(),
                        m1.get(s.event().id())))
                .collect(Collectors.joining("; "));
        return String.format(
                "%s [%s/%s/%s/%s] \"%s\" 정답 %s | 후보 %d | %s | PRODUCTION %s, BEFORE_M1 %s%n",
                c.id(),
                c.type(),
                rangeLabel(c),
                c.originGroup(),
                c.tag(),
                c.reference().query(),
                c.expect(),
                current.size(),
                top.isEmpty() ? "(후보 없음)" : top,
                decide(c, VARIANTS.get(0)),
                decide(c, VARIANTS.get(1)));
    }

    private static String stats(String label, List<Double> values) {
        if (values.isEmpty()) {
            return String.format("| %s | 0 | - | - | - | - | - |%n", label);
        }
        List<Double> sorted = values.stream().sorted().toList();
        return String.format(
                "| %s | %d | %.3f | %.3f | %.3f | %.3f | %.3f |%n",
                label,
                sorted.size(),
                sorted.getFirst(),
                quantile(sorted, 0.25),
                quantile(sorted, 0.5),
                quantile(sorted, 0.75),
                sorted.getLast());
    }

    private static double quantile(List<Double> sorted, double q) {
        double position = q * (sorted.size() - 1);
        int lower = (int) Math.floor(position);
        int upper = (int) Math.ceil(position);
        return sorted.get(lower) + (sorted.get(upper) - sorted.get(lower)) * (position - lower);
    }

    private static String rangeLabel(Case c) {
        return c.reference().hasRange() ? "범위" : "범위없음";
    }

    private List<Case> filter(Predicate<Case> predicate) {
        return cases.stream().filter(predicate).toList();
    }

    private static <T> Map<String, Long> countBy(List<T> items, Function<T, String> key) {
        return items.stream().collect(Collectors.groupingBy(key, LinkedHashMap::new, Collectors.counting()));
    }

    // ---------------------------------------------------------------- 읽기

    private void load() throws IOException {
        JsonNode root;
        try (InputStream in = getClass().getResourceAsStream("/target-matching/cases.json")) {
            root = new ObjectMapper().readTree(in);
        }
        now = time(root.get("now").asText());
        root.get("calendars").fields().forEachRemaining(entry -> {
            List<Event> events = new ArrayList<>();
            for (JsonNode node : entry.getValue()) {
                String id = node.get("id").asText();
                UUID uuid = UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
                idOf.put(uuid, id);
                List<DayOfWeek> repeat = new ArrayList<>();
                if (node.has("repeat")) {
                    node.get("repeat").forEach(day -> repeat.add(weekday(day.asText())));
                }
                events.add(new Event(
                        id,
                        new ScheduleTargetCandidate(
                                uuid,
                                node.get("title").asText(),
                                node.hasNonNull("memo") ? node.get("memo").asText() : null,
                                time(node.get("start").asText()),
                                origin(text(node, "origin")),
                                !repeat.isEmpty()),
                        repeat,
                        node.path("todo").asBoolean(false)));
            }
            calendars.put(entry.getKey(), events);
        });
        for (JsonNode node : root.get("cases")) {
            String originLabel = text(node, "origin");
            cases.add(new Case(
                    node.get("id").asText(),
                    node.get("cal").asText(),
                    ProposalType.valueOf(node.get("type").asText()),
                    new ScheduleReference(
                            ReferenceScope.ONE,
                            node.get("query").asText(),
                            node.hasNonNull("from") ? time(node.get("from").asText()) : null,
                            node.hasNonNull("to") ? time(node.get("to").asText()) : null,
                            null,
                            null),
                    origin(originLabel),
                    originLabel,
                    node.get("expect").asText(),
                    node.path("tag").asText("")));
        }
    }

    /** {@code "MON"} 같은 세 글자 요일. */
    private static DayOfWeek weekday(String abbreviation) {
        return java.util.Arrays.stream(DayOfWeek.values())
                .filter(day -> day.name().startsWith(abbreviation))
                .findFirst()
                .orElseThrow();
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static OffsetDateTime time(String value) {
        return LocalDateTime.parse(value).atOffset(SEOUL);
    }

    /** {@code "kakao/가족방"} → (kakao, 가족방). null은 앱에서 손으로 만든 것 / 출처 모름. */
    private static InterpretationOrigin origin(String label) {
        if (label == null) {
            return InterpretationOrigin.direct();
        }
        int slash = label.indexOf('/');
        return slash < 0
                ? InterpretationOrigin.of(label.toLowerCase(Locale.ROOT))
                : InterpretationOrigin.of(label.substring(0, slash), label.substring(slash + 1));
    }

    /** 같은 문장을 사례마다 다시 재지 않는다. 결과는 같고 시간만 준다. */
    private static final class CachingGateway implements EmbeddingGateway {

        private final EmbeddingGateway delegate;
        private final Map<String, List<Float>> cache = new HashMap<>();

        private CachingGateway(EmbeddingGateway delegate) {
            this.delegate = delegate;
        }

        @Override
        public String model() {
            return delegate.model();
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            List<String> missing = texts.stream()
                    .filter(t -> !cache.containsKey(role + "\u0000" + t))
                    .distinct()
                    .toList();
            if (!missing.isEmpty()) {
                List<List<Float>> vectors = delegate.embedAll(missing, role);
                for (int i = 0; i < missing.size(); i++) {
                    cache.put(role + "\u0000" + missing.get(i), vectors.get(i));
                }
            }
            return texts.stream().map(t -> cache.get(role + "\u0000" + t)).toList();
        }
    }
}

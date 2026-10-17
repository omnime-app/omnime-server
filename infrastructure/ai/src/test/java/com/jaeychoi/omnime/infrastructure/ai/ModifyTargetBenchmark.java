package com.jaeychoi.omnime.infrastructure.ai;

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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleMeaningVector;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetResolution;
import com.jaeychoi.omnime.domain.interpretation.ai.TargetMatchingBridge;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;

/**
 * <b>변경 지시문이 적은 대상(target)으로 서버가 실제로 맞는 일정을 찾는가</b>(8단계 측정 M5). {@link TargetMatchingBenchmark}는 사람이
 * 적은 완벽한 조건으로 찾기만 재고, 이것은 <b>AI가 문장에서 적은 조건</b>을 그대로 운영 코드 {@link ResolveScheduleTarget}(실제 로컬
 * 임베딩, 저장된 의미 벡터로 먼 일정 더 모으기 켬)에 태운다.
 *
 * <p>달력·문장·정답은 {@code modify-target/cases.json}에 있다. AI 답은 실제 호출이라 저장소 밖에서 만들어
 * {@code -Domnime.bench.answers=폴더}로 준다 — 폴더의 {@code <판>-<회차>.json}마다 한 줄씩 센다. 판 이름이 {@code AB}로 시작하면
 * 장소를 임베딩 글(제목+설명+장소)에 넣고 조건의 장소·종일을 쓰지 않는 서버를 흉내 낸다(후보 B). 판마다 "원문으로 찾기"(후보 C — 같은 답의
 * 검색어를 사용자 문장으로 바꿈)를 덤으로 잰다.
 *
 * <pre>
 * ./gradlew :infrastructure:ai:test --rerun --tests '*ModifyTargetBenchmark' -Domnime.bench=true -Domnime.bench.answers=…/answers
 * </pre>
 * 표는 표준 출력과 {@code infrastructure/ai/build/modify-target-benchmark.txt}(또는 {@code -Domnime.bench.out=경로})에 남는다.
 */
@EnabledIfSystemProperty(named = "omnime.bench", matches = "true")
class ModifyTargetBenchmark {

    private static final ZoneOffset SEOUL = ZoneOffset.ofHours(9);
    /** 운영 값({@code application-interpretation.yml}의 target-matching)과 같다. */
    private static final Duration PROXIMITY_WINDOW = Duration.ofDays(7);

    private static final int FETCH_LIMIT = 20;

    private final EmbeddingGateway gateway = new CachingGateway(new LocalEmbeddingGateway(new AiProperties.Embedding(
            "multilingual-e5-small",
            System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small",
            "intfloat/multilingual-e5-small",
            "onnx/model_qint8_avx512_vnni.onnx",
            384,
            256,
            false)));

    private static final ObjectMapper JSON = new ObjectMapper()
            .findAndRegisterModules()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    record Event(
            String id,
            String title,
            String memo,
            OffsetDateTime start,
            OffsetDateTime end,
            boolean allDay,
            String location,
            List<DayOfWeek> repeat,
            boolean todo) {}

    record Case(String id, String text, List<String> expect, String tag) {

        boolean expectsNone() {
            return expect.isEmpty();
        }
    }

    enum Outcome {
        CORRECT("맞게 확정"),
        WRONG("엉뚱하게 확정"),
        ASK_WITH("고르기(정답 있음)"),
        ASK_WITHOUT("고르기(정답 없음)"),
        NEARBY_WITH("비슷한 일정에 정답"),
        MISSED("있는데 못 찾음"),
        NO_TARGET("대상을 안 적음"),
        CORRECT_NONE("없어서 못 찾음(정답)");

        final String label;

        Outcome(String label) {
            this.label = label;
        }

        /** 운영은 확신이 없으면 고르게 한다(정한 것 100건 중 11건, {@link TargetMatchingBenchmark}) — 정답이 든 고르기는 잘 된 것이다. */
        boolean bad() {
            return this == WRONG || this == ASK_WITHOUT || this == MISSED || this == NO_TARGET;
        }
    }

    private OffsetDateTime now;
    private final List<Event> calendar = new ArrayList<>();
    private final List<Case> cases = new ArrayList<>();
    private final Map<UUID, String> idOf = new HashMap<>();

    @Test
    void measures() throws IOException {
        load();
        Path answers = Path.of(System.getProperty("omnime.bench.answers", "build/modify-target-answers"));
        StringBuilder report = new StringBuilder("# 변경 대상 찾기 — AI가 적은 조건으로 (M5)\n\n");
        report.append("| 판 |");
        for (Outcome o : Outcome.values()) {
            report.append(' ').append(o.label).append(" |");
        }
        report.append(" 나쁨 |\n|---")
                .append("|---".repeat(Outcome.values().length + 1))
                .append("|\n");
        StringBuilder misses = new StringBuilder("\n## 나쁨 — 엉뚱하게 확정, 정답 없는 고르기, 못 찾음, 대상을 안 적음\n");
        List<Path> files;
        try (Stream<Path> listed = Files.list(answers)) {
            files = listed.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        for (Path file : files) {
            JsonNode root = JSON.readTree(file.toFile());
            String run = root.get("variant").asText() + "-" + root.get("round").asText();
            boolean placeInText = root.get("variant").asText().startsWith("AB");
            for (double floor : FLOORS) {
                for (boolean original : List.of(false, true)) {
                    if (original && (placeInText || floor > 0)) {
                        continue;
                    }
                    String name = (original ? run + " · 원문으로(C)" : run) + (floor > 0 ? " · 하한 " + floor : "");
                    Map<Outcome, Integer> counts = new TreeMap<>();
                    for (Case c : cases) {
                        JsonNode answer = root.path("answers").path(c.id());
                        String[] detail = new String[1];
                        Outcome outcome = judge(c, answer, placeInText, original, floor, detail);
                        counts.merge(outcome, 1, Integer::sum);
                        if (outcome.bad()) {
                            misses.append("- ")
                                    .append(name)
                                    .append(" · ")
                                    .append(c.id())
                                    .append(" \"")
                                    .append(c.text())
                                    .append("\" → ")
                                    .append(outcome.label)
                                    .append(' ')
                                    .append(detail[0])
                                    .append('\n');
                        }
                    }
                    report.append("| ").append(name).append(" |");
                    int bad = 0;
                    for (Outcome o : Outcome.values()) {
                        report.append(' ').append(counts.getOrDefault(o, 0)).append(" |");
                        bad += o.bad() ? counts.getOrDefault(o, 0) : 0;
                    }
                    report.append(' ').append(bad).append(" |\n");
                }
            }
        }
        String text = report.append(misses).toString();
        System.out.println(text);
        Path out = Path.of(System.getProperty("omnime.bench.out", "build/modify-target-benchmark.txt"));
        Files.writeString(out, text);
    }

    /**
     * 검색어와 달력 일정의 유사도(운영과 같은 질의·글 모양) — "그날 맞는 일정이 없는데 엉뚱한 후보를 내미는" 일을 고칠 문턱을 고르려고
     * 잰다. 검색어마다 정답과 나머지의 유사도를 높은 순으로 남긴다.
     */
    @Test
    void similarities() throws IOException {
        load();
        StringBuilder sb = new StringBuilder("# 검색어 ↔ 일정 유사도 (multilingual-e5-small)\n\n");
        List<Event> pool = calendar;
        List<List<Float>> passages = gateway.embedAll(
                pool.stream()
                        .map(e -> TargetMatchingBridge.matchableText(candidate(e, false)))
                        .toList(),
                EmbeddingRole.PASSAGE);
        for (String[] probe : List.of(
                new String[] {"회의", "e01 e02 e03 e04"},
                new String[] {"건강검진", "e14"},
                new String[] {"점심 약속", "e11"},
                new String[] {"스케일링", "e06"},
                new String[] {"요가", "e12"},
                new String[] {"영어 스터디", "e19"},
                new String[] {"회식", "e08 e09"},
                new String[] {"발표 준비 자료 모임", "e25"},
                new String[] {"치과 서류", "e22"},
                new String[] {"등산", "e10"})) {
            List<Float> query =
                    gateway.embedAll(List.of(probe[0]), EmbeddingRole.QUERY).getFirst();
            List<String> right = List.of(probe[1].split(" "));
            List<Map.Entry<String, Double>> scored = new ArrayList<>();
            for (int i = 0; i < pool.size(); i++) {
                scored.add(Map.entry(
                        pool.get(i).id() + " " + pool.get(i).title(),
                        TargetMatchingBridge.similarity(query, passages.get(i))));
            }
            scored.sort(Map.Entry.<String, Double>comparingByValue().reversed());
            sb.append("- **").append(probe[0]).append("** ");
            for (Map.Entry<String, Double> e : scored.subList(0, 8)) {
                boolean hit = right.contains(e.getKey().substring(0, 3));
                sb.append(hit ? "✅" : "")
                        .append(e.getKey())
                        .append(String.format(" %.3f", e.getValue()))
                        .append(" · ");
            }
            double worstRight = scored.stream()
                    .filter(e -> right.contains(e.getKey().substring(0, 3)))
                    .mapToDouble(Map.Entry::getValue)
                    .min()
                    .orElse(0);
            double bestWrong = scored.stream()
                    .filter(e -> !right.contains(e.getKey().substring(0, 3)))
                    .mapToDouble(Map.Entry::getValue)
                    .max()
                    .orElse(0);
            sb.append(String.format("— 정답 최저 %.3f / 오답 최고 %.3f%n", worstRight, bestWrong));
        }
        System.out.println(sb);
        Path out = Path.of(System.getProperty("omnime.bench.out", "build/modify-target-benchmark.txt")
                .replace(".txt", "-similarity.txt"));
        Files.writeString(out, sb.toString());
    }

    /** 관련 하한(검색어 유사도가 이 아래면 후보가 아님)을 훑는다. 0은 지금 운영. */
    private static final List<Double> FLOORS = List.of(0.0, 0.82, 0.84);

    private Outcome judge(
            Case c, JsonNode answer, boolean placeInText, boolean original, double floor, String[] detail) {
        JsonNode change = null;
        for (JsonNode candidate : answer.path("changes")) {
            if (candidate.path("target").isObject() && !candidate.path("target").has("ref")) {
                change = candidate;
                break;
            }
        }
        if (change == null) {
            detail[0] = answer.toString();
            return c.expectsNone() ? Outcome.CORRECT_NONE : Outcome.NO_TARGET;
        }
        ScheduleReference said;
        try {
            said = JSON.treeToValue(change.get("target"), ScheduleReference.class);
        } catch (IOException e) {
            detail[0] = "읽지 못함 " + change.get("target");
            return Outcome.NO_TARGET;
        }
        ScheduleReference reference = new ScheduleReference(
                said.scope(),
                original ? c.text() : said.query(),
                said.from(),
                said.to(),
                placeInText ? null : said.location(),
                placeInText ? null : said.allDay(),
                said.recent(),
                said.occurrenceScope(),
                null);
        ProposalType type = typeOf(change.path("action").asText("UPDATE"));
        ScheduleTargetFinder nearest = (userId, ref, limit) -> candidatesOf(type, ref, placeInText).stream()
                .map(e -> candidate(e, placeInText))
                .toList();
        ResolveScheduleTarget resolver = new ResolveScheduleTarget(
                withStoredMeanings(type, nearest, placeInText),
                gateway,
                PROXIMITY_WINDOW,
                0.6,
                0.7,
                0.1,
                FETCH_LIMIT,
                5,
                5,
                0.35,
                3,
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
                resolver.resolve(UUID.randomUUID(), type, reference, now, InterpretationOrigin.direct());
        detail[0] = change.get("target").toString();
        if (resolution.isResolved()) {
            List<String> ids = resolution.scheduleIds().stream().map(idOf::get).toList();
            detail[0] += " → " + ids;
            return Set.copyOf(ids).equals(Set.copyOf(c.expect())) ? Outcome.CORRECT : Outcome.WRONG;
        }
        if (resolution.isAmbiguous()) {
            List<String> ids = resolution.candidates().stream()
                    .map(candidate -> idOf.get(candidate.scheduleId()))
                    .toList();
            detail[0] += " → 고르기 " + ids;
            return ids.containsAll(c.expect()) && !c.expectsNone() ? Outcome.ASK_WITH : Outcome.ASK_WITHOUT;
        }
        List<String> nearby = resolution.weakCandidates().stream()
                .map(candidate -> idOf.get(candidate.scheduleId()))
                .toList();
        detail[0] += " → 못 찾음 · 비슷한 일정 " + nearby;
        if (c.expectsNone()) {
            return Outcome.CORRECT_NONE;
        }
        return !nearby.isEmpty() && nearby.containsAll(c.expect()) ? Outcome.NEARBY_WITH : Outcome.MISSED;
    }

    private static ProposalType typeOf(String action) {
        return switch (action) {
            case "CANCEL" -> ProposalType.CANCEL;
            case "STEPS" -> ProposalType.ADD_STEPS;
            default -> ProposalType.UPDATE;
        };
    }

    /** 후보 B면 장소를 설명 뒤에 붙인다 — 임베딩 글이 제목+설명+장소가 된다. */
    private ScheduleTargetCandidate candidate(Event e, boolean placeInText) {
        String memo = placeInText && e.location() != null
                ? (e.memo() == null ? e.location() : e.memo() + " " + e.location())
                : e.memo();
        return new ScheduleTargetCandidate(
                uuidOf(e.id()),
                e.title(),
                memo,
                e.start(),
                e.end(),
                e.allDay(),
                InterpretationOrigin.direct(),
                !e.repeat().isEmpty(),
                false,
                null,
                false);
    }

    /**
     * 운영 조회를 흉내 낸다 — 하위 작업이면 할 일만, 기간을 말했으면 그 안에 걸치는 것(반복은 그 요일이 기간에 들면), 장소·종일을 말했으면
     * 그것으로 거른다. 가리킨 날에 가까운 순으로 상한까지.
     */
    private List<Event> candidatesOf(ProposalType type, ScheduleReference r, boolean placeInText) {
        OffsetDateTime anchor = r.anchor(now);
        return calendar.stream()
                .filter(e -> !type.touchesSteps() || e.todo())
                .filter(e -> !r.hasRange() || inRange(e, r.from(), r.to()))
                .filter(e -> placeInText
                        || r.location() == null
                        || (e.location() != null && e.location().contains(r.location())))
                .filter(e -> placeInText || r.allDay() == null || e.allDay() == r.allDay())
                .sorted(Comparator.comparingLong(
                        e -> e.repeat().isEmpty() ? Math.abs(ChronoUnit.MINUTES.between(anchor, e.start())) : 0))
                .limit(FETCH_LIMIT)
                .toList();
    }

    private static boolean inRange(Event e, OffsetDateTime from, OffsetDateTime to) {
        if (e.repeat().isEmpty()) {
            OffsetDateTime end = e.end() == null ? e.start() : e.end();
            return (to == null || e.start().isBefore(to)) && (from == null || end.isAfter(from) || end.equals(from));
        }
        OffsetDateTime first = from != null ? from : to.minusDays(1);
        OffsetDateTime last = to != null ? to : from.plusDays(1);
        for (LocalDate day = first.toLocalDate();
                day.atStartOfDay().atOffset(SEOUL).isBefore(last);
                day = day.plusDays(1)) {
            if (!day.isBefore(e.start().toLocalDate()) && e.repeat().contains(day.getDayOfWeek())) {
                return true;
            }
        }
        return false;
    }

    /** 저장된 의미 벡터(운영에서 다 채워진 상태)로 먼 일정을 더 모으는 길을 물린다. */
    private ScheduleTargetFinder withStoredMeanings(
            ProposalType type, ScheduleTargetFinder nearest, boolean placeInText) {
        Map<UUID, Event> byId = calendar.stream().collect(Collectors.toMap(e -> uuidOf(e.id()), e -> e));
        return new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                return nearest.findCandidates(userId, reference, limit);
            }

            @Override
            public List<ScheduleMeaningVector> findMeaningVectors(
                    UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
                List<Event> pool =
                        calendar.stream().filter(e -> !todosOnly || e.todo()).toList();
                List<List<Float>> vectors = gateway.embedAll(
                        pool.stream()
                                .map(e -> TargetMatchingBridge.matchableText(candidate(e, placeInText)))
                                .toList(),
                        EmbeddingRole.PASSAGE);
                List<ScheduleMeaningVector> stored = new ArrayList<>();
                for (int i = 0; i < pool.size(); i++) {
                    float[] array = new float[vectors.get(i).size()];
                    for (int d = 0; d < array.length; d++) {
                        array[d] = vectors.get(i).get(d);
                    }
                    stored.add(new ScheduleMeaningVector(uuidOf(pool.get(i).id()), array));
                }
                return stored;
            }

            @Override
            public List<ScheduleTargetCandidate> findCandidatesByIds(
                    UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
                return scheduleIds.stream()
                        .map(byId::get)
                        .filter(e -> e != null)
                        .filter(e -> !type.touchesSteps() || e.todo())
                        .map(e -> candidate(e, placeInText))
                        .toList();
            }
        };
    }

    private void load() throws IOException {
        JsonNode root;
        try (InputStream in = getClass().getResourceAsStream("/modify-target/cases.json")) {
            root = JSON.readTree(in);
        }
        now = time(root.get("now").asText());
        for (JsonNode node : root.get("calendar")) {
            List<DayOfWeek> repeat = new ArrayList<>();
            node.path("repeat").forEach(day -> repeat.add(weekday(day.asText())));
            Event e = new Event(
                    node.get("id").asText(),
                    node.get("title").asText(),
                    text(node, "memo"),
                    time(node.get("start").asText()),
                    node.hasNonNull("end") ? time(node.get("end").asText()) : null,
                    node.path("allDay").asBoolean(false),
                    text(node, "location"),
                    repeat,
                    node.path("todo").asBoolean(false));
            calendar.add(e);
            idOf.put(uuidOf(e.id()), e.id());
        }
        for (JsonNode node : root.get("cases")) {
            JsonNode expect = node.get("expect");
            List<String> ids = new ArrayList<>();
            if (expect.isArray()) {
                expect.forEach(id -> ids.add(id.asText()));
            } else if (!"NONE".equals(expect.asText())) {
                ids.add(expect.asText());
            }
            cases.add(new Case(node.get("id").asText(), node.get("text").asText(), ids, text(node, "tag")));
        }
    }

    private static UUID uuidOf(String id) {
        return UUID.nameUUIDFromBytes(id.getBytes(StandardCharsets.UTF_8));
    }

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

    /** 같은 문장을 다시 재지 않는다. 결과는 같고 시간만 준다. */
    private static final class CachingGateway implements EmbeddingGateway {

        private final EmbeddingGateway delegate;
        private final Map<String, List<Float>> cache = new LinkedHashMap<>();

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

package com.jaeychoi.omnime.app.api.golden;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 응답 대조(L4)의 비교기. 기준선 폴더(develop으로 뽑음)와 결과 폴더(PR로 뽑음)를 파일마다 정규화해({@link GoldenNormalizer}) 견주고 사람이
 * 읽을 보고를 쓴다. 차이가 없으면 0, 있으면 1로 끝난다.
 *
 * <pre>./gradlew :app:api:goldenCompare -Pbaseline=&lt;폴더&gt; -Presult=&lt;폴더&gt;</pre>
 */
public final class GoldenCompare {

    static final String META = "meta.json";

    /** 보고에 파일마다 싣는 다른 자리의 상한. 넘으면 수만 적는다. */
    private static final int PATHS_PER_FILE = 12;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 이보다 멀리 떨어져 뽑으면 시각을 보는 값이 달라질 수 있어 보고에 적는다. */
    private static final Duration SAME_SESSION = Duration.ofHours(1);

    /** 비교 결과. {@code report}는 사람이 읽는 글이다. */
    record Outcome(
            int compared,
            List<String> onlyInBaseline,
            List<String> onlyInResult,
            List<String> differing,
            String report) {

        boolean same() {
            return onlyInBaseline.isEmpty() && onlyInResult.isEmpty() && differing.isEmpty();
        }
    }

    private GoldenCompare() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("usage: GoldenCompare <baseline-dir> <result-dir> [report-file]");
            System.exit(2);
        }
        Outcome outcome = compare(Path.of(args[0]), Path.of(args[1]));
        Path report = args.length > 2 ? Path.of(args[2]) : Path.of(args[1]).resolve("compare-report.txt");
        Files.writeString(report, outcome.report());
        System.out.println(outcome.report());
        System.out.println("report: " + report.toAbsolutePath());
        System.exit(outcome.same() ? 0 : 1);
    }

    static Outcome compare(Path baseline, Path result) {
        Meta left = Meta.read(baseline);
        Meta right = Meta.read(result);
        SortedSet<String> leftFiles = files(baseline);
        SortedSet<String> rightFiles = files(result);
        List<String> onlyLeft = new ArrayList<>();
        List<String> onlyRight = new ArrayList<>();
        List<String> differing = new ArrayList<>();
        StringBuilder details = new StringBuilder();
        int compared = 0;
        for (String file : union(leftFiles, rightFiles)) {
            if (!rightFiles.contains(file)) {
                onlyLeft.add(file);
                continue;
            }
            if (!leftFiles.contains(file)) {
                onlyRight.add(file);
                continue;
            }
            compared++;
            JsonNode a = left.normalizer().normalize(read(baseline.resolve(file)));
            JsonNode b = right.normalizer().normalize(read(result.resolve(file)));
            List<String> paths = GoldenNormalizer.differences(a, b);
            if (!paths.isEmpty()) {
                differing.add(file);
                details.append("\n### ")
                        .append(file)
                        .append(" (")
                        .append(paths.size())
                        .append("곳)\n");
                paths.stream()
                        .limit(PATHS_PER_FILE)
                        .forEach(path -> details.append("  ").append(path).append('\n'));
                if (paths.size() > PATHS_PER_FILE) {
                    details.append("  … ").append(paths.size() - PATHS_PER_FILE).append("곳 더\n");
                }
            }
        }
        StringBuilder report = new StringBuilder("# 응답 대조 보고\n\n");
        report.append("기준선: ")
                .append(baseline)
                .append(" (")
                .append(left.describe())
                .append(")\n");
        report.append("결과:   ")
                .append(result)
                .append(" (")
                .append(right.describe())
                .append(")\n");
        if (!left.anchor.equals(right.anchor)) {
            report.append("\n주의: 기준일이 다르다(")
                    .append(left.anchor)
                    .append(" / ")
                    .append(right.anchor)
                    .append("). 한국어로 쓴 날짜·요일·\"지난날\" 판단이 달라 차이가 생길 수 있다 — 같은 날 다시 뽑는다.\n");
        }
        if (Duration.between(left.startedAt, right.startedAt).abs().compareTo(SAME_SESSION) > 0) {
            report.append("\n주의: 두 뽑기가 한 시간 넘게 떨어져 있다. \"지금까지 일한 시간\"·\"이미 시작한 근무\"처럼 시각을 보는 값이 달라질 수 있다 —"
                    + " 기준선과 결과를 이어서 뽑는다.\n");
        }
        report.append("\n견준 파일 ")
                .append(compared)
                .append("개 · 다름 ")
                .append(differing.size())
                .append("개 · 기준선에만 ");
        report.append(onlyLeft.size())
                .append("개 · 결과에만 ")
                .append(onlyRight.size())
                .append("개\n");
        onlyLeft.forEach(file -> report.append("  기준선에만: ").append(file).append('\n'));
        onlyRight.forEach(file -> report.append("  결과에만: ").append(file).append('\n'));
        report.append(details);
        if (onlyLeft.isEmpty() && onlyRight.isEmpty() && differing.isEmpty()) {
            report.append("\n차이 없음.\n");
        }
        return new Outcome(compared, onlyLeft, onlyRight, differing, report.toString());
    }

    private record Meta(LocalDate anchor, Instant startedAt, Instant finishedAt, ZoneId zone, String label) {

        static Meta read(Path dir) {
            JsonNode meta = GoldenCompare.read(dir.resolve(META));
            return new Meta(
                    LocalDate.parse(meta.path("anchor").asText()),
                    Instant.parse(meta.path("startedAt").asText()),
                    Instant.parse(meta.path("finishedAt").asText()),
                    ZoneId.of(meta.path("zone").asText("Asia/Seoul")),
                    meta.path("label").asText(""));
        }

        /** 파일마다 새로 — 새 id 번호는 파일 안에서만 센다. */
        GoldenNormalizer normalizer() {
            return new GoldenNormalizer(anchor, startedAt, finishedAt, zone);
        }

        String describe() {
            return "기준일 " + anchor + (label.isEmpty() ? "" : " · " + label);
        }
    }

    private static SortedSet<String> files(Path dir) {
        try (Stream<Path> walk = Files.walk(dir)) {
            SortedSet<String> found = new TreeSet<>();
            walk.filter(Files::isRegularFile)
                    .map(path -> dir.relativize(path).toString().replace('\\', '/'))
                    .filter(name -> name.endsWith(".json") && !name.equals(META))
                    .forEach(found::add);
            return found;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static SortedSet<String> union(SortedSet<String> a, SortedSet<String> b) {
        SortedSet<String> all = new TreeSet<>(a);
        all.addAll(b);
        return all;
    }

    private static JsonNode read(Path file) {
        try {
            return JSON.readTree(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("could not read " + file, e);
        }
    }
}

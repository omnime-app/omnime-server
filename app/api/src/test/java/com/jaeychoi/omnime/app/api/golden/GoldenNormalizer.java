package com.jaeychoi.omnime.app.api.golden;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * 응답 대조(L4)의 정규화. 뽑을 때마다 흔들리는 값만 규칙으로 바꾸고 나머지는 그대로 둔다 — 규칙이 넓으면 진짜 차이를 덮는다. 규칙은
 * {@code docs/redesign-verification.md}의 "정규화 규칙"과 같은 차례다. 고칠 때는 둘을 함께 고친다.
 *
 * <ol>
 *   <li><b>칸 차례</b>: 객체의 칸은 이름 차례로 늘어놓는다(배열 차례는 그대로 — 응답의 정렬도 계약이다).
 *   <li><b>뽑는 동안의 시각</b>: 뽑기를 시작한 때 ~ 끝난 때(앞뒤 10분) 안의 순간은 {@code <now>}. 서버가 읽는 중에 적은 시각(빈 응답의
 *       {@code timestamp}, 처음 읽을 때 만드는 줄의 생성 시각)이다.
 *   <li><b>날짜·순간</b>: {@code 2026-11-04}는 기준일에서 센 {@code D+3}, 순간은 서울 시각으로 {@code D+3 09:00:00}(초 밑이 있으면 함께).
 *       오프셋 없는 벽시계 시각(Omni 결과의 {@code 2026-11-02T20:00})은 서울로 옮기지 않고 {@code D+1 20:00}. 글 안에 섞인 것도 바꾼다(Omni 결과·문구). 한국어로 쓴 날짜("11월 4일")는 바꾸지 않는다 — 같은 기준일로 뽑아야 하는 까닭이다.
 *   <li><b>id</b>: 고정 데이터의 id(가운데가 {@code -0000-4000-8000-})는 그대로. 서버가 새로 만든 id는 파일 안에서 처음 나온 차례로
 *       {@code <id#1>}, {@code <id#2>}… — 같은 id는 같은 번호라 "같은 것을 가리키나"는 남는다.
 *   <li><b>흔들리는 칸</b>: {@link #VOLATILE_KEYS}의 칸은 값을 {@code <volatile>}로. 뽑을 때마다 새로 만드는 비밀값·서명 주소다.
 * </ol>
 */
final class GoldenNormalizer {

    /** 값이 뽑을 때마다 다른 칸. 같은 고정 데이터로 두 번 뽑아 본 차이(재현성)에서 찾은 것만 둔다. */
    static final Set<String> VOLATILE_KEYS = Set.of();

    private static final Pattern FIXTURE_ID =
            Pattern.compile("[0-9a-f]{8}-0000-4000-8000-[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);
    /** 순간(오프셋 있음), 벽시계 시각(오프셋 없음 — Omni 결과), 날짜. 긴 것부터 고른다. */
    private static final Pattern TEMPORAL =
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,9})?)?(?:Z|[+-]\\d{2}:\\d{2})?"
                    + "|(?<!\\d)\\d{4}-\\d{2}-\\d{2}(?![\\dT])");

    private static final long SLACK_MINUTES = 10;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final LocalDate anchor;
    private final Instant windowStart;
    private final Instant windowEnd;
    private final ZoneId zone;
    private final ObjectMapper json = new ObjectMapper();

    /** 이 파일 안의 새 id → 번호. 파일마다 새 정규화기를 쓴다. */
    private final Map<String, Integer> minted = new HashMap<>();

    GoldenNormalizer(LocalDate anchor, Instant captureStart, Instant captureEnd, ZoneId zone) {
        this.anchor = anchor;
        this.windowStart = captureStart.minus(SLACK_MINUTES, ChronoUnit.MINUTES);
        this.windowEnd = captureEnd.plus(SLACK_MINUTES, ChronoUnit.MINUTES);
        this.zone = zone;
    }

    JsonNode normalize(JsonNode node) {
        return visit(null, node);
    }

    private JsonNode visit(String key, JsonNode node) {
        if (node == null || node.isNull() || node.isNumber() || node.isBoolean()) {
            return node;
        }
        if (key != null && VOLATILE_KEYS.contains(key)) {
            return TextNode.valueOf("<volatile>");
        }
        if (node.isTextual()) {
            return text(node.asText());
        }
        if (node.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            node.forEach(item -> out.add(visit(null, item)));
            return out;
        }
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        Map<String, JsonNode> sorted = new TreeMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            sorted.put(field.getKey(), field.getValue());
        }
        sorted.forEach((name, value) -> out.set(name, visit(name, value)));
        return out;
    }

    /** 글 하나. 통째로 JSON이면(Omni 결과) 풀어서 정규화한다. */
    private JsonNode text(String value) {
        String trimmed = value.strip();
        if ((trimmed.startsWith("{") && trimmed.endsWith("}")) || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            try {
                return visit(null, json.readTree(trimmed));
            } catch (Exception notJson) {
                // 괄호로 싸인 글일 뿐이다.
            }
        }
        return TextNode.valueOf(ids(temporals(value)));
    }

    String temporals(String value) {
        Matcher matcher = TEMPORAL.matcher(value);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(temporal(matcher.group())));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String temporal(String text) {
        try {
            if (text.length() == 10) {
                return day(LocalDate.parse(text));
            }
            if (!text.endsWith("Z") && !text.matches(".*[+-]\\d{2}:\\d{2}$")) {
                LocalDateTime wall = LocalDateTime.parse(text);
                return day(wall.toLocalDate()) + " " + wall.toLocalTime();
            }
            Instant instant = OffsetDateTime.parse(text).toInstant();
            if (!instant.isBefore(windowStart) && !instant.isAfter(windowEnd)) {
                return "<now>";
            }
            ZonedDateTime local = instant.atZone(zone);
            String clock = local.format(CLOCK);
            if (local.getNano() != 0) {
                clock += "." + String.format("%09d", local.getNano()).replaceAll("0+$", "");
            }
            return day(local.toLocalDate()) + " " + clock;
        } catch (DateTimeParseException notADate) {
            return text;
        }
    }

    private String day(LocalDate day) {
        long offset = ChronoUnit.DAYS.between(anchor, day);
        return offset < 0 ? "D" + offset : "D+" + offset;
    }

    private String ids(String value) {
        Matcher matcher = ANY_ID.matcher(value);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String id = matcher.group().toLowerCase();
            String replacement = FIXTURE_ID.matcher(id).matches()
                    ? id
                    : "<id#" + minted.computeIfAbsent(id, unused -> minted.size() + 1) + ">";
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 시험·보고용: 정규화한 두 값의 다른 자리를 JSON 경로로. 배열 길이가 다르면 그 배열 하나로 센다. */
    static List<String> differences(JsonNode left, JsonNode right) {
        List<String> found = new ArrayList<>();
        diff("$", left, right, found);
        return found;
    }

    private static void diff(String path, JsonNode left, JsonNode right, List<String> found) {
        if (left == null || right == null || left.getNodeType() != right.getNodeType()) {
            found.add(path + ": " + brief(left) + " → " + brief(right));
            return;
        }
        if (left.isObject()) {
            Set<String> names = new TreeSet<>();
            left.fieldNames().forEachRemaining(names::add);
            right.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                diff(path + "." + name, left.get(name), right.get(name), found);
            }
        } else if (left.isArray()) {
            if (left.size() != right.size()) {
                found.add(path + ": " + left.size() + " items → " + right.size() + " items");
                return;
            }
            for (int i = 0; i < left.size(); i++) {
                diff(path + "[" + i + "]", left.get(i), right.get(i), found);
            }
        } else if (!left.equals(right)) {
            found.add(path + ": " + brief(left) + " → " + brief(right));
        }
    }

    private static String brief(JsonNode node) {
        if (node == null) {
            return "(없음)";
        }
        String text = node.toString();
        return text.length() > 160 ? text.substring(0, 157) + "..." : text;
    }
}

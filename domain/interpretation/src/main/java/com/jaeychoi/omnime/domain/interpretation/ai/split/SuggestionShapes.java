package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 분석이 낸 제안을 제안 규칙이 읽는 모양({@code action}·{@code schedule}·{@code courseChanges})으로 옮기는 일과, 분석 에이전트에게 보내는
 * 기준 시각 한 줄. 옛 해석 길(가르기·조각 읽기)에서 분석이 함께 쓰던 것만 남겼다.
 */
final class SuggestionShapes {
    static final int DEFAULT_MAX_COURSE_STOPS = 30;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX EEE", Locale.ENGLISH);

    private SuggestionShapes() {}

    /**
     * 추가 지시문의 한 줄 → 지금 지시문의 CREATE 한 건.
     *
     * <ul>
     *   <li>할 일의 마감({@code dueAt})은 지금처럼 시작 칸에 둔다. 23:59나 0시면 날짜만 준 것이라 종일로.
     *   <li>할 일이 여는 날({@code startAt})도 말했고 그날이 마감 날보다 앞이면 <b>시작 날 ~ 마감 날의 종일 기간</b>이다 — 끝이
     *       마감이다. 하루 종일은 일정 하나에 하나뿐이라 마감 시각은 메모 끝에 "17:00 마감"으로 남긴다(2026-10-02 결정).
     *   <li>시작 연도({@code sinceYear})는 {@code anniversarySinceYear}로.
     *   <li>여정은 종일로 두고 코스({@code stops})를 {@code courseStops}로 옮긴다 — {@code day}·{@code at}·{@code title}·
     *       {@code place}가 {@code day}·{@code time}·{@code title}·{@code location}이 된다. 이름이 없으면 장소를 이름으로 쓰고, 둘 다
     *       없는 줄은 버린다. {@code maxCourseStops}를 넘으면 앞의 것만 남기고 {@code courseTruncated}를 세운다. 여정이 아닌 건의
     *       코스는 옮기지 않는다.
     * </ul>
     */
    static ObjectNode createEvent(JsonNode item, int maxCourseStops) {
        ObjectNode schedule = NODES.objectNode();
        for (String field : List.of(
                "title",
                "startAt",
                "endAt",
                "allDay",
                "location",
                "description",
                "recurrence",
                "recurrenceWeekdays",
                "recurrenceEndAt",
                "steps")) {
            if (item.hasNonNull(field)) {
                schedule.set(field, item.get(field));
            }
        }
        String kind = item.path("kind").asText("PLAIN");
        // 모임 조각의 답 — 함께할 멤버·신청·참여자 편집. 모임을 고르지 않았으면 오지 않는다.
        if (item.path("team").isObject()) {
            schedule.set("team", item.get("team"));
        }
        if (item.hasNonNull("sinceYear")) {
            schedule.set("anniversarySinceYear", item.get("sinceYear"));
        }
        if ("TODO".equals(kind) && item.hasNonNull("dueAt")) {
            if (!todoPeriod(item.path("startAt").asText(null), item.get("dueAt").asText(), schedule)) {
                dueAtToStart(item.get("dueAt").asText(), schedule);
            }
        }
        if ("ITINERARY".equals(kind)) {
            schedule.put("allDay", true);
            courseStops(item.path("stops"), maxCourseStops, schedule);
        }
        schedule.put("kind", kind);
        ObjectNode event = NODES.objectNode();
        event.put("action", "CREATE");
        event.set("confidence", item.path("confidence").isNumber() ? item.get("confidence") : NODES.numberNode(0.8));
        event.set("schedule", schedule);
        return event;
    }

    /** 여는 날이 마감 날보다 앞이면 종일 기간으로 옮기고 참. 아니면(없음·같은 날·뒤·못 읽음) 손대지 않고 거짓. */
    private static boolean todoPeriod(String startAt, String dueAt, ObjectNode schedule) {
        if (startAt == null) {
            return false;
        }
        try {
            LocalDate opens = OffsetDateTime.parse(startAt).toLocalDate();
            OffsetDateTime due = OffsetDateTime.parse(dueAt);
            if (!opens.isBefore(due.toLocalDate())) {
                return false;
            }
            schedule.put(
                    "startAt", opens.atStartOfDay().atOffset(due.getOffset()).toString());
            schedule.put(
                    "endAt",
                    due.toLocalDate()
                            .plusDays(1)
                            .atStartOfDay()
                            .atOffset(due.getOffset())
                            .toString());
            schedule.put("allDay", true);
            LocalTime time = due.toLocalTime().withSecond(0).withNano(0);
            if (!time.equals(LocalTime.of(23, 59)) && !time.equals(LocalTime.MIDNIGHT)) {
                String said = schedule.path("description").asText("");
                String deadline = time + " 마감";
                schedule.put("description", said.isBlank() ? deadline : said + "\n" + deadline);
            }
            return true;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    private static void dueAtToStart(String dueAt, ObjectNode schedule) {
        try {
            OffsetDateTime due = OffsetDateTime.parse(dueAt);
            LocalTime time = due.toLocalTime().withSecond(0).withNano(0);
            if (time.equals(LocalTime.of(23, 59)) || time.equals(LocalTime.MIDNIGHT)) {
                schedule.put(
                        "startAt",
                        due.toLocalDate()
                                .atStartOfDay()
                                .atOffset(due.getOffset())
                                .toString());
                schedule.put("allDay", true);
            } else {
                schedule.put("startAt", dueAt);
            }
        } catch (RuntimeException unreadable) {
            // 읽지 못하는 마감은 버린다. 시작이 없으면 뒤에서 제안이 되지 않는다 — 지금 지시문과 같다.
        }
    }

    private static void courseStops(JsonNode stops, int maxCourseStops, ObjectNode schedule) {
        ArrayNode kept = NODES.arrayNode();
        boolean truncated = false;
        for (JsonNode stop : stops) {
            if (!stop.isObject()) {
                continue;
            }
            String title = textOf(stop, "title");
            String place = textOf(stop, "place");
            if (title == null && place == null) {
                continue;
            }
            if (kept.size() >= maxCourseStops) {
                truncated = true;
                break;
            }
            ObjectNode line = kept.addObject();
            putIfPresent(line, "day", textOf(stop, "day"));
            putIfPresent(line, "time", textOf(stop, "at"));
            line.put("title", title != null ? title : place);
            putIfPresent(line, "location", place);
        }
        if (!kept.isEmpty()) {
            schedule.set("courseStops", kept);
        }
        if (truncated) {
            schedule.put("courseTruncated", true);
        }
    }

    private static String textOf(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText().strip() : null;
    }

    private static void putIfPresent(ObjectNode node, String field, String value) {
        if (value != null) {
            node.put(field, value);
        }
    }

    /**
     * 변경 지시문의 {@code course} → 지금 모양의 {@code courseChanges}. 곳마다 {@code at}·{@code place}를 {@code time}·
     * {@code location}으로 옮기고(새 여정의 코스와 같은 이름), 모르는 칸은 버린다 — 모델이 덧붙인 칸 하나로 해석 전체가 죽지 않게.
     */
    static ObjectNode courseChanges(JsonNode course) {
        ObjectNode changes = NODES.objectNode();
        ArrayNode add = changes.putArray("add");
        for (JsonNode stop : course.path("add")) {
            if (stop.isObject()) {
                add.add(courseStop(stop));
            }
        }
        ArrayNode change = changes.putArray("change");
        for (JsonNode item : course.path("change")) {
            if (item.path("stop").isObject() && item.path("set").isObject()) {
                ObjectNode line = change.addObject();
                line.set("stop", courseStop(item.get("stop")));
                line.set("set", courseStop(item.get("set")));
            }
        }
        ArrayNode remove = changes.putArray("remove");
        for (JsonNode stop : course.path("remove")) {
            if (stop.isObject()) {
                remove.add(courseStop(stop));
            } else if (stop.isTextual()) {
                // 이름만 적은 빼기("remove":["경포대"])도 읽는다.
                remove.addObject().put("title", stop.asText());
            }
        }
        return changes;
    }

    /**
     * 곳 하나. 날이 수(또는 수만 적은 글)면 여정의 몇째 날({@code tripDay})이다 — "둘째 날"은 있는 여정의 기간을 아는 서버가 푼다.
     */
    private static ObjectNode courseStop(JsonNode stop) {
        ObjectNode line = NODES.objectNode();
        JsonNode day = stop.path("day");
        if (day.canConvertToInt() && day.isIntegralNumber()) {
            line.put("tripDay", day.asInt());
        } else if (day.isTextual() && day.asText().strip().matches("\\d{1,2}")) {
            line.put("tripDay", Integer.parseInt(day.asText().strip()));
        } else {
            putIfPresent(line, "day", textOf(stop, "day"));
        }
        putIfPresent(line, "time", textOf(stop, "at"));
        putIfPresent(line, "title", textOf(stop, "title"));
        putIfPresent(line, "location", textOf(stop, "place"));
        return line;
    }

    /**
     * 말 한 마디의 기준 시각과 날짜 표 한 줄({@code m1 sent 2026-09-28T10:00+09:00 Mon · today=… next week=…}). 분석 에이전트에게
     * 보내는 글이 쓴다.
     */
    static String referenceLine(String id, ZonedDateTime at) {
        LocalDate today = at.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return id + " sent " + REFERENCE_INSTANT.format(at)
                + " · today=" + today
                + " tomorrow=" + today.plusDays(1)
                + " this week=" + monday + ".." + monday.plusDays(6)
                + " next week=" + monday.plusWeeks(1) + ".."
                + monday.plusWeeks(1).plusDays(6);
    }
}

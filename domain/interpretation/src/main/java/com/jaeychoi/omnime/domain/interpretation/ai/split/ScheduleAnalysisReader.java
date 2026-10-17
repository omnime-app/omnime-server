package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ItemWhen;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader.MessageKind;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

/**
 * 일정 하나를 분석 지시문으로 읽고, 답을 <b>해석과 같은 모양</b>({@code {"events":[...]}})으로 옮긴다 — 뒤쪽의 초안·종류
 * 맞추기·하위 작업 자리 재기·서버 규칙을 그대로 쓰려고. {@link SplitScheduleReader}가 할 일별 지시문의 답을 옮기는 것과 같은
 * 일이다.
 *
 * <ul>
 *   <li>{@code STEPS} → 하위 작업 더하기({@code STEPS} + {@code stepChanges.add}). 더할 자리가 없으면(꽉 찼거나, 부른 사람이
 *       더할 수 없는 일정) 버린다 — 지시문이 0개라고 했는데도 낸 것이다
 *   <li>{@code NEW} → 새 일정. 추가 지시문의 한 줄과 같은 모양이라 같은 옮기기를 쓴다
 *   <li>{@code EDIT} → 변경({@code UPDATE} + {@code changes}). 종류({@code kind})는 {@code category}로 — 해석이 사용자의
 *       종류로 맞춘다. <b>부른 사람이 바꿀 수 없는 칸(함께 편집하는 사람의 종류, 가린 장소)은 버린다</b> — 수락해도 반영되지 않는
 *       제안을 내밀지 않는다. 남는 칸이 없으면 그 제안이 없다
 * </ul>
 *
 * <p><b>변경·하위 작업에는 대상 조건을 싣지 않는다.</b> 대상은 분석한 일정 하나이고, 그것은 해석이 서버 값으로 못 박는다
 * ({@code ScheduleReference.fixed}). 모델이 무엇을 적든 대상이 될 수 없다.
 *
 * <p>모델을 한 번 부른다. 사용량은 누른 사람 몫이다({@link AiCaller}, 자동 아님).
 */
public class ScheduleAnalysisReader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final AiGateway aiGateway;
    /** 한 번에 내미는 제안 수({@code interpretation.max-events}). */
    private final int maxSuggestions;
    /** 한 번에 나누는 하위 작업 수의 상한({@code interpretation.max-steps}). 남은 자리가 더 작으면 그것이다. */
    private final int maxSteps;
    /** 새 여정 하나에 담는 코스 수의 상한({@code interpretation.max-course-stops}). 추가 지시문과 같은 옮기기를 쓴다. */
    private final int maxCourseStops;
    /** 지금 켜진 지시문 판. */
    private final PromptSource prompts;

    public ScheduleAnalysisReader(
            AiGateway aiGateway, int maxSuggestions, int maxSteps, int maxCourseStops, PromptSource prompts) {
        this.aiGateway = aiGateway;
        this.maxSuggestions = maxSuggestions;
        this.maxSteps = maxSteps;
        this.maxCourseStops = maxCourseStops;
        this.prompts = prompts;
    }

    /** 실린 지시문 그대로 — DB를 모르는 자리(시험). */
    public ScheduleAnalysisReader(AiGateway aiGateway, int maxSuggestions, int maxSteps, int maxCourseStops) {
        this(aiGateway, maxSuggestions, maxSteps, maxCourseStops, PromptSource.bundled());
    }

    public ScheduleAnalysisReader(AiGateway aiGateway, int maxSuggestions, int maxSteps) {
        this(aiGateway, maxSuggestions, maxSteps, SplitScheduleReader.DEFAULT_MAX_COURSE_STOPS);
    }

    /**
     * @param askedAt 분석을 누른 때(사용자 시간대). REFERENCE 줄이다 — 메모에 "내일"처럼 누른 날 기준의 말이 있을 수 있다
     * @param notes 요청할 때 읽은 메모. 비어 있으면 NOTES 줄을 싣지 않는다
     */
    public ScheduleReader.Reading read(UUID userId, ZonedDateTime askedAt, AnalyzedSchedule schedule, String notes) {
        int steps = Math.min(maxSteps, schedule.stepRoom());
        PromptCatalog catalog = prompts.current();
        String version = catalog.version("analyze");
        AiResponse response = aiGateway.generate(new AiRequest(
                AnalyzePrompt.text(catalog, schedule.kind(), steps, maxSuggestions),
                input(askedAt, schedule, notes),
                List.of(),
                new AiCaller(userId, version, false),
                AiTask.ANALYZE));
        JsonNode answer;
        try {
            answer = JSON.readTree(stripCodeFence(response.content()));
        } catch (JsonProcessingException unreadable) {
            throw new IllegalStateException("AI returned an invalid analyze response", unreadable);
        }
        ArrayNode events = NODES.arrayNode();
        int suggested = 0;
        for (JsonNode suggestion : answer.path("suggestions")) {
            suggested++;
            ObjectNode event = eventOf(suggestion, schedule, maxCourseStops, askedAt.getZone());
            if (event != null) {
                events.add(event);
            }
        }
        ObjectNode root = NODES.objectNode();
        root.set("events", events);
        root.put("truncated", suggested > maxSuggestions);
        return new ScheduleReader.Reading(root.toString(), response.model(), version);
    }

    /**
     * 모델에게 보내는 글 — REFERENCE(누른 때), ITEM(분석할 일정 한 줄), NOTES(메모, 있을 때만). 바뀌는 값은 전부 여기에 둔다.
     */
    static String input(ZonedDateTime askedAt, AnalyzedSchedule schedule, String notes) {
        StringBuilder input = new StringBuilder("REFERENCE\nzone=")
                .append(askedAt.getZone().getId())
                .append('\n')
                .append(SplitScheduleReader.referenceLine("m1", MessageKind.SENT, askedAt))
                .append('\n')
                .append("ITEM ")
                .append(itemLine(schedule, askedAt.getZone()));
        if (notes != null && !notes.isBlank()) {
            input.append("\nNOTES ").append(notes.strip());
        }
        return input.toString();
    }

    /** {@code 고객사 미팅 · 2026-09-24 15:00-16:00 · PLAIN · 강남 · steps: 견적, 자료}. 모르는 칸은 뺀다. */
    private static String itemLine(AnalyzedSchedule schedule, ZoneId zone) {
        List<String> parts = new ArrayList<>();
        parts.add(schedule.title() == null ? "" : schedule.title().strip());
        String when = whenOf(schedule, zone);
        if (!when.isEmpty()) {
            parts.add(when);
        }
        parts.add(schedule.kind() == null || schedule.kind().isBlank() ? "PLAIN" : schedule.kind());
        if (schedule.recurrence() != null && !schedule.recurrence().isBlank()) {
            parts.add(schedule.recurrence());
        }
        if (schedule.location() != null && !schedule.location().isBlank()) {
            parts.add(schedule.location().strip());
        }
        if (!schedule.steps().isEmpty()) {
            parts.add("steps: " + String.join(", ", schedule.steps()));
        }
        if (schedule.stops() != null) {
            parts.add("stops: " + (schedule.stops().isEmpty() ? "none" : String.join(", ", schedule.stops())));
        }
        return String.join(" · ", parts);
    }

    /** 사용자 시간대로 적는다. 대화의 앞 턴(EARLIER) 줄과 같은 모양이다({@link ItemWhen}). */
    private static String whenOf(AnalyzedSchedule schedule, ZoneId zone) {
        return new ItemWhen(schedule.startAt(), schedule.endAt(), schedule.allDay()).in(zone);
    }

    /** 제안 한 건 → 해석 모양 한 건. 모르는 종류는 버린다. */
    private static ObjectNode eventOf(JsonNode suggestion, AnalyzedSchedule schedule, int maxCourseStops, ZoneId zone) {
        JsonNode confidence =
                suggestion.path("confidence").isNumber() ? suggestion.get("confidence") : NODES.numberNode(0.8);
        return switch (suggestion.path("type").asText("").strip().toUpperCase(Locale.ROOT)) {
            case "STEPS" -> schedule.stepRoom() > 0 ? stepsEvent(suggestion, confidence) : null;
            case "NEW" -> newEvent(suggestion, confidence, maxCourseStops);
            case "EDIT" -> editEvent(suggestion, confidence, schedule, zone);
            case "COURSE" -> schedule.stops() != null ? courseEvent(suggestion, confidence, schedule) : null;
            default -> null;
        };
    }

    private static ObjectNode stepsEvent(JsonNode suggestion, JsonNode confidence) {
        if (!suggestion.path("steps").isArray()) {
            return null;
        }
        ObjectNode stepChanges = NODES.objectNode();
        stepChanges.set("add", suggestion.get("steps"));
        ObjectNode event = NODES.objectNode();
        event.put("action", "STEPS");
        event.set("confidence", confidence);
        event.set("reference", NODES.objectNode());
        event.set("stepChanges", stepChanges);
        return event;
    }

    private static ObjectNode newEvent(JsonNode suggestion, JsonNode confidence, int maxCourseStops) {
        if (!suggestion.path("item").isObject()) {
            return null;
        }
        ObjectNode item = suggestion.get("item").deepCopy();
        item.set("confidence", confidence);
        return SplitScheduleReader.createEvent(item, maxCourseStops);
    }

    private static ObjectNode editEvent(
            JsonNode suggestion, JsonNode confidence, AnalyzedSchedule schedule, ZoneId zone) {
        JsonNode set = suggestion.path("set");
        if (!set.isObject()) {
            return null;
        }
        ObjectNode changes = NODES.objectNode();
        for (String field : List.of("startAt", "endAt", "allDay", "newTitle")) {
            if (set.hasNonNull(field)) {
                changes.set(field, set.get(field));
            }
        }
        // 지금 이름과 같은 새 이름은 고칠 것이 없다(시험에서 "매일 30분 러닝"을 같은 이름으로 내밀었다).
        if (changes.hasNonNull("newTitle")
                && changes.get("newTitle")
                        .asText("")
                        .strip()
                        .equals(schedule.title() == null ? "" : schedule.title().strip())) {
            changes.remove("newTitle");
        }
        if (schedule.locationEditable() && set.hasNonNull("location")) {
            changes.set("location", set.get("location"));
        }
        if (schedule.kindEditable() && set.hasNonNull("kind")) {
            changes.set("category", set.get("kind"));
        }
        putRecurrence(changes, set, schedule, zone);
        if (changes.isEmpty()) {
            return null;
        }
        ObjectNode event = NODES.objectNode();
        event.put("action", "UPDATE");
        event.set("confidence", confidence);
        event.set("reference", NODES.objectNode());
        event.set("changes", changes);
        return event;
    }

    /**
     * 반복으로 바꾸기(5-2) — <b>반복하지 않는 챌린지와 기념일에만</b> 받는다. 이미 반복하는 일정의 주기는 사용자가 정한 것이라 덮지
     * 않는다. 기념일은 매년뿐이다. 요일은 매주일 때만 1..7을 남기고, 날짜만 온 끝나는 날은 그날 끝(23:59, 사용자 시간대)으로 읽는다.
     */
    private static void putRecurrence(ObjectNode changes, JsonNode set, AnalyzedSchedule schedule, ZoneId zone) {
        if (schedule.recurrence() != null && !schedule.recurrence().isBlank()) {
            return;
        }
        String recurrence = set.path("recurrence").asText("").strip().toUpperCase(Locale.ROOT);
        boolean fits =
                switch (schedule.kind() == null ? "" : schedule.kind()) {
                    case "CHALLENGE" -> List.of("DAILY", "WEEKLY", "MONTHLY").contains(recurrence);
                    case "ANNIVERSARY" -> recurrence.equals("YEARLY");
                    default -> false;
                };
        if (!fits) {
            return;
        }
        changes.put("recurrence", recurrence);
        if (recurrence.equals("WEEKLY") && set.path("recurrenceWeekdays").isArray()) {
            ArrayNode weekdays = changes.putArray("recurrenceWeekdays");
            for (JsonNode day : set.get("recurrenceWeekdays")) {
                if (day.canConvertToInt() && day.asInt() >= 1 && day.asInt() <= 7) {
                    weekdays.add(day.asInt());
                }
            }
        }
        String endAt = set.path("recurrenceEndAt").asText("").strip();
        if (endAt.matches("\\d{4}-\\d{2}-\\d{2}")) {
            changes.put(
                    "recurrenceEndAt",
                    LocalDate.parse(endAt)
                            .atTime(23, 59)
                            .atZone(zone)
                            .toOffsetDateTime()
                            .toString());
        } else if (!endAt.isEmpty()) {
            try {
                changes.put("recurrenceEndAt", OffsetDateTime.parse(endAt).toString());
            } catch (DateTimeParseException ignored) {
                // 읽지 못한 끝나는 날은 버린다 — 반복은 그대로 제안한다.
            }
        }
    }

    /**
     * 여정에 곳을 더하는 제안 → 코스 고치기 한 건(대상은 분석한 여정으로 고정된다). 이미 코스에 있는 곳은 뺀다 — 시험에서 모델이 있는 곳을
     * 다시 내밀었다. 더할 곳이 남지 않으면 제안이 아니다.
     */
    private static ObjectNode courseEvent(JsonNode suggestion, JsonNode confidence, AnalyzedSchedule schedule) {
        JsonNode add = suggestion.path("course").path("add");
        if (!add.isArray()) {
            return null;
        }
        List<String> existing =
                schedule.stops().stream().map(ScheduleAnalysisReader::placeKey).toList();
        ArrayNode fresh = NODES.arrayNode();
        for (JsonNode stop : add) {
            String title = stop.path("title").asText("");
            if (!title.isBlank() && !existing.contains(placeKey(title))) {
                fresh.add(stop);
            }
        }
        if (fresh.isEmpty()) {
            return null;
        }
        ObjectNode course = NODES.objectNode();
        course.set("add", fresh);
        ObjectNode event = NODES.objectNode();
        event.put("action", "COURSE");
        event.set("confidence", confidence);
        event.set("reference", NODES.objectNode());
        event.set("courseChanges", SplitScheduleReader.courseChanges(course));
        return event;
    }

    private static String placeKey(String title) {
        return title == null ? "" : title.replaceAll("\\s+", "");
    }

    private static String stripCodeFence(String value) {
        String trimmed = value == null ? "" : value.strip();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        return trimmed.replaceFirst("^```(?:json)?", "")
                .replaceFirst("```$", "")
                .strip();
    }
}

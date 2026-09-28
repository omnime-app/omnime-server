package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

import lombok.RequiredArgsConstructor;

/**
 * 가르기 → 할 일별 지시문으로 나눠 읽는다. 말을 할 일별 조각으로 자르고(가르기), 조각마다 추가 또는 변경·삭제 지시문을
 * 부른 뒤, 답을 <b>지금 해석 지시문의 답과 같은 모양</b>({@code {"events":[...]}})으로 옮긴다. 그래서 뒤쪽의 대상 찾기·제안
 * 만들기·자동 반영은 그대로다.
 *
 * <p><b>이번에 하지 않는 것.</b> 보기(조회)는 답을 그릴 화면이 아직 없어 그 조각을 버린다 — 지금처럼 "찾지 못했어요"가 된다.
 * 앞 대화 번호(EARLIER)는 대화 화면이 생길 때 붙인다. 그때까지 "그거"처럼 이름 없이 가리키는 말은 지금 지시문과 같게
 * "최근 일정"({@code recent})으로 옮긴다. 여정의 코스는 제안이 아직 코스를 담지 못해 메모 줄로 옮긴다.
 *
 * <p>글 없이 사진만 온 요청은 가르기를 건너뛰고 곧바로 추가로 간다 — 사진을 두 번 보내지 않으려고.
 */
@RequiredArgsConstructor
public class SplitScheduleReader implements ScheduleReader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX EEE", Locale.ENGLISH);
    private static final int ROUTER_MAX_PIECES = 3;

    private final AiGateway aiGateway;
    /** 한 입력에서 찾는 일정 수. 조각 수와 할 일별 답의 수가 모두 이것을 넘지 않는다. */
    private final int maxEvents;
    /** 새 일정에 모델이 적을 하위 작업 수의 상한. */
    private final int maxSteps;
    /** 모델이 채우는 메모 글자 수의 상한. */
    private final int maxDescription;

    @Override
    public Reading read(Input input) {
        Calls calls = new Calls(input);
        String text = input.split().input();
        boolean hasText = text != null && !text.isBlank();
        List<Piece> pieces = hasText ? route(calls, text, input.imageUrls().size()) : List.of(Piece.photosOnly());

        ArrayNode events = NODES.arrayNode();
        boolean truncated = false;
        boolean photosSent = input.imageUrls().isEmpty();
        for (Piece piece : pieces.stream().limit(ROUTER_MAX_PIECES).toList()) {
            switch (piece.job()) {
                case "CREATE" -> {
                    List<URI> photos = photosSent ? List.of() : input.imageUrls();
                    photosSent = true;
                    truncated |= create(calls, piece.text(), photos, events);
                }
                case "MODIFY" -> truncated |= modify(calls, piece, events);
                default -> {
                    // 보기(VIEW)와 알 수 없는 조각. 보기는 답을 그릴 화면이 생길 때 붙인다.
                }
            }
        }
        // 가르기가 추가 조각을 내지 않았어도 사진은 읽는다. 사진은 대개 새 일정이다.
        if (!photosSent) {
            truncated |= create(calls, text, input.imageUrls(), events);
        }
        ObjectNode root = NODES.objectNode();
        root.set("events", events);
        root.put("truncated", truncated || events.size() > maxEvents);
        return new Reading(root.toString(), calls.models(), calls.versions());
    }

    /** 가르기. 조각마다 할 일(보기·추가·변경)과 사용자 말 그대로의 글. */
    private List<Piece> route(Calls calls, String text, int photoCount) {
        String input = reference(calls.input.now()) + "INPUT\nm1 " + quoted(text) + photos(photoCount);
        JsonNode answer = calls.ask(
                AiTask.ROUTE, SplitPrompts.router(calls.hint()), input, List.of(), SplitPrompts.ROUTER_VERSION);
        List<Piece> pieces = new ArrayList<>();
        for (JsonNode piece : answer.path("pieces")) {
            pieces.add(new Piece(
                    piece.path("job").asText(""),
                    piece.path("text").asText(text),
                    !piece.path("refs").isEmpty()));
        }
        return pieces;
    }

    /** 새 일정. 지금 지시문의 CREATE 모양으로 옮긴다. 잘렸으면 참. */
    private boolean create(Calls calls, String text, List<URI> photos, ArrayNode events) {
        String words = text == null || text.isBlank() ? "" : quoted(text);
        String input = reference(calls.input.now()) + "INPUT\nm1 " + words + photos(photos.size());
        JsonNode answer = calls.ask(
                AiTask.CREATE,
                SplitPrompts.create(calls.input.now(), maxSteps, maxDescription, maxEvents, calls.hint()),
                input,
                photos,
                SplitPrompts.CREATE_VERSION);
        for (JsonNode item : answer.path("items")) {
            events.add(createEvent(item));
        }
        return answer.path("truncated").asBoolean(false);
    }

    /** 있는 일정의 변경·취소·하위 작업. 지금 지시문의 모양으로 옮긴다. 잘렸으면 참. */
    private boolean modify(Calls calls, Piece piece, ArrayNode events) {
        String input = reference(calls.input.now()) + "INPUT\nm1 " + quoted(piece.text());
        JsonNode answer = calls.ask(
                AiTask.MODIFY,
                SplitPrompts.modify(calls.input.now(), maxEvents, calls.hint()),
                input,
                List.of(),
                SplitPrompts.MODIFY_VERSION);
        for (JsonNode change : answer.path("changes")) {
            events.add(changeEvent(change));
        }
        return answer.path("truncated").asBoolean(false);
    }

    /**
     * 추가 지시문의 한 줄 → 지금 지시문의 CREATE 한 건.
     *
     * <ul>
     *   <li>할 일의 마감({@code dueAt})은 지금처럼 시작 칸에 둔다. 23:59나 0시면 날짜만 준 것이라 종일로.
     *   <li>시작 연도({@code sinceYear})는 {@code anniversarySinceYear}로.
     *   <li>여정은 제안이 아직 코스를 담지 못해 종일 일정으로 두고, 코스는 메모 줄로 옮긴다.
     * </ul>
     */
    private static ObjectNode createEvent(JsonNode item) {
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
        if (item.hasNonNull("sinceYear")) {
            schedule.set("anniversarySinceYear", item.get("sinceYear"));
        }
        if ("TODO".equals(kind) && item.hasNonNull("dueAt")) {
            dueAtToStart(item.get("dueAt").asText(), schedule);
        }
        if ("ITINERARY".equals(kind)) {
            kind = "PLAIN";
            schedule.put("allDay", true);
            stopsToDescription(item.path("stops"), schedule);
        }
        schedule.put("kind", kind);
        ObjectNode event = NODES.objectNode();
        event.put("action", "CREATE");
        event.set("confidence", item.path("confidence").isNumber() ? item.get("confidence") : NODES.numberNode(0.8));
        event.set("schedule", schedule);
        return event;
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

    private static void stopsToDescription(JsonNode stops, ObjectNode schedule) {
        List<String> lines = new ArrayList<>();
        for (JsonNode stop : stops) {
            String line = String.join(
                    " · ",
                    List.of(
                                    stop.path("at").asText(""),
                                    stop.path("title").asText(""),
                                    stop.path("place").asText(""))
                            .stream()
                            .filter(part -> !part.isBlank())
                            .toList());
            if (!line.isBlank()) {
                lines.add(line);
            }
        }
        if (lines.isEmpty()) {
            return;
        }
        String existing = schedule.path("description").asText("");
        String course = String.join("\n", lines);
        schedule.put("description", existing.isBlank() ? course : existing + "\n" + course);
    }

    /**
     * 변경·삭제 지시문의 한 줄 → 지금 지시문의 UPDATE·CANCEL·STEPS 한 건. {@code target}은 {@code reference}로,
     * {@code set}은 {@code changes}로, {@code steps}는 {@code stepChanges}로.
     *
     * <p>앞 대화 번호가 아직 없어, 번호로 가리키거나 이름도 때도 없이 가리킨 대상("그거")은 지금 지시문과 같게 최근 일정
     * ({@code recent})으로 옮긴다.
     */
    private static ObjectNode changeEvent(JsonNode change) {
        ObjectNode reference = NODES.objectNode();
        JsonNode target = change.path("target");
        for (String field : List.of("scope", "query", "from", "to", "location", "allDay", "occurrenceScope")) {
            if (target.hasNonNull(field)) {
                reference.set(field, target.get(field));
            }
        }
        boolean named = reference.hasNonNull("query") || reference.hasNonNull("from");
        if (target.hasNonNull("ref") || !named) {
            reference.put("recent", true);
            reference.remove(List.of("query", "from", "to"));
        }
        if (!reference.hasNonNull("scope")) {
            reference.put("scope", "ONE");
        }
        ObjectNode event = NODES.objectNode();
        event.put("action", change.path("action").asText("UPDATE"));
        event.set(
                "confidence", change.path("confidence").isNumber() ? change.get("confidence") : NODES.numberNode(0.8));
        event.set("reference", reference);
        if (change.path("set").isObject()) {
            event.set("changes", change.get("set"));
        }
        if (change.path("steps").isObject()) {
            event.set("stepChanges", change.get("steps"));
        }
        return event;
    }

    /**
     * 기준 시각과 날짜 표. 지금 지시문이 확인한 방법이다 — 모델은 날짜 계산을 할 줄 알지만 중간에 버린다. 표를 주면
     * 베껴 쓴다. 지시문은 고정해 두고 바뀌는 값은 모두 여기(사용자 쪽)에 둔다.
     */
    private static String reference(ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return "REFERENCE\nzone=" + now.getZone().getId() + "\nm1 sent " + REFERENCE_INSTANT.format(now)
                + " · today=" + today + " tomorrow=" + today.plusDays(1)
                + " this week=" + monday + ".." + monday.plusDays(6)
                + " next week=" + monday.plusWeeks(1) + ".."
                + monday.plusWeeks(1).plusDays(6) + "\n";
    }

    private static String quoted(String text) {
        return new TextNode(text).toString();
    }

    private static String photos(int count) {
        return count == 0 ? "" : " (photo " + count + ")";
    }

    /**
     * @param refers 앞 대화를 가리켰는지(번호). 앞 대화가 아직 없어 지금은 쓰지 않는다
     */
    private record Piece(String job, String text, boolean refers) {
        static Piece photosOnly() {
            return new Piece("CREATE", "", false);
        }
    }

    /** 한 입력을 읽는 동안 부른 것들. 답한 모델과 지시문 판을 모아 기록으로 남긴다. */
    private final class Calls {
        private final Input input;
        private final Set<String> models = new LinkedHashSet<>();
        private final Set<String> versions = new LinkedHashSet<>();

        private Calls(Input input) {
            this.input = input;
        }

        private String hint() {
            return input.split().hint();
        }

        private JsonNode ask(AiTask task, String system, String text, List<URI> photos, String version) {
            AiResponse response = aiGateway.generate(new AiRequest(
                    system, text, photos, new AiCaller(input.userId(), version, input.automatic()), task));
            models.add(response.model());
            versions.add(version);
            try {
                return JSON.readTree(stripCodeFence(response.content()));
            } catch (JsonProcessingException unreadable) {
                throw new IllegalStateException("AI returned an invalid " + task.key() + " response", unreadable);
            }
        }

        private String models() {
            return String.join(",", models);
        }

        private String versions() {
            return String.join("+", versions);
        }
    }

    private static String stripCodeFence(String value) {
        String trimmed = value.strip();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        return trimmed.replaceFirst("^```(?:json)?", "")
                .replaceFirst("```$", "")
                .strip();
    }
}

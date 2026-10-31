package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeamMembers;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.AvailableTeams;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListTeamTimePolls;

import lombok.RequiredArgsConstructor;

/**
 * 일정 조율(시간 투표) 카드. 멤버에게 "되는 시간을 물어요" 알림이 가므로 언제나 사람이 [보내기]를 누른다(설계 2026-10-23 Q1).
 *
 * <p>AI는 덩어리만 읽는다 — 후보 날짜(없으면 내일부터 7일), 가능한 시간, 소요 시간, 물어볼 사람 이름, 말에 있으면 내 되는 시간. 30분 칸과
 * 사람 맞추기는 서버가 한다. <b>내 답이 말에 없으면 채우지 않는다</b> — 카드에서 직접 칠하고, 칠하기 전에는 보낼 수 없다(설계 Q2 ②).
 * 칠한 답은 확인 요청의 {@code myAnswer}로 온다.
 *
 * <p>카드를 내밀기 전에 만들기와 같은 규칙을 먼저 본다 — 투표 모양({@link TimePoll#create}: 28일·가능한 시간·소요·마감)과 모임이 끝나는
 * 때. 이 모임에 남이 연 모으는 중인 조율이 있고 내가 물어본 사람이면 새로 열지 않고 그 조율을 돌려준다({@code ANSWER_OPEN_POLL}) —
 * 답하면 될 일을 두 번 묻지 않게(2026-10-28 점검).
 */
@RequiredArgsConstructor
public final class ProposeTimePollTool implements AgentTool, ActionHandler {
    static final String KIND = "time_poll";
    /** 날짜를 말하지 않은 투표는 내일부터 이만큼(설계 Q). */
    static final int DEFAULT_DAYS = 7;

    static final int SLOT_MINUTES = 30;
    private static final Set<String> KINDS = Set.of("PLAIN", "ITINERARY");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_time_poll",
            "Propose asking group members which times work (a time poll). The user reviews it, fills in their own times "
                    + "if needed, and sends it.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.text("title", "what the meeting is"),
                    ToolParam.optionalText("kind", "PLAIN or ITINERARY (default PLAIN)"),
                    ToolParam.optionalText(
                            "unit", "TIME to pick times within days, DAY to pick whole days (default TIME)"),
                    ToolParam.texts(
                            "dates", "candidate dates like 2026-11-07; leave empty for a range or the next 7 days"),
                    ToolParam.optionalText("range_start", "first date of a candidate range"),
                    ToolParam.optionalText("range_end", "last date of a candidate range, included"),
                    ToolParam.optionalText("window_start", "TIME only: earliest start like 18:00"),
                    ToolParam.optionalText("window_end", "TIME only: latest end like 22:00"),
                    ToolParam.optionalInteger("duration_minutes", "TIME only: how long, in minutes (default 60)"),
                    ToolParam.optionalInteger("duration_days", "DAY only: how many days (default 1)"),
                    ToolParam.texts("with", "member names to ask; empty means every member"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.texts(
                            "my_times",
                            "only times the user said they are free: 2026-11-07T14:00/18:00 for TIME, 2026-11-07 for DAY")),
            "일정 조율 준비 중");

    private final AvailableTeams availableTeams;
    private final TeamDirectory teamDirectory;
    private final ListTeamTimePolls listTeamTimePolls;
    private final TeamDesk desk;
    private final AskedTeamMembers members;
    private final CreateTimePoll createTimePoll;
    private final ContentFilter words;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID userId = context.principal().userId();
        UUID teamId = input.ref("team");
        if (availableTeams.of(userId, List.of(teamId)).isEmpty()) {
            return ToolOutput.note("not_proposed", "GROUP_NOT_ACTIVE");
        }
        String title = input.requireText("title");
        if (!words.allows(title)) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ALLOWED);
        }
        Optional<TimePollRow> open = openPollToAnswer(userId, teamId);
        if (open.isPresent()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("title", open.get().poll().title());
            fields.put("status", open.get().poll().status().name());
            return new ToolOutput(
                    List.of(new ToolEntity(
                            AssistantKinds.POLL, open.get().poll().id(), fields)),
                    Map.of("not_proposed", "ANSWER_OPEN_POLL"));
        }
        String kind = input.text("kind").orElse("PLAIN");
        if (!KINDS.contains(kind)) {
            throw ToolRejectedException.invalidInput("kind must be PLAIN or ITINERARY");
        }
        TimePollUnit unit = enumOf(TimePollUnit.class, input.text("unit").orElse("TIME"), "unit");
        ZoneId zone = timezones.timezoneOf(userId);
        LocalDate today = LocalDate.now(clock.withZone(zone));

        List<LocalDate> dates = new ArrayList<>();
        for (String date : input.texts("dates")) {
            dates.add(dayOf(date, "dates"));
        }
        Optional<LocalDate> rangeStart = optionalDay(input.text("range_start"), "range_start");
        Optional<LocalDate> rangeEnd = optionalDay(input.text("range_end"), "range_end");
        TimePollDateMode mode = dates.isEmpty() ? TimePollDateMode.RANGE : TimePollDateMode.DATES;
        if (mode == TimePollDateMode.RANGE && rangeStart.isEmpty()) {
            rangeStart = Optional.of(today.plusDays(1));
            rangeEnd = Optional.of(today.plusDays(DEFAULT_DAYS));
        }
        if (mode == TimePollDateMode.RANGE && rangeEnd.isEmpty()) {
            rangeEnd = rangeStart;
        }

        LocalTime windowStart = null;
        LocalTime windowEnd = null;
        Integer minutes = null;
        Integer days = null;
        if (unit == TimePollUnit.TIME) {
            windowStart = timeOf(input.text("window_start").orElseThrow(() -> missing("window_start")), "window_start");
            windowEnd = timeOf(input.text("window_end").orElseThrow(() -> missing("window_end")), "window_end");
            minutes = input.integer("duration_minutes").map(Long::intValue).orElse(60);
        } else {
            days = input.integer("duration_days").map(Long::intValue).orElse(1);
        }

        Map<UUID, String> others = new LinkedHashMap<>();
        members.of(userId, teamId).forEach(member -> others.put(member.userId(), member.nickname()));
        Set<UUID> chosen = new LinkedHashSet<>();
        for (String name : input.texts("with")) {
            Optional<UUID> person = MemberNames.match(name, others);
            if (person.isEmpty()) {
                return ToolOutput.note("not_proposed", "NO_SINGLE_MEMBER_BY_THAT_NAME: " + name);
            }
            chosen.add(person.get());
        }
        boolean everyone = chosen.isEmpty() || chosen.size() == others.size();

        List<LocalDate> candidates = mode == TimePollDateMode.DATES
                ? dates
                : rangeStart.get().datesUntil(rangeEnd.get().plusDays(1)).toList();
        List<TimePollCell> mine = cellsOf(input.texts("my_times"), unit, candidates, windowStart, windowEnd, zone);

        ObjectNode payload = json.createObjectNode();
        payload.put("team", teamId.toString());
        payload.put("title", title);
        payload.put("kind", kind);
        payload.put("audience", everyone ? TeamAudience.ALL.name() : TeamAudience.SELECTED.name());
        ArrayNode targets = payload.putArray("targets");
        if (!everyone) {
            chosen.forEach(id -> targets.add(id.toString()));
        }
        payload.put("unit", unit.name());
        payload.put("dateMode", mode.name());
        ArrayNode dateList = payload.putArray("dates");
        dates.forEach(date -> dateList.add(date.toString()));
        payload.put("rangeStart", rangeStart.map(LocalDate::toString).orElse(null));
        payload.put("rangeEnd", rangeEnd.map(LocalDate::toString).orElse(null));
        payload.put("windowStart", windowStart == null ? null : windowStart.toString());
        payload.put("windowEnd", windowEnd == null ? null : windowEnd.toString());
        payload.put("durationMinutes", minutes);
        payload.put("durationDays", days);
        payload.put("timezone", zone.getId());
        payload.put("location", input.text("location").orElse(null));
        payload.set("myAnswer", mine.isEmpty() ? json.nullNode() : answerJson(json, mine));
        Optional<String> refused = refusalOf(userId, teamId, pollOf(payload, null));
        if (refused.isPresent()) {
            return ToolOutput.note("not_proposed", refused.get());
        }

        Optional<String> teamName = desk.nameOf(context, teamId);
        ObjectNode shown = payload.deepCopy();
        shown.remove("team");
        shown.remove("targets");
        shown.put("teamId", teamId.toString());
        shown.put("teamName", teamName.orElse(""));
        ArrayNode people = shown.putArray("people");
        if (!everyone) {
            chosen.forEach(id -> people.add(others.get(id)));
        }
        shown.put("needsMyAnswer", mine.isEmpty());
        ActionCards.entry(
                shown,
                ActionCards.screen("team_detail").put("teamId", teamId.toString()),
                ActionCards.edit(
                        ActionCards.screen("time_poll_create").put("teamId", teamId.toString()), prefillOf(payload)));
        payload.set("shown", shown);
        return desk.offer(context, KIND, payload, "‘" + teamName.orElse("") + "’에 ‘" + title + "’ 되는 시간을 물어봐요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        String title = payload.path("title").asText();
        words.requireAllowed("title", title);
        JsonNode answer = input.has("myAnswer") ? input.get("myAnswer") : payload.path("myAnswer");
        TimePoll created = createTimePoll.create(userId, teamId, pollOf(payload, replyOf(answer)));
        return Optional.of(json.createObjectNode().put("pollId", created.id().toString()));
    }

    /**
     * [수정하기]가 채울 만들기 폼 — 카드의 값 그대로이고, 받을 멤버는 {@code targetUserIds}로 싣는다(골라 보내기를 그대로 채우게). 보이는 칸
     * ({@code people})은 이름만이고 멤버 id는 이 채울 값에만 있다 — 차단 사이를 뺀 그 모임의 멤버 목록(만들기 화면과 같다)에서 고른 사람들이다.
     */
    private static ObjectNode prefillOf(ObjectNode payload) {
        ObjectNode prefill = payload.deepCopy();
        prefill.remove("team");
        prefill.remove("targets");
        prefill.putArray("targetUserIds").addAll((ArrayNode) payload.get("targets"));
        return prefill;
    }

    /** 카드에 담은 값을 만들기 입력으로 — 미리 보기와 누를 때가 같은 모양을 지난다. */
    private static NewTimePoll pollOf(JsonNode payload, TimePollReply reply) {
        List<UUID> targets = new ArrayList<>();
        payload.path("targets").forEach(id -> targets.add(UUID.fromString(id.asText())));
        List<LocalDate> dates = new ArrayList<>();
        payload.path("dates").forEach(date -> dates.add(LocalDate.parse(date.asText())));
        return new NewTimePoll(
                payload.path("title").asText(),
                TeamCategoryType.valueOf(payload.path("kind").asText()),
                TeamAudience.valueOf(payload.path("audience").asText()),
                targets,
                null,
                TimePollUnit.valueOf(payload.path("unit").asText()),
                TimePollDateMode.valueOf(payload.path("dateMode").asText()),
                dates,
                text(payload, "rangeStart").map(LocalDate::parse).orElse(null),
                text(payload, "rangeEnd").map(LocalDate::parse).orElse(null),
                text(payload, "windowStart").map(LocalTime::parse).orElse(null),
                text(payload, "windowEnd").map(LocalTime::parse).orElse(null),
                payload.path("durationMinutes").isNumber()
                        ? payload.path("durationMinutes").asInt()
                        : null,
                payload.path("durationDays").isNumber()
                        ? payload.path("durationDays").asInt()
                        : null,
                null,
                payload.path("timezone").asText(),
                text(payload, "location").orElse(null),
                null,
                List.of(),
                reply,
                null);
    }

    /**
     * 만들기가 막을 까닭 — 투표 모양({@link TimePoll#create}의 규칙)과 모임이 끝나는 때. 만든 사람의 답은 카드에서 칠하므로 여기서 보지
     * 않는다.
     */
    private Optional<String> refusalOf(UUID userId, UUID teamId, NewTimePoll poll) {
        TimePoll drafted;
        try {
            drafted = TimePoll.create(userId, teamId, poll, poll.audience(), true, clock.instant());
        } catch (InvalidTimePollException wrong) {
            return Optional.of(wrong.reason().name());
        }
        Optional<Instant> endsAt = teamDirectory.endsAtOf(teamId);
        if (endsAt.isPresent() && drafted.lastStart().isAfter(endsAt.get())) {
            return Optional.of("AFTER_GROUP_ENDS");
        }
        return Optional.empty();
    }

    /** 이 모임에 남이 연, 아직 모으는 중이고 내가 물어본 사람인 조율. */
    private Optional<TimePollRow> openPollToAnswer(UUID userId, UUID teamId) {
        try {
            return listTeamTimePolls.list(userId, teamId).stream()
                    .filter(row -> row.poll().isOpen())
                    .filter(row -> !userId.equals(row.poll().createdBy()))
                    .filter(row -> !row.canApply())
                    .findFirst();
        } catch (TeamUnavailableException hidden) {
            return Optional.empty();
        }
    }

    /**
     * 말한 덩어리를 칸으로. 시간대 투표는 덩어리 안의 30분 칸 중 후보 날짜·가능한 시간 안에 드는 것, 하루 종일 투표는 후보 날짜 중 말한 날.
     */
    static List<TimePollCell> cellsOf(
            List<String> said,
            TimePollUnit unit,
            List<LocalDate> candidates,
            LocalTime windowStart,
            LocalTime windowEnd,
            ZoneId zone) {
        Set<LocalDate> allowed = Set.copyOf(candidates);
        List<TimePollCell> cells = new ArrayList<>();
        for (String chunk : said) {
            if (unit == TimePollUnit.DAY) {
                LocalDate day = dayOf(chunk, "my_times");
                if (allowed.contains(day)) {
                    cells.add(TimePollCell.day(day));
                }
                continue;
            }
            String[] parts = chunk.split("/");
            if (parts.length != 2) {
                throw ToolRejectedException.invalidInput("my_times must look like 2026-11-07T14:00/18:00");
            }
            LocalDateTime from;
            LocalDateTime end;
            try {
                from = LocalDateTime.parse(parts[0].strip());
                end = endOf(from, parts[1].strip());
            } catch (DateTimeParseException wrong) {
                throw ToolRejectedException.invalidInput("my_times must look like 2026-11-07T14:00/18:00");
            }
            if (!allowed.contains(from.toLocalDate())) {
                continue;
            }
            LocalDateTime windowFrom = from.toLocalDate().atTime(windowStart);
            LocalDateTime windowTo = windowEnd.equals(LocalTime.MIDNIGHT)
                    ? from.toLocalDate().plusDays(1).atStartOfDay()
                    : from.toLocalDate().atTime(windowEnd);
            for (LocalDateTime slot = alignUp(from);
                    slot.plusMinutes(SLOT_MINUTES).compareTo(end) <= 0;
                    slot = slot.plusMinutes(SLOT_MINUTES)) {
                if (!slot.isBefore(windowFrom) && slot.plusMinutes(SLOT_MINUTES).compareTo(windowTo) <= 0) {
                    cells.add(TimePollCell.slot(slot.atZone(zone).toInstant()));
                }
            }
        }
        return cells.stream().distinct().toList();
    }

    /**
     * 끝 시각 — "18:00"이 본 모양이고 "2026-11-07T21:00"처럼 날을 붙여도 받는다(실측 10-31: 날을 붙인 끝을 거절당하고 다시 부를 틈 없이 "등록하지
     * 못했어요"로 끝났다). 자정은 다음 날 0시다.
     */
    static LocalDateTime endOf(LocalDateTime from, String text) {
        if (text.contains("T")) {
            return LocalDateTime.parse(text);
        }
        LocalTime to = LocalTime.parse(text);
        return to.equals(LocalTime.MIDNIGHT)
                ? from.toLocalDate().plusDays(1).atStartOfDay()
                : from.toLocalDate().atTime(to);
    }

    private static LocalDateTime alignUp(LocalDateTime at) {
        int over = at.getMinute() % SLOT_MINUTES;
        LocalDateTime floor = at.withSecond(0).withNano(0).minusMinutes(over);
        return over == 0 && at.getSecond() == 0 ? floor : floor.plusMinutes(SLOT_MINUTES);
    }

    static ObjectNode answerJson(ObjectMapper json, List<TimePollCell> cells) {
        ObjectNode answer = json.createObjectNode().put("none", false);
        ArrayNode slots = answer.putArray("slotStarts");
        ArrayNode days = answer.putArray("days");
        for (TimePollCell cell : cells) {
            if (cell.slotStart() != null) {
                slots.add(cell.slotStart().toString());
            } else {
                days.add(cell.day().toString());
            }
        }
        return answer;
    }

    /** 앱의 일정 조율 만들기와 같은 모양({@code none}·{@code slotStarts}·{@code days}). 없으면 비어 있다 — 만들기가 400으로 막는다. */
    static TimePollReply replyOf(JsonNode answer) {
        if (answer == null || answer.isNull() || !answer.isObject()) {
            return null;
        }
        if (answer.path("none").asBoolean()) {
            return TimePollReply.nothingWorks();
        }
        List<TimePollCell> cells = new ArrayList<>();
        answer.path("slotStarts")
                .forEach(slot -> cells.add(TimePollCell.slot(
                        java.time.OffsetDateTime.parse(slot.asText()).toInstant())));
        answer.path("days").forEach(day -> cells.add(TimePollCell.day(LocalDate.parse(day.asText()))));
        return TimePollReply.of(cells);
    }

    private static Optional<String> text(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        return node == null || node.isNull() ? Optional.empty() : Optional.of(node.asText());
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String value, String field) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException wrong) {
            throw ToolRejectedException.invalidInput(field + " is not one of the listed values");
        }
    }

    private static LocalDate dayOf(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(field + " must be a date like 2026-11-07");
        }
    }

    private static Optional<LocalDate> optionalDay(Optional<String> value, String field) {
        return value.map(day -> dayOf(day, field));
    }

    private static LocalTime timeOf(String value, String field) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(field + " must be a time like 18:00");
        }
    }

    private static ToolRejectedException missing(String field) {
        return ToolRejectedException.invalidInput("missing field: " + field + " (needed for a TIME poll)");
    }
}

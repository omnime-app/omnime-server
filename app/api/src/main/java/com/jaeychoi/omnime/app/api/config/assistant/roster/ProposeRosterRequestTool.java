package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestInput;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RequestLimits;
import com.jaeychoi.omnime.domain.roster.request.RequestSheet;
import com.jaeychoi.omnime.domain.roster.request.SubmitRosterRequest;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 내 신청 칠하기(2-4절 "24일이랑 31일 안 돼", "주말에 쉬고 싶어", "12일은 오픈 하고 싶어", "이번 달 15일만 일하고 싶어") — 말한 날만 칠하고 나머지 신청은
 * 그대로 둔다. 범위 말(기간·요일)은 코드가 근무표 기간 안의 날짜로 펼친다. 나에게만 닿는 일이라 <b>자동 모드이고 확신이 하한을 넘으면 바로</b> 보내고
 * "했어요" 줄과 [되돌리기]가 붙는다({@link AutoApply}, 4절). 아니면 카드다.
 *
 * <p>막는 것은 앱의 신청 화면과 같다 — 근무할 멤버만, 신청 받기 근무표가 받는 중이고 마감 전일 때만, 휴무 희망·"안 돼요"의 수는 근무 규칙의 상한
 * 안, 원하는 근무 수는 0~기간의 날 수, 하고 싶은 말은 200자. 카드를 만들 때 미리 보고, 보낼 때 {@link SubmitRosterRequest#submit}이 잠근 근무표로
 * 다시 본다. 칠한 것은 보낼 때의 신청에 얹는다 — 그사이 앱에서 고친 날은 지키고 말한 날만 바꾼다.
 *
 * <p>되돌리기는 칠하기 전의 신청으로 통째로 돌린다 — 그사이 신청이 다시 바뀌었으면 되돌리지 않는다.
 *
 * <p><b>첫 신청은 늘 카드다</b>(2026-10-31). 아직 보낸 적 없는 사람의 신청을 바로 보내면 되돌려도 "보냄"이 남는다 — 보내지 않음으로 돌리는 길이
 * 없어 모임장의 신청 현황에 보내지 않은 사람이 보낸 사람으로 보인다. 그래서 바로 하는 것은 이미 보낸 신청을 고칠 때뿐이고, 되돌리기는 늘 보낸
 * 신청으로 돌린다. 보낼 때 다시 본다({@link #executeNow}) — 카드를 만든 뒤가 아니라 보내는 순간에 아직 보내지 않았으면 기다리는 카드가 된다.
 */
@RequiredArgsConstructor
public final class ProposeRosterRequestTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_request";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_request",
            "Paint the user's own shift request on a roster that takes requests: days they cannot work (안 돼요), days"
                    + " they wish off (휴무 희망), shifts they want (원해요), days to unmark, how many shifts they want and a"
                    + " note. Days can be YYYY-MM-DD, a day number (\"14\", that day in the roster), a range"
                    + " YYYY-MM-DD..YYYY-MM-DD, or a weekday MON..SUN (every one in"
                    + " the roster). Sent right away when the user's settings allow it; otherwise a card.",
            List.of(
                    ToolParam.texts("unavailable", "days the user cannot work"),
                    ToolParam.texts("off", "days the user wishes to be off"),
                    ToolParam.texts("want", "a day and a shift the user wants, as 'YYYY-MM-DD 오픈' or 'SAT 마감'"),
                    ToolParam.texts("clear", "days to unmark"),
                    ToolParam.optionalInteger("desired_count", "how many shifts the user wants in this roster"),
                    ToolParam.optionalText("note", "what the user wants to tell the leader"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM,
                    AutoApply.CONFIDENCE),
            "신청 칠하는 중");

    private final RosterDesk desk;
    private final SubmitRosterRequest submit;
    private final AutoApply autoApply;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·하고 싶은 말·근무 바꾸기의 말·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.MY_REQUESTS, Optional.empty());
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        UUID me = context.principal().userId();
        RequestSheet sheet;
        try {
            sheet = submit.view(me, seat.roster().id());
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        if (!sheet.open()) {
            return RosterDesk.refusal("ROSTER_REQUESTS_CLOSED", "신청이 마감됐어요.");
        }
        Roster roster = sheet.roster();
        Map<LocalDate, RequestDay> set = new TreeMap<>();
        paint(set, RosterDesk.expand(input.texts("unavailable"), roster), RequestKind.UNAVAILABLE, null);
        paint(set, RosterDesk.expand(input.texts("off"), roster), RequestKind.OFF_WISH, null);
        for (String wish : input.texts("want")) {
            String[] parts = wish.strip().split("\\s+", 2);
            if (parts.length < 2) {
                throw ToolRejectedException.invalidInput("want is 'DAY SHIFT'");
            }
            List<ShiftType> shifts = RosterDesk.shifts(roster.rules(), parts[1]);
            if (shifts.size() != 1) {
                return RosterDesk.refusal("NO_SUCH_SHIFT", "근무표에 없는 근무 시간대예요.");
            }
            paint(
                    set,
                    RosterDesk.expand(List.of(parts[0]), roster),
                    RequestKind.SHIFT_WISH,
                    shifts.getFirst().id());
        }
        List<LocalDate> cleared = RosterDesk.expand(input.texts("clear"), roster);
        cleared.forEach(day -> {
            if (set.containsKey(day)) {
                throw ToolRejectedException.invalidInput("a day is both painted and cleared");
            }
        });
        Optional<Long> desired = input.integer("desired_count");
        Optional<String> note = input.text("note").filter(text -> !text.isBlank());
        if (set.isEmpty() && cleared.isEmpty() && desired.isEmpty() && note.isEmpty()) {
            return RosterDesk.refusal("NOTHING_TO_PAINT", "칠할 날을 찾지 못했어요. 근무표 기간 안의 날짜를 말해 주세요.");
        }
        ObjectNode payload =
                desk.json().createObjectNode().put("roster", roster.id().toString());
        ArrayNode paints = payload.putArray("set");
        set.values().forEach(day -> paints.add(dayJson(day)));
        ArrayNode clears = payload.putArray("clear");
        cleared.forEach(day -> clears.add(day.toString()));
        desired.ifPresent(count -> payload.put("desiredShiftCount", count.intValue()));
        note.ifPresent(text -> payload.put("note", text.strip()));
        RequestInput after = merged(sheet.request(), payload);
        try {
            requireWithin(roster, sheet.limits(), after);
        } catch (InvalidRosterException over) {
            return RosterDesk.refusal(over);
        }
        ObjectNode shown = desk.shown(payload, seat)
                .put("deadline", roster.requestDeadline().toString())
                .put("maxOffWishes", sheet.limits().maxOffWishes())
                .put("maxUnavailable", sheet.limits().maxUnavailable());
        ArrayNode changes = shown.putArray("changes");
        set.values().forEach(day -> changes.addObject()
                .put("date", day.date().toString())
                .put("mark", day.kind().name())
                .put("shiftId", day.shiftId())
                .put(
                        "shiftName",
                        day.shiftId() == null
                                ? null
                                : roster.rules().shift(day.shiftId()).name())
                .put("label", label(roster, day)));
        cleared.forEach(day -> changes.addObject()
                .put("date", day.toString())
                .put("mark", "NONE")
                .put("label", RosterDesk.dayLabel(day) + " 표시 지우기"));
        desired.ifPresent(count -> shown.put("desiredShiftCount", count.intValue()));
        note.ifPresent(text -> shown.put("note", text.strip()));
        shown.set("open", desk.screen("roster_my_requests", roster));
        ObjectNode edit = desk.screen("roster_my_requests", roster);
        edit.set("prefill", requestJson(after));
        shown.set("edit", edit);
        int painted = set.size() + cleared.size();
        String head = "‘" + roster.title() + "’ 신청에 ";
        String what = painted > 0 ? painted + "일을 칠" : "원하는 근무 수·하고 싶은 말을 적";
        if (!sheet.request().submitted()) {
            return desk.offer(context, KIND, payload, head + what + "해요");
        }
        return autoApply.offer(
                desk.actions(),
                context,
                KIND,
                payload,
                head + what + "해요",
                head + what + "했어요",
                AutoApply.confidenceOf(input));
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText());
    }

    /** 보낼 때의 신청에 칠한 것을 얹어 통째로 보낸다 — 근무할 멤버인지·마감·상한은 유스케이스가 잠근 뒤 다시 본다. */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID rosterId = UUID.fromString(payload.path("roster").asText());
        RequestSheet now = submit.view(userId, rosterId);
        RequestSheet sent = submit.submit(userId, rosterId, merged(now.request(), payload));
        return Optional.of(requestJson(asInput(sent.request())));
    }

    /** 바로 보내기 — 아직 보낸 적 없는 신청이면 보내지 않고 기다리는 카드가 된다(첫 신청은 늘 카드). */
    @Override
    public Optional<JsonNode> executeNow(UUID userId, JsonNode payload) {
        RequestSheet now =
                submit.view(userId, UUID.fromString(payload.path("roster").asText()));
        if (!now.request().submitted()) {
            throw new IllegalStateException("a first request always waits on a card");
        }
        return execute(userId, payload, desk.json().createObjectNode());
    }

    /** 칠하기 전의 내 신청 — 보내기 직전에 읽는다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        RequestSheet now =
                submit.view(userId, UUID.fromString(payload.path("roster").asText()));
        ObjectNode undo = desk.json().createObjectNode();
        undo.set("before", requestJson(asInput(now.request())));
        return Optional.of(undo);
    }

    /** 지금 신청이 Omni가 보낸 그대로일 때만 칠하기 전으로 돌린다. */
    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        UUID rosterId = UUID.fromString(payload.path("roster").asText());
        RequestSheet now = submit.view(userId, rosterId);
        JsonNode written = result.orElseThrow(() -> new ActionNoLongerReversibleException("nothing was written"));
        if (!requestJson(asInput(now.request())).equals(written)) {
            throw new ActionNoLongerReversibleException("the request was changed since");
        }
        submit.submit(userId, rosterId, inputOf(undo.path("before")));
    }

    // ---- 칠하기 ----

    private static void paint(Map<LocalDate, RequestDay> set, List<LocalDate> days, RequestKind kind, String shiftId) {
        for (LocalDate day : days) {
            RequestDay painted = new RequestDay(day, kind, shiftId);
            RequestDay before = set.put(day, painted);
            if (before != null && !before.equals(painted)) {
                throw ToolRejectedException.invalidInput("a day has two marks");
            }
        }
    }

    /** 지금 신청 + 칠한 것. 비운 날은 표시를 지우고, 원하는 근무 수·하고 싶은 말은 말했을 때만 바꾼다. */
    static RequestInput merged(MemberRequest current, JsonNode payload) {
        Map<LocalDate, RequestDay> days = new TreeMap<>();
        current.days().forEach(day -> days.put(day.date(), day));
        payload.path("clear").forEach(day -> days.remove(LocalDate.parse(day.asText())));
        payload.path("set").forEach(day -> {
            RequestDay painted = dayOf(day);
            days.put(painted.date(), painted);
        });
        Integer desired = payload.has("desiredShiftCount")
                ? Integer.valueOf(payload.path("desiredShiftCount").asInt())
                : current.desiredShiftCount();
        String note = payload.has("note") ? payload.path("note").asText() : current.note();
        return new RequestInput(new ArrayList<>(days.values()), desired, note);
    }

    /** 카드를 만들 때 미리 보는 상한 — 보낼 때 유스케이스가 같은 산수로 다시 본다. */
    private static void requireWithin(Roster roster, RequestLimits limits, RequestInput after) {
        long off = after.days().stream()
                .filter(day -> day.kind() == RequestKind.OFF_WISH)
                .count();
        if (off > limits.maxOffWishes()) {
            throw new InvalidRosterException(
                    InvalidRosterException.Reason.TOO_MANY_OFF_WISHES, "too many off wishes", limits.maxOffWishes());
        }
        long unavailable = after.days().stream()
                .filter(day -> day.kind() == RequestKind.UNAVAILABLE)
                .count();
        if (unavailable > limits.maxUnavailable()) {
            throw new InvalidRosterException(
                    InvalidRosterException.Reason.TOO_MANY_UNAVAILABLE,
                    "too many unavailable days",
                    limits.maxUnavailable());
        }
        Integer desired = after.desiredShiftCount();
        if (desired != null && (desired < 0 || desired > roster.days())) {
            throw new InvalidRosterException(
                    InvalidRosterException.Reason.INVALID_DESIRED_SHIFT_COUNT,
                    "desired shift count is out of range",
                    roster.days());
        }
        String note = after.note();
        if (note != null && note.codePointCount(0, note.length()) > SubmitRosterRequest.MAX_NOTE_LENGTH) {
            throw new InvalidRosterException(
                    InvalidRosterException.Reason.REQUEST_NOTE_TOO_LONG,
                    "request note is too long",
                    SubmitRosterRequest.MAX_NOTE_LENGTH);
        }
    }

    private static String label(Roster roster, RequestDay day) {
        String mark = GetRosterRequestsTool.kindLabel(day.kind());
        if (day.shiftId() != null) {
            mark = roster.rules().shift(day.shiftId()).name() + " " + mark;
        }
        return RosterDesk.dayLabel(day.date()) + " " + mark;
    }

    // ---- 모양 ----

    private static RequestInput asInput(MemberRequest request) {
        return new RequestInput(request.days(), request.desiredShiftCount(), request.note());
    }

    private ObjectNode requestJson(RequestInput request) {
        ObjectNode node = desk.json().createObjectNode();
        ArrayNode days = node.putArray("days");
        request.days().forEach(day -> days.add(dayJson(day)));
        if (request.desiredShiftCount() != null) {
            node.put("desiredShiftCount", request.desiredShiftCount());
        } else {
            node.putNull("desiredShiftCount");
        }
        node.put("note", request.note());
        return node;
    }

    private ObjectNode dayJson(RequestDay day) {
        ObjectNode node = desk.json()
                .createObjectNode()
                .put("date", day.date().toString())
                .put("kind", day.kind().name());
        if (day.shiftId() != null) {
            node.put("shiftId", day.shiftId());
        }
        return node;
    }

    private static RequestDay dayOf(JsonNode day) {
        String shiftId = day.hasNonNull("shiftId") ? day.path("shiftId").asText() : null;
        return new RequestDay(
                LocalDate.parse(day.path("date").asText()),
                RequestKind.valueOf(day.path("kind").asText()),
                shiftId);
    }

    private static RequestInput inputOf(JsonNode request) {
        List<RequestDay> days = new ArrayList<>();
        request.path("days").forEach(day -> days.add(dayOf(day)));
        Integer desired = request.path("desiredShiftCount").isNull()
                ? null
                : Integer.valueOf(request.path("desiredShiftCount").asInt());
        String note =
                request.path("note").isNull() ? null : request.path("note").asText();
        return new RequestInput(days, desired, note);
    }
}

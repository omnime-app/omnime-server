package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidate;
import com.jaeychoi.omnime.domain.roster.swap.SwapCandidates;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.view.ViewPublishedRoster;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 멤버의 근무 바꾸기 요청(근무 바꾸기 설계 8절, 2-5절) — 맞교환("12일 오픈 서연이랑 바꿔 줘"), 넘기기("토요일 근무 지훈한테 넘겨 줘"), 대신할 사람
 * 찾기("토요일 못 나가, 대신할 사람 찾아 줘"). 상대와 칸은 앱의 후보와 같은 {@link RequestRosterSwap#candidates}에서 고른다 — 후보에 없거나(차단 관계·
 * 근무표 밖은 처음부터 없다, 까닭은 말하지 않는다) 고를 수 없으면 카드를 만들지 않고 까닭과 고를 수 있는 다른 사람을 돌려준다. 대신할 사람 찾기에 물을
 * 사람이 0명이면 [모임장에게 알리기] 카드를 낸다. 모임장은 자기 칸도 편집에서 바로 바꾼다(칸 바꾸기). 남에게 닿는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterSwapTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_swap";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_swap",
            "A member asks to change one of their own published shifts: SWAP (trade with name's shift), GIVE (to name,"
                    + " who is off that day) or OPEN_CALL (ask everyone who can take it). The server checks the people and"
                    + " the rules; the user sends it from a card.",
            List.of(
                    ToolParam.text("kind", "SWAP, GIVE or OPEN_CALL"),
                    ToolParam.text("date", "the day of the user's shift, " + RosterDesk.DAY_FORMAT),
                    ToolParam.optionalText("shift", "the user's shift name that day, when they work twice"),
                    ToolParam.optionalText("name", "the other member (SWAP, GIVE)"),
                    ToolParam.optionalText("other_date", "SWAP: the other member's day, when not the same day"),
                    ToolParam.optionalText("other_shift", "SWAP: the other member's shift name, when they work twice"),
                    ToolParam.optionalText("message", "what the user wants to say with it"),
                    RosterDesk.ROSTER,
                    RosterDesk.TEAM),
            "근무 바꾸기 준비 중");

    private final RosterDesk desk;
    private final ViewPublishedRoster published;
    private final RequestRosterSwap requests;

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
        SwapKind kind = ListSwapCandidatesTool.kindOf(input)
                .orElseThrow(() -> ToolRejectedException.invalidInput("kind is SWAP, GIVE or OPEN_CALL"));
        LocalDate date = desk.dayOf(context, input.requireText("date"));
        RosterDesk.Lookup lookup = desk.find(context, input, RosterDesk.Need.WORKING_PUBLISHED, Optional.of(date));
        if (lookup instanceof RosterDesk.Stop stop) {
            return stop.output();
        }
        RosterDesk.Seat seat = ((RosterDesk.Found) lookup).seat();
        if (seat.owner()) {
            return ownerEdits(context, input, kind, date);
        }
        Optional<String> message = input.text("message").filter(text -> !text.isBlank());
        if (message.isPresent() && message.get().strip().length() > RosterSwap.MAX_MESSAGE_LENGTH) {
            return RosterDesk.refusal(
                    "ROSTER_SWAP_MESSAGE_TOO_LONG", "하고 싶은 말은 " + RosterSwap.MAX_MESSAGE_LENGTH + "자까지 적을 수 있어요.");
        }
        ListSwapCandidatesTool.Mine mine =
                ListSwapCandidatesTool.myShift(desk, published, context, seat, date, input.text("shift"));
        if (mine.stop().isPresent()) {
            return mine.stop().get();
        }
        RosterAssignment from = mine.cell().orElseThrow();
        UUID me = context.principal().userId();
        SwapCandidates found;
        try {
            found = requests.candidates(me, seat.roster().id(), date, from.shiftId(), kind);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
        Roster roster = seat.roster();
        Map<UUID, String> names = desk.shownNames(
                me,
                false,
                found.candidates().stream().map(SwapCandidate::userId).toList());
        ObjectNode payload = desk.json()
                .createObjectNode()
                .put("roster", roster.id().toString())
                .put("kind", kind.name())
                .put("date", date.toString())
                .put("shiftId", from.shiftId());
        message.ifPresent(text -> payload.put("message", text.strip()));
        ObjectNode shown = desk.shown(payload, seat)
                .put("kind", kind.name())
                .put("from", RosterDesk.dayLabel(date) + " " + RosterDesk.cellLabel(roster.rules(), from))
                .put("date", date.toString())
                .put("shiftId", from.shiftId())
                .put("deadline", found.deadline().toString());
        message.ifPresent(text -> shown.put("message", text.strip()));
        ObjectNode compose = desk.screen("roster_swap_compose", roster)
                .put("kind", kind.name())
                .put("date", date.toString())
                .put("shiftId", from.shiftId());
        shown.set("open", compose);
        if (kind == SwapKind.OPEN_CALL) {
            List<SwapCandidate> asked = found.candidates().stream()
                    .filter(SwapCandidate::selectable)
                    .toList();
            if (asked.isEmpty()) {
                if (found.ownerAlertedAt() != null) {
                    return RosterDesk.refusal("LEADER_ALREADY_TOLD", "맡을 수 있는 사람이 없어요. 이미 모임장에게 알렸어요.");
                }
                return ProposeRosterOwnerAlertTool.offerForShift(desk, context, seat, from);
            }
            ArrayNode invitees = shown.putArray("invitees");
            asked.forEach(candidate -> invitees.addObject()
                    .put("userId", candidate.userId().toString())
                    .put("name", names.getOrDefault(candidate.userId(), RosterDesk.HIDDEN_NAME)));
            ObjectNode edit = compose.deepCopy();
            message.ifPresent(text -> edit.put("message", text.strip()));
            shown.set("edit", edit);
            return desk.offer(
                    context, KIND, payload, shown.path("from").asText() + " 대신할 사람을 " + asked.size() + "명에게 물어봐요");
        }
        String said = input.text("name")
                .filter(text -> !text.isBlank())
                .orElseThrow(() -> ToolRejectedException.invalidInput(kind + " needs name"));
        Map<UUID, String> pickable = new LinkedHashMap<>();
        found.candidates().forEach(candidate -> pickable.put(candidate.userId(), names.get(candidate.userId())));
        RosterDesk.Who who = RosterDesk.who(said, pickable);
        if (!(who instanceof RosterDesk.One one)) {
            return who instanceof RosterDesk.Nobody
                    ? RosterDesk.refusal("NOT_A_CANDIDATE", said + "님과는 이 근무를 바꿀 수 없어요.")
                    : desk.unclearPerson(
                            context, said, who, pickable, seat.team().name());
        }
        List<SwapCandidate> theirs = found.candidates().stream()
                .filter(candidate -> candidate.userId().equals(one.userId()))
                .toList();
        if (kind == SwapKind.SWAP) {
            Optional<LocalDate> otherDate = desk.optionalDay(context, input, "other_date");
            Optional<String> otherShift = input.text("other_shift").filter(text -> !text.isBlank());
            List<String> shifts = otherShift
                    .map(text -> RosterDesk.shifts(roster.rules(), text).stream()
                            .map(ShiftType::id)
                            .toList())
                    .orElse(List.of());
            LocalDate day = otherDate.orElse(date);
            List<SwapCandidate> theirOtherDays = theirs;
            theirs = theirs.stream()
                    .filter(candidate -> candidate.to().date().equals(day))
                    .filter(candidate ->
                            shifts.isEmpty() || shifts.contains(candidate.to().shiftId()))
                    .toList();
            if (theirs.isEmpty()) {
                return noShiftToSwap(
                        me, roster, date, from, day, pickable.get(one.userId()), one.userId(), theirOtherDays);
            }
            if (theirs.size() > 1) {
                return desk.choose(
                        context,
                        pickable.get(one.userId()) + "님의 어느 근무와 바꿀까요?",
                        theirs.stream()
                                .map(candidate -> {
                                    String label =
                                            RosterDesk.dayLabel(candidate.to().date()) + " "
                                                    + RosterDesk.cellLabel(roster.rules(), candidate.to());
                                    return new RosterDesk.Choice(label, label + " 근무와 바꿀게요");
                                })
                                .toList());
            }
        }
        SwapCandidate picked = theirs.getFirst();
        if (!picked.selectable()) {
            Map<String, Object> notes = new LinkedHashMap<>(
                    RosterDesk.refusal("ROSTER_SWAP_" + picked.reason().name(), whyNot(picked))
                            .notes());
            notes.put(
                    "violations",
                    picked.violations().stream()
                            .map(violation -> desk.violation(violation, found.accounts(), names))
                            .toList());
            notes.put(
                    "others_who_can",
                    found.candidates().stream()
                            .filter(SwapCandidate::selectable)
                            .map(candidate -> names.getOrDefault(candidate.userId(), RosterDesk.HIDDEN_NAME))
                            .distinct()
                            .limit(RosterDesk.MAX_CHOICES)
                            .toList());
            return new ToolOutput(List.of(), notes);
        }
        payload.put("targetUserId", one.userId().toString());
        shown.put("targetUserId", one.userId().toString()).put("targetName", pickable.get(one.userId()));
        if (picked.to() != null) {
            payload.put("toDate", picked.to().date().toString())
                    .put("toShiftId", picked.to().shiftId());
            shown.put(
                    "to",
                    RosterDesk.dayLabel(picked.to().date()) + " " + RosterDesk.cellLabel(roster.rules(), picked.to()));
        }
        if (picked.load() != null) {
            shown.putObject("targetAfter")
                    .put("workDays", picked.load().workDays())
                    .put("consecutiveDays", picked.load().consecutiveDays())
                    .put("weekDays", picked.load().weekDays());
        }
        ObjectNode edit = compose.deepCopy().put("targetUserId", one.userId().toString());
        if (picked.to() != null) {
            edit.putObject("to")
                    .put("date", picked.to().date().toString())
                    .put("shiftId", picked.to().shiftId());
        }
        message.ifPresent(text -> edit.put("message", text.strip()));
        shown.set("edit", edit);
        String verb = kind == SwapKind.SWAP ? "님에게 근무를 바꾸자고 해요" : "님에게 근무를 넘겨요";
        return desk.offer(
                context, KIND, payload, shown.path("from").asText() + " · " + pickable.get(one.userId()) + verb);
    }

    /**
     * 맞바꿀 상대 근무가 그날 없다 — 막고 끝내지 않고 길을 알린다(실측 10-31: "내 10일 근무 하은이랑 바꿔 놔"에 하은은 그날 쉬는데 "바꿀 근무가
     * 없어요"로 끝났다). 상대가 내 근무를 맡을 수 있으면 근무 바꾸기의 넘기기({@code GIVE})를, 상대가 다른 날 일하면 그날들을 알린다. 넘기기는 사람이
     * 원할 때만이다 — 맞바꾸기와 뜻이 달라(내 근무가 하나 준다) 바로 카드를 만들지 않는다.
     */
    private ToolOutput noShiftToSwap(
            UUID me,
            Roster roster,
            LocalDate date,
            RosterAssignment from,
            LocalDate day,
            String name,
            UUID other,
            List<SwapCandidate> theirOtherDays) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", "NO_SHIFT_TO_SWAP");
        boolean canGive;
        try {
            canGive = requests.candidates(me, roster.id(), date, from.shiftId(), SwapKind.GIVE).candidates().stream()
                    .anyMatch(candidate -> candidate.userId().equals(other) && candidate.selectable());
        } catch (DomainException refused) {
            canGive = false;
        }
        String message = name + "님은 " + RosterDesk.dayLabel(day) + "에 근무가 없어 맞바꿀 수 없어요.";
        if (canGive) {
            message += " 대신 근무 바꾸기의 넘기기로 " + name + "님에게 이 근무를 넘겨 달라고 보낼 수 있어요.";
            notes.put(
                    "instead",
                    "offer GIVE: if the user wants it, propose_roster_swap with kind GIVE, the same date and name");
        }
        List<String> otherDays = theirOtherDays.stream()
                .filter(candidate -> candidate.to() != null && candidate.selectable())
                .map(candidate -> RosterDesk.dayLabel(candidate.to().date()) + " "
                        + RosterDesk.cellLabel(roster.rules(), candidate.to()))
                .distinct()
                .limit(RosterDesk.MAX_CHOICES)
                .toList();
        if (!otherDays.isEmpty()) {
            notes.put("their_shifts_to_swap_with", otherDays);
        }
        notes.put("message", message);
        return new ToolOutput(List.of(), notes);
    }

    /** 모임장은 근무 바꾸기 요청을 보내지 않는다 — 자기 칸도 칸 바꾸기로. */
    static final String OWNER_EDITS = "ROSTER_SWAP_OWNER_EDITS";

    /**
     * 모임장이 자기 근무를 바꾸려 할 때 — 요청 대신 같은 바꿈의 칸 바꾸기를 바로 부를 값을 돌려준다(실측 10-31: 막힘 문장만 받은 모델이 멈췄다). 맞교환은
     * 내 칸과 상대 칸을 바꾸기(SWAP), 넘기기는 상대를 내 자리에 넣기(ASSIGN), 대신할 사람 찾기는 쉬게 하기(DAY_OFF — 카드가 넣을 사람을 보인다). 이름은 내
     * 닉네임과 사람이 한 말 그대로다.
     */
    private ToolOutput ownerEdits(ToolContext context, ToolInput input, SwapKind kind, LocalDate date) {
        UUID me = context.principal().userId();
        String myName = desk.memberNames(List.of(me)).getOrDefault(me, "");
        Optional<String> other = input.text("name").filter(text -> !text.isBlank());
        Optional<String> shift = input.text("shift").filter(text -> !text.isBlank());
        Map<String, Object> arguments = new LinkedHashMap<>();
        switch (kind) {
            case SWAP -> {
                arguments.put("edit", "SWAP");
                arguments.put("name", myName);
                other.ifPresent(name -> arguments.put("other", name));
                arguments.put("date", date.toString());
                input.text("other_date")
                        .filter(text -> !text.isBlank())
                        .ifPresent(day -> arguments.put("other_date", day));
                shift.ifPresent(name -> arguments.put("from_shift", name));
            }
            case GIVE -> {
                arguments.put("edit", "ASSIGN");
                other.ifPresent(name -> arguments.put("name", name));
                arguments.put("other", myName);
                arguments.put("date", date.toString());
                shift.ifPresent(name -> arguments.put("shift", name));
            }
            case OPEN_CALL -> {
                arguments.put("edit", "DAY_OFF");
                arguments.put("name", myName);
                arguments.put("date", date.toString());
            }
        }
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", OWNER_EDITS);
        notes.put("call_next", "propose_roster_cells");
        notes.put("arguments", arguments);
        return new ToolOutput(List.of(), notes);
    }

    /** 고를 수 없는 까닭 — 앱의 후보 회색 줄과 같은 말. */
    private static String whyNot(SwapCandidate candidate) {
        return switch (candidate.reason()) {
            case POSITION_NOT_ALLOWED -> "맡을 수 없는 포지션이에요.";
            case UNAVAILABLE -> "그날 안 되는 멤버예요.";
            case BREAKS_CONDITIONS -> "바꾸면 근무 조건을 어겨요.";
            case SHIFT_BUSY -> "이미 맞바꾸는 중인 근무예요.";
        };
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster=" + payload.path("roster").asText() + ";date="
                + payload.path("date").asText() + ";shift="
                + payload.path("shiftId").asText());
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        RosterSwap swap = requests.request(
                userId,
                UUID.fromString(payload.path("roster").asText()),
                new RequestRosterSwap.NewSwap(
                        SwapKind.valueOf(payload.path("kind").asText()),
                        LocalDate.parse(payload.path("date").asText()),
                        payload.path("shiftId").asText(),
                        payload.hasNonNull("targetUserId")
                                ? UUID.fromString(payload.path("targetUserId").asText())
                                : null,
                        payload.hasNonNull("toDate")
                                ? LocalDate.parse(payload.path("toDate").asText())
                                : null,
                        payload.hasNonNull("toShiftId")
                                ? payload.path("toShiftId").asText()
                                : null,
                        payload.hasNonNull("message") ? payload.path("message").asText() : null));
        return Optional.of(desk.json()
                .createObjectNode()
                .put("swapId", swap.id().toString())
                .put("status", swap.status().name()));
    }
}

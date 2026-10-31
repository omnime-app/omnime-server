package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.ActionCards;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.shift.ShiftDesk.MyShift;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.InvalidShiftOvertimeException;
import com.jaeychoi.omnime.domain.schedule.overtime.RecordShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimePlanChangedException;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 말로 연장 남기기(연장 기획 5절, 2026-11-01 사용자 추가) — 근무에 연장을 붙이는 길은 앱의 연장 입력 창과 같은 {@link RecordShiftOvertime}이다
 * (개인 근무는 주인, 모임 근무는 배정된 본인만 — 그 유스케이스가 막는다).
 *
 * <p>두 가지 말을 받는다. <b>어느 근무인지·몇 분인지는 이 코드가 센다</b> — 모델은 시각을 빼지 않는다.
 *
 * <ul>
 *   <li><b>길이를 말함</b> — "오늘 2시간 연장했어", "어제 1시간 40분 더 했어". 그날(근무 날) 시작한 내 근무에 그 길이를 남긴다.
 *   <li><b>끝난 때를 말함</b> — "오늘 근무 끝", "퇴근", "이제 끝났다"(말한 때 = 서버가 받은 때), "6시 반에 끝났어"(그 시각). 대상은 그때 진행 중인 내
 *       근무, 없으면 그 전 12시간 안에 끝난 가장 최근 근무(자정을 넘는 나이트 포함)다. 연장 = 끝난 때 − 근무 종료 시각(분, 반올림 없음, 근무 종료 후).
 *       1분 미만이면 남기지 않고 까닭을 말한다("근무 종료 시각(15:00) 전이라 연장은 기록하지 않았어요."). 거슬러 찾는 범위가 12시간이라 연장이
 *       상한(12시간)을 넘는 일은 없다 — 그보다 오래전에 끝난 근무는 "찾지 못했어요"다.
 * </ul>
 *
 * <p>그날 근무가 둘 이상이면 고르기 카드("연장을 기록할 근무를 선택해 주세요."), 없으면 "11월 3일 근무를 찾지 못했어요."다. 이미 연장(예정 포함)이
 * 있으면 덮지 않고 늘 카드로 묻는다("연장 예정 2시간 → 2시간 15분으로 변경할까요?") — 누를 때 그 값이 그대로인지 다시 보고 달라졌으면 409
 * {@code SHIFT_OVERTIME_PLAN_CHANGED}다. 새로 남기는 것은 나에게만 닿고 되돌릴 수 있어 자동 모드이고 확신이 하한을 넘으면 바로 남기고
 * [되돌리기]가 붙는다({@link AutoApply}).
 */
public final class ProposeShiftOvertimeTool implements AgentTool, ActionHandler {
    public static final String KIND = "shift_overtime";

    /** 끝난 때를 말했을 때 거슬러 찾는 범위 — 그 전 12시간 안에 끝난 근무. */
    static final Duration LOOKBACK = Duration.ofHours(12);

    static final String CHOOSE_QUESTION = "연장을 기록할 근무를 선택해 주세요.";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_shift_overtime",
            "Record overtime (연장) on one of the user's own shifts, personal or group. Pass length when the user said how"
                    + " long (2시간, 1시간 40분); pass nothing about time when they only said the shift is over now (근무"
                    + " 끝, 퇴근); pass ended_at when they said the clock time it ended. The server finds the shift and"
                    + " counts the minutes. Recorded at once or a card, by the user's settings.",
            List.of(
                    ToolParam.optionalText(
                            "day", "the shift's day: TODAY, YESTERDAY or YYYY-MM-DD; leave out for today"),
                    ToolParam.optionalText("length", "overtime length in the user's words: 2시간, 1시간 40분, 45분"),
                    ToolParam.optionalText(
                            "ended_at", "HH:MM 24h, only when the user said when work ended (6시 반 -> 18:30)"),
                    ToolParam.optionalText("side", "BEFORE only when they came in early (일찍 출근); else leave out"),
                    ToolParam.optionalRef("shift", AssistantKinds.SCHEDULE, "the shift, only if a tool gave its ref"),
                    ToolParam.optionalText(
                            "which", "the shift or group the user named (데이, N, 카페팀) when they have two that day"),
                    ToolParam.optionalText("note", "a note only if the user said what the overtime was for"),
                    AutoApply.CONFIDENCE),
            "연장 기록하는 중");

    private final ShiftDesk desk;
    private final RecordShiftOvertime record;
    private final ShiftOvertimes overtimes;
    private final AutoApply autoApply;
    private final Clock clock;

    public ProposeShiftOvertimeTool(
            ShiftDesk desk, RecordShiftOvertime record, ShiftOvertimes overtimes, AutoApply autoApply, Clock clock) {
        this.desk = desk;
        this.record = record;
        this.overtimes = overtimes;
        this.autoApply = autoApply;
        this.clock = clock;
    }

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    // 남의 글을 내지 않는다 — 내 근무 종류의 이름, 모임장이 정한 틀(모임·근무 이름, 2026-10-31 사용자 결정)과 시각뿐이다.

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        RosterDesk roster = desk.roster();
        ZoneId zone = roster.zoneOf(context);
        Instant said = receivedAt(context);
        LocalDate today = LocalDate.ofInstant(said, zone);
        Optional<LocalDate> day =
                input.text("day").filter(text -> !text.isBlank()).map(text -> dayOf(text, today));
        Optional<Integer> length =
                input.text("length").filter(text -> !text.isBlank()).map(ShiftWords::minutesOf);
        Optional<LocalTime> endedAt = ShiftWords.timeOf(input.text("ended_at"));
        ShiftOvertime.Side side = sideOf(input.text("side"));
        Optional<String> note =
                input.text("note").filter(text -> !text.isBlank()).map(String::strip);

        MyShift target;
        int minutes;
        if (length.isPresent()) {
            minutes = length.get();
            if (minutes < ShiftOvertime.MIN_MINUTES || minutes > ShiftOvertime.MAX_MINUTES) {
                return RosterDesk.refusal("OVERTIME_OUT_OF_RANGE", "연장은 1분부터 12시간까지 기록할 수 있어요.");
            }
            LocalDate on = day.orElse(today);
            List<MyShift> found = narrowed(desk.shiftsOn(me, on, zone), input);
            if (found.isEmpty()) {
                return RosterDesk.refusal("NO_SHIFT_ON_THAT_DAY", dayWords(on, today) + " 근무를 찾지 못했어요.");
            }
            if (found.size() > 1) {
                return choose(
                        context,
                        found,
                        shift -> RosterDesk.dayLabel(on) + " " + shift.label() + " 근무에 연장 " + ShiftWords.length(minutes)
                                + " 기록해 주세요");
            }
            target = found.getFirst();
        } else {
            if (side == ShiftOvertime.Side.BEFORE) {
                throw ToolRejectedException.invalidInput("an early start needs length");
            }
            Instant at = endedAt.map(time -> endedInstant(time, day, today, zone, said))
                    .orElse(said);
            List<MyShift> near = narrowed(desk.shiftsBetween(me, at.minus(LOOKBACK), at.plusSeconds(60)), input);
            List<MyShift> running = near.stream()
                    .filter(shift -> !shift.start().isAfter(at) && shift.end().isAfter(at))
                    .toList();
            List<MyShift> found = running;
            if (found.isEmpty()) {
                Optional<Instant> latest = near.stream()
                        .map(MyShift::end)
                        .filter(end -> !end.isAfter(at) && end.isAfter(at.minus(LOOKBACK)))
                        .max(Comparator.naturalOrder());
                found = latest.map(end -> near.stream()
                                .filter(shift -> shift.end().equals(end))
                                .toList())
                        .orElse(List.of());
            }
            if (found.isEmpty()) {
                return RosterDesk.refusal(
                        "NO_SHIFT_ON_THAT_DAY",
                        dayWords(day.orElse(LocalDate.ofInstant(at, zone)), today) + " 근무를 찾지 못했어요.");
            }
            String endedClock = ShiftWords.clock(at, zone);
            if (found.size() > 1) {
                return choose(context, found, shift -> shift.label() + " 근무가 " + endedClock + "에 끝났어요");
            }
            target = found.getFirst();
            long diff = Duration.between(target.end(), at).toMinutes();
            String endClock = ShiftWords.clock(target.end(), target.zone());
            if (Duration.between(target.end(), at).isNegative() || diff < 1) {
                return RosterDesk.refusal("BEFORE_SHIFT_END", "근무 종료 시각(" + endClock + ") 전이라 연장은 기록하지 않았어요.");
            }
            // 거슬러 찾는 범위가 12시간이라 연장 상한(12시간)을 넘는 일은 없다.
            minutes = (int) Math.min(diff, ShiftOvertime.MAX_MINUTES);
        }

        Optional<ShiftOvertime> before = overtimes.find(target.id(), me);
        if (before.isPresent()
                && before.get().minutes() == minutes
                && before.get().side() == side) {
            return RosterDesk.refusal("ALREADY_RECORDED", "이미 연장 " + ShiftWords.length(minutes) + "을 기록했어요.");
        }
        ObjectNode payload = roster.json().createObjectNode();
        payload.put("schedule", target.id().toString());
        payload.put("minutes", minutes);
        payload.put("side", side.name());
        note.ifPresent(text -> payload.put("note", text));
        before.ifPresent(found -> payload.putObject("before")
                .put("minutes", found.minutes())
                .put("side", found.side().name()));
        boolean planned = before.isPresent()
                && overtimes
                        .recordedAt(target.id(), me)
                        .map(recorded -> recorded.isBefore(target.end()))
                        .orElse(false);
        ObjectNode shown = shownOf(payload, target, minutes, side, note, before, planned);

        String what =
                RosterDesk.dayLabel(target.date()) + " " + target.label() + " 근무에 연장 " + ShiftWords.length(minutes);
        if (before.isPresent()) {
            String summary = (planned ? "연장 예정 " : "연장 ")
                    + ShiftWords.length(before.get().minutes()) + " → " + ShiftWords.length(minutes) + "으로 변경할까요?";
            shown.put("question", summary);
            return withNotes(ActionCards.offer(roster.actions(), context, KIND, payload, summary), target, shown);
        }
        return withNotes(
                autoApply.offer(
                        roster.actions(),
                        context,
                        KIND,
                        payload,
                        what + "을 기록해요",
                        what + "을 기록했어요",
                        AutoApply.confidenceOf(input)),
                target,
                shown);
    }

    // ---- 카드 ----

    @Override
    public String kind() {
        return KIND;
    }

    /**
     * 누른 사람으로 앱의 연장 입력 창과 같은 저장을 부른다. 확인 본문의 {@code minutes}·{@code side}·{@code note}는 카드에서 고친 값이다. 카드를 만든 뒤 그 근무의 연장이 바뀌었으면(이미 있던 것을 바꾸는 카드는 본 값과
     * 다르면, 새로 남기는 카드는 그사이 누가 남겼으면) 덮지 않고 409다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        JsonNode minutesNode = input.hasNonNull("minutes") ? input.path("minutes") : payload.path("minutes");
        if (minutesNode.isMissingNode() || minutesNode.isNull()) {
            throw new InvalidShiftOvertimeException("overtime minutes are required");
        }
        ShiftOvertime.Side side = ShiftOvertime.Side.valueOf(
                input.hasNonNull("side")
                        ? input.path("side").asText()
                        : payload.path("side").asText("AFTER"));
        String note = input.has("note")
                ? input.path("note").asText(null)
                : payload.hasNonNull("note") ? payload.path("note").asText() : null;
        Optional<ShiftOvertime> now = record.mine(userId, scheduleId);
        JsonNode before = payload.path("before");
        if (before.isObject()) {
            boolean same = now.isPresent()
                    && now.get().minutes() == before.path("minutes").asInt()
                    && now.get().side().name().equals(before.path("side").asText());
            if (!same) {
                throw new ShiftOvertimePlanChangedException(scheduleId);
            }
        } else if (now.isPresent()) {
            throw new ShiftOvertimePlanChangedException(scheduleId);
        }
        ShiftOvertime saved = record.record(userId, scheduleId, new ShiftOvertime(minutesNode.asInt(), side, note));
        return Optional.of(resultOf(scheduleId, saved));
    }

    /** 바로 남기는 것은 연장이 없던 근무뿐이다 — 되돌리면 다시 없음이다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        if (payload.path("before").isObject()) {
            return Optional.empty();
        }
        return Optional.of(desk.roster().json().createObjectNode());
    }

    /** 지금 연장이 Omni가 남긴 그대로일 때만 지운다 — 그사이 앱에서 고쳤으면 되돌리지 않는다. */
    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        JsonNode written = result.orElseThrow(() -> new ActionNoLongerReversibleException("nothing was written"));
        Optional<ShiftOvertime> now = record.mine(userId, scheduleId);
        if (now.isEmpty() || !resultOf(scheduleId, now.get()).equals(written)) {
            throw new ActionNoLongerReversibleException("the overtime was changed since");
        }
        record.clear(userId, scheduleId);
    }

    // ---- 찾기 ----

    /** 서버가 이 말을 받은 때 — 이 턴을 낳은 요청(작업)의 id가 만든 때를 든다. 모르면 지금. */
    Instant receivedAt(ToolContext context) {
        Instant now = clock.instant();
        return context.requestId()
                .filter(id -> id.version() == 7)
                .map(UuidV7::timestampOf)
                .filter(at -> !at.isAfter(now) && at.isAfter(now.minus(Duration.ofHours(1))))
                .orElse(now);
    }

    /** "6시 반에 끝났어" — 그날(말하지 않았으면 오늘)의 그 시각. 날을 말하지 않았는데 아직 오지 않은 시각이면 어제의 그 시각이다(새벽에 "11시에 끝났어"). */
    static Instant endedInstant(LocalTime time, Optional<LocalDate> day, LocalDate today, ZoneId zone, Instant said) {
        Instant at = day.orElse(today).atTime(time).atZone(zone).toInstant();
        if (day.isEmpty() && at.isAfter(said)) {
            at = today.minusDays(1).atTime(time).atZone(zone).toInstant();
        }
        return at;
    }

    /** 말한 근무(참조·이름·약칭·모임 이름)로 좁힌다. 좁혀 아무것도 남지 않으면 그대로 둔다 — 고르기 카드가 묻는다. */
    private static List<MyShift> narrowed(List<MyShift> found, ToolInput input) {
        Optional<UUID> ref = input.optionalRef("shift");
        if (ref.isPresent()) {
            List<MyShift> picked =
                    found.stream().filter(shift -> shift.id().equals(ref.get())).toList();
            if (!picked.isEmpty()) {
                return picked;
            }
        }
        Optional<String> which = input.text("which")
                .map(text -> text.replaceAll("[‘’'\"“”]", "").strip().toLowerCase(Locale.ROOT))
                .filter(text -> !text.isBlank());
        if (which.isEmpty() || found.size() < 2) {
            return found;
        }
        List<MyShift> picked =
                found.stream().filter(shift -> matches(shift, which.get())).toList();
        return picked.isEmpty() ? found : picked;
    }

    private static boolean matches(MyShift shift, String which) {
        for (String word : which.split("\\s+")) {
            String token = word.toLowerCase(Locale.ROOT);
            if (token.equals(shift.code().toLowerCase(Locale.ROOT))
                    || token.equals(shift.name().toLowerCase(Locale.ROOT))
                    || token.equals(shift.group().toLowerCase(Locale.ROOT).replaceAll("\\s+", ""))) {
                return true;
            }
        }
        String joined = which.replaceAll("\\s+", "");
        return joined.contains(shift.group().toLowerCase(Locale.ROOT).replaceAll("\\s+", ""))
                && joined.contains(shift.name().toLowerCase(Locale.ROOT));
    }

    private ToolOutput choose(
            ToolContext context, List<MyShift> found, java.util.function.Function<MyShift, String> reply) {
        List<RosterDesk.Choice> choices = found.stream()
                .limit(RosterDesk.MAX_CHOICES)
                .map(shift -> new RosterDesk.Choice(shift.label() + " · " + shift.hours(), reply.apply(shift)))
                .toList();
        return desk.roster().choose(context, CHOOSE_QUESTION, choices);
    }

    static LocalDate dayOf(String said, LocalDate today) {
        String text = said.strip().toUpperCase(Locale.ROOT);
        return switch (text) {
            case "TODAY" -> today;
            case "YESTERDAY" -> today.minusDays(1);
            default -> RosterDesk.dateOf(said);
        };
    }

    /** "오늘" · "어제" · "11월 3일". */
    private static String dayWords(LocalDate day, LocalDate today) {
        if (day.equals(today)) {
            return "오늘";
        }
        if (day.equals(today.minusDays(1))) {
            return "어제";
        }
        return day.getMonthValue() + "월 " + day.getDayOfMonth() + "일";
    }

    private static ShiftOvertime.Side sideOf(Optional<String> said) {
        if (said.isEmpty() || said.get().isBlank()) {
            return ShiftOvertime.Side.AFTER;
        }
        try {
            return ShiftOvertime.Side.valueOf(said.get().strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw ToolRejectedException.invalidInput("side is BEFORE or AFTER");
        }
    }

    // ---- 모양 ----

    private ObjectNode shownOf(
            ObjectNode payload,
            MyShift target,
            int minutes,
            ShiftOvertime.Side side,
            Optional<String> note,
            Optional<ShiftOvertime> before,
            boolean planned) {
        ObjectNode shown = payload.putObject("shown");
        shown.put("scheduleId", target.id().toString());
        shown.put("date", target.date().toString());
        shown.put("kind", target.team() ? "TEAM" : "PERSONAL");
        if (target.team()) {
            shown.put("teamId", target.teamId().toString());
            shown.put("teamName", target.group());
        } else {
            shown.put("categoryName", target.group());
        }
        shown.put("shiftName", target.name());
        shown.put("shiftCode", target.code());
        shown.put("start", ShiftWords.clock(target.start(), target.zone()));
        shown.put("end", ShiftWords.clock(target.end(), target.zone()));
        shown.put("minutes", minutes);
        shown.put("label", "연장 " + ShiftWords.length(minutes));
        shown.put("side", side.name());
        note.ifPresent(text -> shown.put("note", text));
        if (before.isPresent()) {
            shown.putObject("before")
                    .put("minutes", before.get().minutes())
                    .put("side", before.get().side().name())
                    .put("planned", planned)
                    .put(
                            "label",
                            (planned ? "연장 예정 " : "연장 ")
                                    + ShiftWords.length(before.get().minutes()));
        } else {
            shown.putNull("before");
        }
        ObjectNode open =
                desk.screen("schedule_detail").put("scheduleId", target.id().toString());
        ObjectNode edit =
                desk.screen("shift_overtime").put("scheduleId", target.id().toString());
        ObjectNode prefill = edit.putObject("prefill");
        prefill.put("minutes", minutes).put("side", side.name());
        note.ifPresent(text -> prefill.put("note", text));
        shown.set("open", open);
        shown.set("edit", edit);
        return shown;
    }

    private static ToolOutput withNotes(ToolOutput card, MyShift target, ObjectNode shown) {
        java.util.Map<String, Object> notes = new java.util.LinkedHashMap<>(card.notes());
        notes.put("shift", RosterDesk.dayLabel(target.date()) + " " + target.label() + " " + target.hours());
        if (shown.hasNonNull("label")) {
            notes.put("overtime", shown.path("label").asText());
        }
        if (shown.path("before").isObject()) {
            notes.put("asks", shown.path("question").asText(""));
        }
        return new ToolOutput(card.entities(), notes);
    }

    private ObjectNode resultOf(UUID scheduleId, ShiftOvertime saved) {
        ObjectNode result = desk.roster().json().createObjectNode();
        result.put("scheduleId", scheduleId.toString());
        result.put("minutes", saved.minutes());
        result.put("side", saved.side().name());
        result.put("label", "연장 " + ShiftWords.length(saved.minutes()));
        return result;
    }
}

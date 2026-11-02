package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.ActionCards;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.app.api.config.assistant.AutoApply;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolItem;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.shift.CreateShiftSchedules;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchResult;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategoryRequiredException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDay;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDayKey;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftDays;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftScheduleBatch;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeNotFoundException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRef;
import com.jaeychoi.omnime.domain.schedule.shift.SkippedShift;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.support.common.ShiftClock;

/**
 * 말로 개인 근무 넣기(개인 근무 서버 설계 8-2·8-3, 10-31 정정: 근무 에이전트가 든다) — "11월 근무 넣어 줘 D D N N…", "다음 주 데이 월수금",
 * 근무표 사진의 내 근무. 한 번 부르면 <b>근무 종류 하나에 카드 한 장</b>이고 관문의 카드 상한에서 1로 센다. 누르면 앱의 근무 넣기와 같은
 * {@link CreateShiftSchedules}를 누른 사람으로 부른다 — 그때 날 수 상한·내 종류·시간대·같은 날 같은 시간대를 다시 센다.
 *
 * <p><b>정해진 규칙은 코드가 한다.</b>
 *
 * <ul>
 *   <li>종류: 근무 종류가 없으면 {@code NO_SHIFT_CATEGORY}, 둘 이상인데 집지 않았으면 고르기 카드("어느 근무 종류에 넣을까요?"), 시간대가 없으면
 *       {@code NO_SHIFT_TYPES}(모델은 사람이 말한 시각으로 {@code propose_shift_types} 카드를 낼 수 있다).
 *   <li>시간대 찾기: 약칭이 같은 것(대소문자 무시)을 먼저, 없으면 이름이 같은 것. 비슷한 말을 짐작하지 않는다 — 못 찾은 항목만
 *       {@code UNKNOWN_SHIFT}로 빼고 카드는 늘 확인을 기다린다(표를 다 읽지 못했다는 뜻이라서).
 *   <li>쉬는 날({@link ShiftWords#REST})은 근무를 만들지 않는다.
 *   <li>같은 날 같은 시간대: 요청 안에서 두 번이거나 이미 있으면 빼고 카드에 "이미 있는 근무 N개는 제외했어요"를 싣는다. 남은 것이 없으면 카드를
 *       만들지 않는다({@code ALL_EXIST}).
 *   <li>상한: 날짜·시작 차례로 앞에서부터 {@link ShiftBatchLimit}(62)개만 담고 남으면 {@code more}·{@code left_out}·{@code made_until}.
 * </ul>
 *
 * <p><b>바로 넣는 것</b>은 나에게만 닿고 되돌릴 수 있는 일이라 자동 모드이고 확신이 사람의 최소 신뢰도 이상일 때다(8-4, 판정은 새 일정 제안과
 * 같은 값). 늘 카드인 때: 못 찾은 시간대가 있다, 사진에서 읽었다(표에서 내 줄을 고른 것은 모델의 짐작), 근무 종류가 둘 이상인데 사람이 이름을 말하지
 * 않았다, 남의 글을 읽은 턴이다({@link AutoApply}). 되돌리기는 이 카드가 만든 일정만 지움 표시한다.
 *
 * <p>[수정하기]({@code shown.edit})는 앱의 근무 넣기(월간)를 이 값으로 연다. 거기서 저장하면 앱의 근무 넣기 끝점으로 넣고 카드를
 * {@code done-in-app}으로 닫거나, 고친 날을 확인 본문({@code {"days":[…]}})에 실어 이 카드로 넣는다 — 어느 쪽이든 서버가 같은 규칙으로 다시 센다.
 */
public final class ProposeShiftsTool implements AgentTool, ActionHandler {
    public static final String KIND = "shift_plan";

    static final String NO_SHIFT_TYPES = "NO_SHIFT_TYPES";
    static final String UNKNOWN_SHIFT = "UNKNOWN_SHIFT";
    static final String SHIFT_TYPE_GONE = "SHIFT_TYPE_GONE";
    static final String ALL_EXIST = "ALL_EXIST";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_shifts",
            "Put the user's own shifts on their calendar in one personal shift category: one item per working day, all"
                    + " in this one call (a month is one call). Shift is the code or name from list_shift_types; leave"
                    + " rest days out. Added at once or waits on a card, by the user's settings.",
            List.of(
                    ToolParam.optionalRef(
                                    "category",
                                    AssistantKinds.SHIFT_CATEGORY,
                                    "the shift category from list_shift_types; leave out if the user has one")
                            .narrowing(),
                    ToolParam.optionalText("title", "a title only if the user said one; else the category name"),
                    ToolParam.objects(
                            "items",
                            "the working days",
                            List.of(
                                    ToolParam.text("date", "YYYY-MM-DD"),
                                    ToolParam.text("shift", "the shift code or name as written (D, 데이)"))),
                    AutoApply.CONFIDENCE),
            "근무 넣는 중");

    private final ShiftDesk desk;
    private final ShiftDays shiftDays;
    private final CreateShiftSchedules create;
    private final DeleteSchedule delete;
    private final ShiftBatchLimit limit;
    private final AutoApply autoApply;

    public ProposeShiftsTool(
            ShiftDesk desk,
            ShiftDays shiftDays,
            CreateShiftSchedules create,
            DeleteSchedule delete,
            ShiftBatchLimit limit,
            AutoApply autoApply) {
        this.desk = desk;
        this.shiftDays = shiftDays;
        this.create = create;
        this.delete = delete;
        this.limit = limit;
        this.autoApply = autoApply;
    }

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    // 남의 글을 내지 않는다 — 내 근무 종류와 내가 지은 시간대 이름뿐이다.

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        RosterDesk roster = desk.roster();
        List<ShiftCategory> categories = desk.categories(me);
        if (categories.isEmpty()) {
            return RosterDesk.refusal(ListShiftTypesTool.NO_SHIFT_CATEGORY, "근무 종류를 찾지 못했어요.");
        }
        Optional<UUID> ref = input.optionalRef("category");
        ShiftCategory category;
        if (ref.isPresent()) {
            category = categories.stream()
                    .filter(found -> found.id().equals(ref.get()))
                    .findFirst()
                    .orElseThrow(ToolRejectedException::notFound);
        } else if (categories.size() == 1) {
            category = categories.getFirst();
        } else {
            List<RosterDesk.Choice> choices = categories.stream()
                    .limit(RosterDesk.MAX_CHOICES)
                    .map(found ->
                            new RosterDesk.Choice(found.name(), RosterDesk.quoted(found.name()) + " 근무 종류에 넣어 주세요"))
                    .toList();
            return roster.choose(context, "어느 근무 종류에 넣을까요?", choices);
        }
        if (category.types().isEmpty()) {
            return RosterDesk.refusal(
                    NO_SHIFT_TYPES, RosterDesk.quoted(category.name()) + "에 근무 시간대가 없어요. 근무 시간대를 먼저 추가해 주세요.");
        }

        List<Map<String, Object>> skipped = new ArrayList<>();
        List<Planned> planned = new ArrayList<>();
        Set<ShiftDayKey> seen = new HashSet<>();
        int repeated = 0;
        Set<String> unknown = new LinkedHashSet<>();
        for (ToolItem item : input.items("items")) {
            if (item.input().isEmpty()) {
                skipped.add(skip(item.position(), null, null, "INVALID_INPUT", item.problem()));
                continue;
            }
            ToolInput fields = item.input().get();
            String said = fields.text("shift").orElse("").strip();
            if (said.isEmpty() || ShiftWords.rest(said)) {
                continue;
            }
            LocalDate date;
            try {
                date = LocalDate.parse(fields.text("date").orElse("").strip());
            } catch (DateTimeException invalid) {
                skipped.add(skip(item.position(), null, said, "INVALID_DATE", "dates are YYYY-MM-DD"));
                continue;
            }
            Optional<ShiftTypeRef> type = typeOf(category, said);
            if (type.isEmpty()) {
                unknown.add(said);
                skipped.add(skip(item.position(), date, said, UNKNOWN_SHIFT, ""));
                continue;
            }
            if (!seen.add(new ShiftDayKey(type.get().id(), date))) {
                repeated++;
                continue;
            }
            planned.add(new Planned(date, type.get()));
        }
        Set<ShiftDayKey> taken = planned.isEmpty() ? Set.of() : taken(planned);
        int existing = repeated;
        List<Planned> fresh = new ArrayList<>();
        for (Planned day : planned) {
            if (taken.contains(new ShiftDayKey(day.type().id(), day.date()))) {
                existing++;
            } else {
                fresh.add(day);
            }
        }
        fresh.sort(Comparator.comparing(Planned::date)
                .thenComparing(day -> day.type().start()));

        if (fresh.isEmpty()) {
            Map<String, Object> notes = new LinkedHashMap<>();
            if (existing > 0 && unknown.isEmpty()) {
                notes.put("not_proposed", ALL_EXIST);
                notes.put("message", "이미 있는 근무예요.");
            } else if (!unknown.isEmpty()) {
                notes.put("not_proposed", UNKNOWN_SHIFT);
                notes.put("message", unknownMessage(category, unknown));
            } else {
                notes.put("not_proposed", "NO_WORKING_DAYS");
                notes.put("message", "넣을 근무를 찾지 못했어요.");
            }
            if (!skipped.isEmpty()) {
                notes.put("skipped", skipped);
            }
            return new ToolOutput(List.of(), notes);
        }

        int max = limit.maxDaysPerBatch();
        List<Planned> kept = fresh.size() > max ? fresh.subList(0, max) : fresh;
        int leftOut = fresh.size() - kept.size();
        ZoneId zone = roster.zoneOf(context);
        ObjectNode payload = payloadOf(category, input.text("title"), zone, kept);
        ObjectNode shown = shownOf(payload, category, kept, existing, unknown, leftOut);
        String head = RosterDesk.quoted(category.name()) + "에 근무 " + kept.size() + "개를 추가";

        boolean alwaysCard = !unknown.isEmpty()
                || !context.allImages().isEmpty()
                || (categories.size() > 1 && !ShiftDesk.named(context.turnText(), category.name()));
        ToolOutput card = alwaysCard
                ? ActionCards.offer(roster.actions(), context, KIND, payload, head + "해요")
                : autoApply.offer(
                        roster.actions(),
                        context,
                        KIND,
                        payload,
                        head + "해요",
                        head + "했어요",
                        AutoApply.confidenceOf(input));
        Map<String, Object> notes = new LinkedHashMap<>(card.notes());
        notes.put("shifts", kept.size());
        notes.put("summary", shown.path("summary").path("line").asText());
        if (existing > 0) {
            notes.put("already_there", existing);
        }
        if (!unknown.isEmpty()) {
            notes.put("unknown_shifts", List.copyOf(unknown));
            notes.put("message", unknownMessage(category, unknown));
        }
        if (!skipped.isEmpty()) {
            notes.put("skipped", skipped);
        }
        if (leftOut > 0) {
            notes.put("more", true);
            notes.put("left_out", leftOut);
            notes.put("made_until", kept.getLast().date().toString());
        }
        return new ToolOutput(card.entities(), notes);
    }

    // ---- 카드 ----

    @Override
    public String kind() {
        return KIND;
    }

    /**
     * 같은 근무 종류·같은 첫 달의 근무 카드는 서로를 갈음한다 — "아니 3일은 N"으로 고친 카드가 앞 카드를 닫는다. 11월과 12월은 따로 남는다.
     */
    @Override
    public Optional<String> targetOf(JsonNode payload) {
        JsonNode days = payload.path("days");
        String month = days.isEmpty() ? "" : days.get(0).path("date").asText().substring(0, 7);
        return Optional.of("shift_plan:category=" + payload.path("category").asText() + ";month=" + month);
    }

    /**
     * 누른 사람으로 앱의 근무 넣기와 같은 유스케이스를 부른다. 확인 본문에 {@code days}가 있으면 그것이 [수정하기]로 고친 날이다 — 같은 규칙으로 다시
     * 센다(날 수 상한·내 종류·시간대). 그사이 지운 시간대의 날은 {@code SHIFT_TYPE_GONE}, 그사이 넣은 근무는 {@code ALREADY_EXISTS}로 빼고 나머지를
     * 넣는다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID categoryId = UUID.fromString(payload.path("category").asText());
        ShiftCategory category =
                desk.category(userId, categoryId).orElseThrow(() -> new ShiftCategoryRequiredException(categoryId));
        boolean edited = input.has("days") && input.path("days").isArray();
        List<ShiftDay> days = new ArrayList<>();
        for (JsonNode day : edited ? input.path("days") : payload.path("days")) {
            days.add(dayOf(day));
        }
        String title = input.hasNonNull("title")
                ? input.path("title").asText()
                : payload.hasNonNull("title") ? payload.path("title").asText() : null;
        List<ShiftDay> alive = new ArrayList<>();
        List<SkippedShift> gone = new ArrayList<>();
        for (ShiftDay day : days) {
            if (category.type(day.shiftTypeId()).isPresent()) {
                alive.add(day);
            } else {
                gone.add(new SkippedShift(day.date(), day.shiftTypeId(), null, SHIFT_TYPE_GONE));
            }
        }
        ShiftBatchResult result = create.create(
                userId,
                new ShiftScheduleBatch(
                        categoryId, payload.path("timezone").asText(), title, null, null, List.of(), alive));
        ObjectNode done = desk.roster().json().createObjectNode();
        done.put("created", result.created().size());
        ArrayNode ids = done.putArray("createdIds");
        result.created().forEach(schedule -> ids.add(schedule.id().toString()));
        ArrayNode skippedNode = done.putArray("skipped");
        List<SkippedShift> skipped = new ArrayList<>(result.skipped());
        skipped.addAll(gone);
        skipped.forEach(skip -> skippedNode
                .addObject()
                .put("date", skip.date().toString())
                .put("code", skip.code())
                .put("reason", skip.reason()));
        done.put("edited", edited);
        done.put(
                "message",
                resultMessage(result.created().size(), result.skipped().size(), gone.size()));
        return Optional.of(done);
    }

    /** 되돌릴 재료는 실행 결과(만든 일정 id)라 여기서는 빈 표시만 남긴다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        return Optional.of(desk.roster().json().createObjectNode());
    }

    /** 이 카드가 만든 근무만 지움 표시한다(되살릴 수 있다). 그사이 지운 근무는 그대로 둔다. */
    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        for (JsonNode id : result.map(found -> found.path("createdIds"))
                .orElse(desk.roster().json().createArrayNode())) {
            try {
                delete.delete(userId, UUID.fromString(id.asText()), ScheduleDeletedVia.PROPOSAL);
            } catch (ScheduleNotFoundException gone) {
                // 이미 지웠다 — 바라던 상태다.
            }
        }
    }

    // ---- 모양 ----

    private record Planned(LocalDate date, ShiftTypeRef type) {}

    /** 약칭이 같은 것(대소문자 무시), 없으면 이름이 같은 것. 비슷한 말을 짐작하지 않는다. */
    static Optional<ShiftTypeRef> typeOf(ShiftCategory category, String said) {
        String wanted = said.strip();
        Optional<ShiftTypeRef> byCode = category.types().stream()
                .filter(type -> type.code().equalsIgnoreCase(wanted))
                .findFirst();
        if (byCode.isPresent()) {
            return byCode;
        }
        return category.types().stream()
                .filter(type -> type.name().strip().equalsIgnoreCase(wanted))
                .findFirst();
    }

    private Set<ShiftDayKey> taken(List<Planned> days) {
        Set<UUID> typeIds = new LinkedHashSet<>();
        LocalDate from = days.getFirst().date();
        LocalDate to = from;
        for (Planned day : days) {
            typeIds.add(day.type().id());
            from = day.date().isBefore(from) ? day.date() : from;
            to = day.date().isAfter(to) ? day.date() : to;
        }
        return shiftDays.taken(typeIds, from, to);
    }

    private ObjectNode payloadOf(ShiftCategory category, Optional<String> title, ZoneId zone, List<Planned> days) {
        ObjectNode payload = desk.roster().json().createObjectNode();
        payload.put("category", category.id().toString());
        title.filter(text -> !text.isBlank()).ifPresent(text -> payload.put("title", text.strip()));
        payload.put("timezone", zone.getId());
        ArrayNode list = payload.putArray("days");
        days.forEach(day -> list.addObject()
                .put("date", day.date().toString())
                .put("shiftTypeId", day.type().id().toString()));
        return payload;
    }

    /**
     * 카드가 그릴 것 — 근무 종류·기간·날마다의 근무(약칭·이름·시각)·합계, 뺀 것, 앱 화면 입구. 만들 때의 시각·약칭을 함께 적어 카드가 시간대를 다시
     * 읽지 않고 그린다.
     */
    private ObjectNode shownOf(
            ObjectNode payload,
            ShiftCategory category,
            List<Planned> days,
            int existing,
            Set<String> unknown,
            int leftOut) {
        ObjectNode shown = payload.putObject("shown");
        shown.put("categoryId", category.id().toString());
        shown.put("categoryName", category.name());
        shown.put("title", payload.hasNonNull("title") ? payload.path("title").asText() : category.name());
        LocalDate from = days.getFirst().date();
        LocalDate to = days.getLast().date();
        shown.put("from", from.toString());
        shown.put("to", to.toString());
        shown.put("period", RosterDesk.period(from, to));
        ArrayNode list = shown.putArray("days");
        Map<String, Integer> byCode = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Set<LocalDate> workDays = new HashSet<>();
        for (Planned day : days) {
            ShiftTypeRef type = day.type();
            list.addObject()
                    .put("date", day.date().toString())
                    .put("shiftTypeId", type.id().toString())
                    .put("code", type.code())
                    .put("name", type.name())
                    .put("start", type.start().toString())
                    .put("end", type.end().toString())
                    .put("endsNextDay", ShiftClock.endsNextDay(type.start(), type.end()))
                    .put("color", type.color());
            byCode.merge(type.code(), 1, Integer::sum);
            names.putIfAbsent(type.code(), type.name());
            workDays.add(day.date());
        }
        ObjectNode summary = shown.putObject("summary");
        summary.put("total", days.size());
        summary.put("days", workDays.size());
        ObjectNode counts = summary.putObject("byCode");
        byCode.forEach(counts::put);
        StringBuilder line = new StringBuilder("근무 " + days.size() + "회");
        byCode.forEach((code, count) -> line.append(" · ")
                .append(names.get(code))
                .append(' ')
                .append(count)
                .append("회"));
        summary.put("line", line.toString());
        ObjectNode excluded = shown.putObject("excluded");
        excluded.put("existing", existing);
        ArrayNode unknownNode = excluded.putArray("unknownShifts");
        unknown.forEach(unknownNode::add);
        List<String> notices = new ArrayList<>();
        if (existing > 0) {
            notices.add("이미 있는 근무 " + existing + "개는 제외했어요.");
        }
        if (!unknown.isEmpty()) {
            notices.add(unknownMessage(category, unknown));
        }
        if (leftOut > 0) {
            notices.add("근무 " + days.size() + "개를 먼저 담았어요. 근무가 더 있어요.");
        }
        ArrayNode noticeNode = shown.putArray("notices");
        notices.forEach(noticeNode::add);
        if (leftOut > 0) {
            shown.putObject("more").put("leftOut", leftOut).put("madeUntil", to.toString());
        }
        String month = YearMonth.from(from).toString();
        ObjectNode open = desk.screen("shift_batch")
                .put("categoryId", category.id().toString())
                .put("month", month);
        ObjectNode edit = open.deepCopy();
        ObjectNode prefill = edit.putObject("prefill");
        prefill.put("title", shown.path("title").asText());
        ArrayNode prefillDays = prefill.putArray("days");
        days.forEach(day -> prefillDays
                .addObject()
                .put("date", day.date().toString())
                .put("shiftTypeId", day.type().id().toString()));
        shown.set("open", open);
        shown.set("edit", edit);
        return shown;
    }

    private static String unknownMessage(ShiftCategory category, Set<String> unknown) {
        String said = String.join(", ", unknown.stream().map(RosterDesk::quoted).toList());
        return RosterDesk.quoted(category.name()) + "에서 " + said + " 근무 시간대를 찾지 못했어요.";
    }

    static String resultMessage(int created, int existing, int gone) {
        StringBuilder message = new StringBuilder(created > 0 ? "근무 " + created + "개를 추가했어요." : "추가한 근무가 없어요.");
        if (existing > 0) {
            message.append(" 이미 있는 근무 ").append(existing).append("개는 제외했어요.");
        }
        if (gone > 0) {
            message.append(" 삭제된 근무 시간대의 근무 ").append(gone).append("개는 제외했어요.");
        }
        return message.toString();
    }

    private static ShiftDay dayOf(JsonNode day) {
        try {
            LocalDate date = LocalDate.parse(day.path("date").asText());
            UUID type = UUID.fromString(day.path("shiftTypeId").asText());
            LocalTime start =
                    day.hasNonNull("start") ? LocalTime.parse(day.path("start").asText()) : null;
            LocalTime end =
                    day.hasNonNull("end") ? LocalTime.parse(day.path("end").asText()) : null;
            return new ShiftDay(date, type, start, end);
        } catch (DateTimeException | IllegalArgumentException invalid) {
            // 앱이 고쳐 보낸 날의 모양이 틀렸다 — 앱의 근무 넣기와 같은 400으로.
            throw new ShiftTypeNotFoundException(List.of());
        }
    }

    private static Map<String, Object> skip(int position, LocalDate date, String shift, String reason, String detail) {
        Map<String, Object> skip = new LinkedHashMap<>();
        skip.put("item", position);
        if (date != null) {
            skip.put("date", date.toString());
        }
        if (shift != null) {
            skip.put("shift", shift);
        }
        skip.put("reason", reason);
        if (detail != null && !detail.isBlank()) {
            skip.put("detail", detail);
        }
        return skip;
    }
}

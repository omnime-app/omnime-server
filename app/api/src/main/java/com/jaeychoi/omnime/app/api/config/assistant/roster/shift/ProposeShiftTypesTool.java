package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.ActionCards;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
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
import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.domain.category.shift.InvalidShiftTypeException;
import com.jaeychoi.omnime.domain.category.shift.ListCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ReplaceCategoryShiftTypes;
import com.jaeychoi.omnime.domain.category.shift.ShiftTypeDraft;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.support.common.DomainException;
import com.jaeychoi.omnime.support.common.ShiftClock;

/**
 * 근무 시간대 저장 확인 카드(개인 근무 서버 설계 8-2 {@code propose_shift_types}, Q8 ①) — 근무 시간대가 없어 근무를 넣지 못할 때 사람이 말한 시각
 * ("데이 7시부터 3시, 나이트 11시부터 7시")으로 시간대를 저장한다. <b>설정을 바꾸는 일이라 자동 모드여도 늘 카드다.</b>
 *
 * <p>있는 시간대는 그대로 두고 더한다 — 약칭이 같은 것(대소문자 무시)은 그 시간대의 이름·시각·휴게만 바꾼다(id·색은 그대로). 누르면 앱의 근무 시간대
 * 화면과 같은 {@link ReplaceCategoryShiftTypes}를 그때의 목록에 얹어 부른다 — 종류당 최대 6개·약칭 겹침·시각·휴게 규칙은 거기서 다시 본다. 카드를 만들
 * 때도 같은 규칙으로 미리 본다.
 */
public final class ProposeShiftTypesTool implements AgentTool, ActionHandler {
    public static final String KIND = "shift_types";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_shift_types",
            "Save shift types (근무 시간대) in one of the user's shift categories, from hours the user said. Existing ones"
                    + " stay; the same code updates that one. Always waits on a card.",
            List.of(
                    ToolParam.optionalRef(
                                    "category",
                                    AssistantKinds.SHIFT_CATEGORY,
                                    "the shift category from list_shift_types; leave out if the user has one")
                            .narrowing(),
                    ToolParam.objects(
                            "types",
                            "the shift types",
                            List.of(
                                    ToolParam.text("name", "name, up to 20 characters (데이)"),
                                    ToolParam.text("code", "code, up to 3 characters (D)"),
                                    ToolParam.text("start", "HH:MM 24h"),
                                    ToolParam.text("end", "HH:MM 24h; earlier than start ends the next day"),
                                    ToolParam.optionalInteger("break_minutes", "break in minutes, only if said")))),
            "근무 시간대 만드는 중");

    private final ShiftDesk desk;
    private final ListCategoryShiftTypes list;
    private final ReplaceCategoryShiftTypes replace;

    public ProposeShiftTypesTool(ShiftDesk desk, ListCategoryShiftTypes list, ReplaceCategoryShiftTypes replace) {
        this.desk = desk;
        this.list = list;
        this.replace = replace;
    }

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
                            new RosterDesk.Choice(found.name(), RosterDesk.quoted(found.name()) + " 근무 종류에 저장해 주세요"))
                    .toList();
            return roster.choose(context, "어느 근무 종류에 저장할까요?", choices);
        }
        List<ShiftTypeDraft> said = new ArrayList<>();
        for (ToolItem item : input.items("types")) {
            if (item.input().isEmpty()) {
                throw ToolRejectedException.invalidInput("type " + item.position() + ": " + item.problem());
            }
            ToolInput fields = item.input().get();
            said.add(new ShiftTypeDraft(
                    null,
                    fields.requireText("name"),
                    fields.requireText("code"),
                    timeOf(fields.requireText("start")),
                    timeOf(fields.requireText("end")),
                    fields.integer("break_minutes").map(Long::intValue).orElse(0),
                    null,
                    null));
        }
        if (said.isEmpty()) {
            throw ToolRejectedException.invalidInput("types is empty");
        }
        List<ShiftTypeDraft> merged;
        try {
            merged = merged(list.list(me, category.id()), said);
            // 카드를 만들 때도 앱과 같은 규칙으로 미리 본다 — 저장은 누를 때 다시 센다.
            merged.forEach(draft -> CategoryShiftType.of(
                    draft.id(),
                    draft.name(),
                    draft.code(),
                    draft.start(),
                    draft.end(),
                    draft.breakMinutes(),
                    draft.night(),
                    draft.color()));
            if (merged.size() > ReplaceCategoryShiftTypes.MAX_SHIFT_TYPES) {
                return RosterDesk.refusal(
                        "SHIFT_TYPE_LIMIT",
                        "근무 시간대는 최대 " + ReplaceCategoryShiftTypes.MAX_SHIFT_TYPES + "개까지 추가할 수 있어요.");
            }
        } catch (InvalidShiftTypeException invalid) {
            return RosterDesk.refusal("SHIFT_TYPE_INVALID", ShiftTypeSentences.of(invalid));
        } catch (DomainException refused) {
            return RosterDesk.refusal("NOT_ALLOWED", "지금은 할 수 없어요.");
        }

        ObjectNode payload =
                roster.json().createObjectNode().put("category", category.id().toString());
        ArrayNode types = payload.putArray("types");
        said.forEach(draft -> types.add(draftJson(draft)));
        ObjectNode shown = payload.putObject("shown")
                .put("categoryId", category.id().toString())
                .put("categoryName", category.name());
        ArrayNode added = shown.putArray("types");
        said.forEach(draft -> added.add(draftJson(draft)
                .put("updates", category.types().stream().anyMatch(type -> type.code()
                        .equalsIgnoreCase(draft.code())))
                .put("endsNextDay", ShiftClock.endsNextDay(draft.start(), draft.end()))
                .put("label", label(draft))));
        ObjectNode open =
                desk.screen("shift_types").put("categoryId", category.id().toString());
        ObjectNode edit = open.deepCopy();
        ArrayNode prefill = edit.putObject("prefill").putArray("types");
        merged.forEach(draft -> prefill.add(draftJson(draft)));
        shown.set("open", open);
        shown.set("edit", edit);
        String summary = RosterDesk.quoted(category.name()) + "에 근무 시간대 " + said.size() + "개를 저장해요";
        return ActionCards.offer(roster.actions(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("shift_types:category=" + payload.path("category").asText());
    }

    /** 누를 때의 목록에 얹어 앱과 같은 저장을 부른다 — 상한·약칭 겹침·시각 규칙은 유스케이스가 다시 본다. */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID categoryId = UUID.fromString(payload.path("category").asText());
        List<ShiftTypeDraft> said = new ArrayList<>();
        payload.path("types")
                .forEach(type -> said.add(new ShiftTypeDraft(
                        null,
                        type.path("name").asText(),
                        type.path("code").asText(),
                        LocalTime.parse(type.path("start").asText()),
                        LocalTime.parse(type.path("end").asText()),
                        type.path("breakMinutes").asInt(0),
                        null,
                        null)));
        List<CategoryShiftType> saved =
                replace.replace(userId, categoryId, merged(list.list(userId, categoryId), said));
        ObjectNode done = desk.roster().json().createObjectNode();
        ArrayNode types = done.putArray("types");
        saved.forEach(type -> types.addObject()
                .put("id", type.id().toString())
                .put("code", type.code())
                .put("name", type.name()));
        return Optional.of(done);
    }

    /** 있는 시간대(차례 그대로) + 말한 것. 약칭이 같으면 그 줄을 이름·시각·휴게만 바꾼다. */
    static List<ShiftTypeDraft> merged(List<CategoryShiftType> existing, List<ShiftTypeDraft> said) {
        Map<String, ShiftTypeDraft> byCode = new LinkedHashMap<>();
        for (CategoryShiftType type : existing) {
            byCode.put(
                    type.code().toUpperCase(Locale.ROOT),
                    new ShiftTypeDraft(
                            type.id(),
                            type.name(),
                            type.code(),
                            type.start(),
                            type.end(),
                            type.breakMinutes(),
                            type.night(),
                            type.color()));
        }
        for (ShiftTypeDraft draft : said) {
            String key = draft.code().strip().toUpperCase(Locale.ROOT);
            ShiftTypeDraft before = byCode.get(key);
            byCode.put(
                    key,
                    before == null
                            ? draft
                            : new ShiftTypeDraft(
                                    before.id(),
                                    draft.name(),
                                    before.code(),
                                    draft.start(),
                                    draft.end(),
                                    draft.breakMinutes(),
                                    null,
                                    before.color()));
        }
        return new ArrayList<>(byCode.values());
    }

    private ObjectNode draftJson(ShiftTypeDraft draft) {
        ObjectNode node = desk.roster().json().createObjectNode();
        if (draft.id() != null) {
            node.put("id", draft.id().toString());
        }
        node.put("name", draft.name())
                .put("code", draft.code())
                .put("start", draft.start().toString())
                .put("end", draft.end().toString())
                .put("breakMinutes", draft.breakMinutes());
        if (draft.color() != null) {
            node.put("color", draft.color());
        }
        return node;
    }

    /** "데이(D) · 07:00~15:00 · 휴게 시간 1시간". */
    private static String label(ShiftTypeDraft draft) {
        String line = draft.name() + "(" + draft.code() + ") · " + draft.start() + "~" + draft.end();
        return draft.breakMinutes() > 0 ? line + " · 휴게 시간 " + ShiftWords.length(draft.breakMinutes()) : line;
    }

    private static LocalTime timeOf(String said) {
        try {
            return ShiftWords.timeOf(Optional.of(said)).orElseThrow();
        } catch (DateTimeException invalid) {
            throw ToolRejectedException.invalidInput("times are HH:MM");
        }
    }
}

package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.MemberNames;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.ConditionChange;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.DemandDraft;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.RuleDraft;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.ShiftDraft;
import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;

/**
 * 근무 규칙의 말 — 초안을 근무 규칙 덩어리({@link RuleBook})로 만들고, 요약 세 줄·근무 조건 브리핑·앱 폼에 채울 값(JSON)을 짓는다. 형 검사는
 * {@link RuleBook}이 한다 — 여기서는 이름 대신 id·약칭·색을 정하는 것만 한다.
 */
final class RuleWords {

    /** 휴게 기본값(1-a "휴게 1시간"). 근무가 이보다 짧으면 휴게 없이. */
    static final int DEFAULT_BREAK_MINUTES = 60;

    private static final List<String> COLORS = List.of("blue", "orange", "purple", "green", "pink", "teal");

    private RuleWords() {}

    // ---- 초안 → 근무 규칙 ----

    /**
     * 초안을 근무 규칙으로 — 근무 시간대 id는 s1…, 포지션 id는 p1…, 약칭은 야간 N·정오 전 시작 D·그 밖 E(겹치면 숫자를 붙인다), 공휴일은 주말과
     * 같게, 짝 없음. 필요 인원은 채운 칸만 든다.
     *
     * @throws InvalidRuleBookException 형 검사에 걸렸다
     */
    static RuleBook bookOf(RuleDraft draft) {
        List<ShiftType> shifts = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < draft.shifts.size(); i++) {
            ShiftDraft shift = draft.shifts.get(i);
            boolean night = ShiftType.of("probe", shift.name(), "X", shift.start(), shift.end(), 0, null, null)
                    .night();
            String base = night ? "N" : shift.start().isBefore(LocalTime.NOON) ? "D" : "E";
            String code = base;
            for (int n = 2; !codes.add(code); n++) {
                code = base + n;
            }
            shifts.add(ShiftType.of(
                    "s" + (i + 1),
                    shift.name(),
                    code,
                    shift.start(),
                    shift.end(),
                    shift.breakMinutes(),
                    null,
                    COLORS.get(i % COLORS.size())));
        }
        List<Position> positions = new ArrayList<>();
        Set<String> shortNames = new HashSet<>();
        List<String> names = draft.positions == null ? List.of() : draft.positions;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            String shortName = shortNameOf(name, shortNames, i);
            positions.add(new Position("p" + (i + 1), name, shortName));
        }
        List<Demand> demand = new ArrayList<>();
        for (DemandDraft cell : draft.demand) {
            Optional<String> shiftId = shifts.stream()
                    .filter(shift -> shift.name().equals(cell.shift()))
                    .map(ShiftType::id)
                    .findFirst();
            Optional<String> positionId = cell.position() == null
                    ? Optional.empty()
                    : positions.stream()
                            .filter(position -> position.name().equals(cell.position()))
                            .map(Position::id)
                            .findFirst();
            if (shiftId.isEmpty() || (cell.position() != null && positionId.isEmpty())) {
                continue;
            }
            demand.add(new Demand(shiftId.get(), positionId.orElse(null), cell.weekday(), cell.weekend()));
        }
        return RuleBook.of(positions, shifts, demand, HolidayMode.WEEKEND, conditionsOf(draft.conditions), List.of());
    }

    private static String shortNameOf(String name, Set<String> taken, int index) {
        int[] points = name.codePoints().toArray();
        for (int length = 1; length <= Math.min(3, points.length); length++) {
            String candidate = new String(points, 0, length);
            if (taken.add(candidate)) {
                return candidate;
            }
        }
        String fallback = "P" + (index + 1);
        taken.add(fallback);
        return fallback;
    }

    /** 기본 조건(모두 기본값)에 바꾼 것을 얹는다. */
    static List<Condition> conditionsOf(List<ConditionChange> changes) {
        Map<ConditionType, Condition> all = new LinkedHashMap<>();
        ConditionType.defaults().forEach(condition -> all.put(condition.type(), condition));
        for (ConditionChange change : changes) {
            if (!change.on()) {
                all.remove(change.type());
                continue;
            }
            Condition base = ConditionType.defaults().stream()
                    .filter(condition -> condition.type() == change.type())
                    .findFirst()
                    .orElseThrow();
            all.put(
                    change.type(),
                    new Condition(
                            change.type(),
                            change.value() != null ? change.value() : base.value(),
                            change.hard() != null ? change.hard() : base.hard()));
        }
        return List.copyOf(all.values());
    }

    // ---- 이름 맞추기 ----

    /** 초안의 근무 시간대 중 말한 것 — 이름이 같으면 그것, 없으면 그 말을 품은 것이 하나일 때. */
    static Optional<String> shiftNamed(RuleDraft draft, String said) {
        return named(draft.shifts.stream().map(ShiftDraft::name).toList(), said);
    }

    static Optional<String> positionNamed(List<String> names, String said) {
        return named(names, said);
    }

    private static Optional<String> named(List<String> names, String said) {
        String wanted = MemberNames.normalized(said);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        List<String> same = names.stream()
                .filter(name -> MemberNames.normalized(name).equals(wanted))
                .toList();
        if (!same.isEmpty()) {
            return Optional.of(same.getFirst());
        }
        List<String> containing = names.stream()
                .filter(name -> MemberNames.normalized(name).contains(wanted))
                .toList();
        return containing.size() == 1 ? Optional.of(containing.getFirst()) : Optional.empty();
    }

    /** 근무 규칙의 근무 시간대 중 말한 것(이름·약칭). */
    static Optional<ShiftType> shiftIn(RuleBook book, String said) {
        String wanted = MemberNames.normalized(said);
        List<ShiftType> found = book.shifts().stream()
                .filter(shift -> MemberNames.normalized(shift.name()).equals(wanted)
                        || MemberNames.normalized(shift.code()).equals(wanted))
                .toList();
        if (found.isEmpty()) {
            found = book.shifts().stream()
                    .filter(shift -> MemberNames.normalized(shift.name()).contains(wanted))
                    .toList();
        }
        return found.size() == 1 ? Optional.of(found.getFirst()) : Optional.empty();
    }

    /** 근무 규칙의 포지션 중 말한 것(이름·짧은 이름). */
    static Optional<Position> positionIn(RuleBook book, String said) {
        String wanted = MemberNames.normalized(said);
        List<Position> found = book.positions().stream()
                .filter(position -> MemberNames.normalized(position.name()).equals(wanted)
                        || MemberNames.normalized(position.shortName()).equals(wanted))
                .toList();
        if (found.isEmpty()) {
            found = book.positions().stream()
                    .filter(position -> MemberNames.normalized(position.name()).contains(wanted))
                    .toList();
        }
        return found.size() == 1 ? Optional.of(found.getFirst()) : Optional.empty();
    }

    // ---- 말 ----

    /** "07:00~15:00", 다음 날 끝나면 "23:00~다음 날 07:00". */
    static String hours(LocalTime start, LocalTime end) {
        return start + "~" + (end.isAfter(start) ? "" : "다음 날 ") + end;
    }

    /** 1-a 되말하기 — "오픈 07:00~15:00 · 휴게 1시간", "나이트 23:00~다음 날 07:00 · 휴게 1시간 · 야간". */
    static String shiftLine(ShiftDraft shift) {
        boolean night = ShiftType.of("probe", shift.name(), "X", shift.start(), shift.end(), 0, null, null)
                .night();
        String line = shift.name() + " " + hours(shift.start(), shift.end());
        line += shift.breakMinutes() == 0 ? " · 휴게 없음" : " · 휴게 " + breakText(shift.breakMinutes());
        return night ? line + " · 야간" : line;
    }

    private static String breakText(int minutes) {
        if (minutes % 60 == 0) {
            return minutes / 60 + "시간";
        }
        return minutes > 60 ? minutes / 60 + "시간 " + minutes % 60 + "분" : minutes + "분";
    }

    /** "07–15", 분이 있으면 "07:30–15". */
    private static String shortHour(LocalTime time) {
        return time.getMinute() == 0 ? String.format("%02d", time.getHour()) : time.toString();
    }

    /**
     * 적용되는 근무 규칙 카드의 세 줄(기획 7-2절) — "D 오픈 07–15 · E 마감 15–23" / "평일 7명 · 주말 9명 · 바리스타·캐셔" / "주간 5일 · 연속 5일 · 휴식
     * 11시간 외 6개".
     */
    static List<String> lines(RuleBook book) {
        String shifts = String.join(
                " · ",
                book.shifts().stream()
                        .map(shift -> shift.code() + " " + shift.name() + " " + shortHour(shift.start()) + "–"
                                + shortHour(shift.end()))
                        .toList());
        String people = "평일 " + book.dailyTotal(false) + "명 · 주말 " + book.dailyTotal(true) + "명";
        if (book.hasPositions()) {
            people += " · "
                    + String.join(
                            "·", book.positions().stream().map(Position::name).toList());
        }
        List<String> picked = new ArrayList<>();
        book.condition(ConditionType.WEEKLY_MAX_DAYS).ifPresent(c -> picked.add("주간 " + c.value() + "일"));
        book.condition(ConditionType.MAX_CONSECUTIVE_DAYS).ifPresent(c -> picked.add("연속 " + c.value() + "일"));
        book.condition(ConditionType.MIN_REST_HOURS).ifPresent(c -> picked.add("휴식 " + c.value() + "시간"));
        int rest = book.conditions().size() - picked.size();
        String conditions = picked.isEmpty()
                ? "근무 조건 " + book.conditions().size() + "개"
                : String.join(" · ", picked) + (rest > 0 ? " 외 " + rest + "개" : "");
        return List.of(shifts, people, conditions);
    }

    /** 고르기 카드의 요약 한 줄 — "포지션 3개 · 근무 시간대 2개 · 근무 조건 9개". */
    static String summary(RuleBook book) {
        String line = "근무 시간대 " + book.shifts().size() + "개 · 근무 조건 "
                + book.conditions().size() + "개";
        return book.hasPositions() ? "포지션 " + book.positions().size() + "개 · " + line : line;
    }

    /** 조건 이름 — 앱 근무 규칙 화면의 이름과 같다(ConflictLabels에서 값을 뺀 것). */
    static String label(ConditionType type) {
        return switch (type) {
            case WEEKLY_MAX_DAYS -> "주간 최대 근무일수";
            case WEEKLY_MIN_DAYS -> "주간 최소 근무일수";
            case MAX_CONSECUTIVE_DAYS -> "최대 연속 근무일수";
            case MIN_REST_HOURS -> "근무 간 최소 휴식 시간";
            case WEEKLY_MAX_HOURS -> "주간 최대 근무 시간";
            case MAX_CONSECUTIVE_NIGHTS -> "최대 연속 야간 근무일수";
            case REST_AFTER_NIGHTS -> "야간 근무 후 최소 휴식 시간";
            case MONTHLY_MAX_NIGHTS -> "월간 최대 야간 근무일수";
            case NO_NIGHT_OFF_DAY -> "야간→휴무→데이 근무 금지";
            case ONE_SHIFT_PER_DAY -> "하루 최대 한 근무";
            case NO_CLOSE_THEN_OPEN -> "마감 다음 날 오픈 근무 금지";
            case EVEN_WEEKENDS -> "주말 근무 횟수 균등 배분";
            case EVEN_COUNTS -> "근무 횟수 균등 배분";
            case CARRY_OVER_COUNTS -> "이전 근무표 반영";
            case MAX_OFF_WISHES -> "멤버별 ‘휴무 희망’ 최대 개수";
            case MAX_UNAVAILABLE -> "‘안 돼요’ 최대 횟수";
        };
    }

    static String unit(ConditionType type) {
        return switch (type.unit()) {
            case DAYS -> type == ConditionType.MAX_OFF_WISHES ? "개" : "일";
            case HOURS -> "시간";
            case NONE -> "";
        };
    }

    /** "주간 최대 근무일수 6일", "주말 근무 횟수 균등 배분 끔". */
    static String conditionLine(ConditionChange change) {
        if (!change.on()) {
            return label(change.type()) + " 끔";
        }
        String line = label(change.type());
        if (change.value() != null) {
            line += " " + change.value() + unit(change.type());
        }
        if (change.hard() != null) {
            line += change.hard() ? " · 반드시" : " · 되도록";
        }
        return line;
    }

    private static String groupOf(ConditionType.Category category) {
        return switch (category) {
            case PERSON -> "개인";
            case NIGHT -> "야간";
            case TEAM -> "팀 전체";
            case REQUEST -> "신청";
        };
    }

    /**
     * 근무 조건 브리핑(1-d) — 전 항목과 기본값, 바꾼 것 표시. 야간 묶음은 야간 근무 시간대가 있을 때만. 끝에 짝 없음.
     *
     * @param changes 바꾼 것 — 바뀐 항목에 {@code changed: true}
     */
    static ArrayNode briefing(List<ConditionChange> changes, boolean night) {
        JsonNodeFactory f = JsonNodeFactory.instance;
        List<Condition> conditions = conditionsOf(changes);
        Set<ConditionType> changed = new HashSet<>();
        changes.forEach(change -> changed.add(change.type()));
        Map<ConditionType.Category, ArrayNode> groups = new LinkedHashMap<>();
        ArrayNode out = f.arrayNode();
        for (ConditionType.Category category : ConditionType.Category.values()) {
            if (category == ConditionType.Category.NIGHT && !night) {
                continue;
            }
            ObjectNode group = out.addObject().put("group", groupOf(category));
            groups.put(category, group.putArray("items"));
        }
        for (ConditionType type : ConditionType.values()) {
            ArrayNode items = groups.get(type.category());
            if (items == null) {
                continue;
            }
            Optional<Condition> on = conditions.stream()
                    .filter(condition -> condition.type() == type)
                    .findFirst();
            ObjectNode item = items.addObject()
                    .put("type", type.name())
                    .put("label", label(type))
                    .put("on", on.isPresent());
            on.ifPresent(condition -> {
                if (condition.value() != null) {
                    item.put("value", condition.value()).put("unit", unit(type));
                } else if (type == ConditionType.MAX_UNAVAILABLE) {
                    item.put("valueLabel", "기간의 절반");
                }
                item.put("hard", condition.hard());
            });
            item.put("changed", changed.contains(type));
        }
        out.addObject().put("group", "짝").putArray("items");
        return out;
    }

    /** 모델에게 주는 브리핑 — 코드와 이름·값만(바꿀 것을 코드로 돌려받는다). */
    static List<String> briefingForModel(List<ConditionChange> changes, boolean night) {
        List<String> lines = new ArrayList<>();
        for (Condition condition : conditionsOf(changes)) {
            if (condition.type().category() == ConditionType.Category.NIGHT && !night) {
                continue;
            }
            String value = condition.value() == null ? "" : "=" + condition.value() + unit(condition.type());
            lines.add(condition.type().name() + " " + label(condition.type()) + value);
        }
        return lines;
    }

    /** 근무 규칙 형 오류의 문장 — 앱의 근무 규칙 폼과 같은 말(ApiExceptionHandler). */
    static String sentenceOf(InvalidRuleBookException invalid) {
        return switch (invalid.reason()) {
            case UNKNOWN_CONDITION -> "알 수 없는 근무 조건이 있어요.";
            case NO_SHIFTS -> "근무 시간대를 하나 이상 정해 주세요.";
            case INVALID_TIME -> "근무 시간대의 시작과 끝을 다르게 정해 주세요.";
            case INVALID_BREAK -> "휴게 시간은 근무 시간보다 짧아야 해요.";
            case POSITION_REQUIRED -> "포지션을 골라 주세요.";
            case CONDITION_VALUE_OUT_OF_RANGE -> "근무 조건 값을 다시 정해 주세요.";
            default -> "근무 규칙을 다시 확인해 주세요.";
        };
    }

    // ---- 앱 폼에 채울 값 ----

    /** 근무 규칙 폼의 값 — 근무 규칙 API의 {@code rules}와 같은 모양(RuleBookBody). */
    static ObjectNode json(RuleBook book) {
        JsonNodeFactory f = JsonNodeFactory.instance;
        ObjectNode rules = f.objectNode();
        ArrayNode positions = rules.putArray("positions");
        book.positions().forEach(position -> positions
                .addObject()
                .put("id", position.id())
                .put("name", position.name())
                .put("shortName", position.shortName()));
        ArrayNode shifts = rules.putArray("shifts");
        book.shifts().forEach(shift -> shifts.addObject()
                .put("id", shift.id())
                .put("name", shift.name())
                .put("code", shift.code())
                .put("start", shift.start().toString())
                .put("end", shift.end().toString())
                .put("breakMinutes", shift.breakMinutes())
                .put("night", shift.night())
                .put("color", shift.color()));
        ArrayNode demand = rules.putArray("demand");
        book.demand().forEach(cell -> demand.addObject()
                .put("shiftId", cell.shiftId())
                .put("positionId", cell.positionId())
                .put("weekday", cell.weekday())
                .put("weekend", cell.weekend()));
        rules.put("holidayMode", book.holidayMode().name());
        ArrayNode conditions = rules.putArray("conditions");
        book.conditions().forEach(condition -> {
            ObjectNode c = conditions.addObject().put("type", condition.type().name());
            if (condition.value() != null) {
                c.put("value", condition.value());
            } else {
                c.putNull("value");
            }
            c.put("hard", condition.hard());
        });
        rules.putArray("pairs");
        return rules;
    }

    /** {@link #json}을 다시 근무 규칙으로 — 카드를 누를 때 카드에 실린 값으로 저장한다. */
    static RuleBook fromJson(JsonNode rules) {
        List<Position> positions = new ArrayList<>();
        rules.path("positions")
                .forEach(position -> positions.add(new Position(
                        position.path("id").asText(),
                        position.path("name").asText(),
                        position.path("shortName").asText())));
        List<ShiftType> shifts = new ArrayList<>();
        rules.path("shifts")
                .forEach(shift -> shifts.add(new ShiftType(
                        shift.path("id").asText(),
                        shift.path("name").asText(),
                        shift.path("code").asText(),
                        LocalTime.parse(shift.path("start").asText()),
                        LocalTime.parse(shift.path("end").asText()),
                        shift.path("breakMinutes").asInt(),
                        shift.path("night").asBoolean(),
                        shift.path("color").isNull()
                                ? null
                                : shift.path("color").asText())));
        List<Demand> demand = new ArrayList<>();
        rules.path("demand")
                .forEach(cell -> demand.add(new Demand(
                        cell.path("shiftId").asText(),
                        cell.path("positionId").isNull()
                                ? null
                                : cell.path("positionId").asText(),
                        cell.path("weekday").asInt(),
                        cell.path("weekend").asInt())));
        List<Condition> conditions = new ArrayList<>();
        rules.path("conditions")
                .forEach(condition -> conditions.add(new Condition(
                        ConditionType.parse(condition.path("type").asText()),
                        condition.path("value").isNull()
                                ? null
                                : condition.path("value").asInt(),
                        condition.path("hard").asBoolean())));
        return RuleBook.of(
                positions,
                shifts,
                demand,
                HolidayMode.valueOf(rules.path("holidayMode").asText("WEEKEND")),
                conditions,
                List.of());
    }
}

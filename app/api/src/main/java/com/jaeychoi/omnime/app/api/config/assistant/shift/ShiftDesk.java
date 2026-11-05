package com.jaeychoi.omnime.app.api.config.assistant.shift;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.AssistantKinds;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftCategory;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;

/**
 * 일정 에이전트가 개인 근무·연장을 다루는 도구들의 공용 자리(개인 근무 서버 설계 8절, 연장 기획 5절 — 근무 에이전트가 없어져 2026-11-06에 일정
 * 에이전트로 옮겼다). 근무 종류와 그 시간대, 그리고 "내 근무" — 내가
 * 주인인 살아 있는 일정 중 근무({@link Schedule#isShift} — 개인 근무와 배정된 모임 근무({@link Schedule#isRosterShift})) — 를 앱과 같은 저장소에서
 * 읽는다. 무엇이 내 근무인지·몇 분인지는 이 코드가 센다 — 모델이 고르거나 빼지 않는다.
 *
 * <p>모임 근무는 근무표가 만든 그 멤버 한 사람의 일정이라 일정 조회({@link ScheduleRepository#findOverlapping})가 그대로 돌려준다 — 숨긴 모임의
 * 일정은 조회가 거른다. 근무 이름·약칭·휴게 시간은 근무표 쪽({@link Rosters#shiftsOfSchedules})에서 읽는다. 근무표가 없어졌으면 그 근무는 빠진다.
 */
public final class ShiftDesk {
    /** 근무 하나에 남길 수 있는 연장 길이의 끝 — {@code ShiftOvertime.MAX_MINUTES}(12시간)와 같다. */
    static final int MAX_OVERTIME_MINUTES = 12 * 60;
    /** 고르기 카드를 남겼다 — 사람이 고르면 그 답이 다음 말로 온다. */
    static final String CHOOSE = "ASKED_THE_USER_TO_CHOOSE_ON_A_CARD";
    /** 고르기 카드에 싣는 보기 수. */
    static final int MAX_CHOICES = 5;

    /** 이 사람이 든 모임의 이름 — 배정된 모임 근무에 모임 이름을 붙인다. */
    @FunctionalInterface
    public interface TeamNames {
        Map<UUID, String> of(UUID userId);
    }

    private final ShiftTypes shiftTypes;
    private final ScheduleRepository schedules;
    private final Rosters rosters;
    private final TeamNames teamNames;
    private final Function<UUID, ZoneId> zones;
    private final Supplier<PendingActions> actions;
    private final ObjectMapper json;

    public ShiftDesk(
            ShiftTypes shiftTypes,
            ScheduleRepository schedules,
            Rosters rosters,
            TeamNames teamNames,
            Function<UUID, ZoneId> zones,
            Supplier<PendingActions> actions,
            ObjectMapper json) {
        this.shiftTypes = shiftTypes;
        this.schedules = schedules;
        this.rosters = rosters;
        this.teamNames = teamNames;
        this.zones = zones;
        this.actions = actions;
        this.json = json;
    }

    /**
     * 내 근무 하나.
     *
     * @param teamId 모임 근무면 그 모임, 개인 근무면 비어 있다
     * @param group 개인 근무면 근무 종류 이름(내가 지은 것), 모임 근무면 모임 이름
     * @param date 근무 날 — 개인 근무는 넣을 때 정한 날, 모임 근무는 근무표의 날
     * @param breakMinutes 휴게 시간 — 개인 근무는 넣을 때 일정에 복사한 값(없으면 0), 모임 근무는 근무표의 근무 규칙 값
     */
    public record MyShift(
            Schedule schedule,
            UUID teamId,
            UUID categoryId,
            String group,
            String code,
            String name,
            LocalDate date,
            int breakMinutes) {

        public boolean team() {
            return teamId != null;
        }

        public UUID id() {
            return schedule.id();
        }

        public Instant start() {
            return schedule.startAt().toInstant();
        }

        public Instant end() {
            return schedule.endAt() == null ? start() : schedule.endAt().toInstant();
        }

        public ZoneId zone() {
            return schedule.timezone();
        }

        /** 시작부터 끝까지(휴게 포함, 분). 이날만 바꾼 시각도 그대로 센다. */
        public int lengthMinutes() {
            return (int) java.time.Duration.between(start(), end()).toMinutes();
        }

        /** 근무 시간 — 길이에서 휴게를 뺀다(연장 기획 Q5). */
        public int workedMinutes() {
            return Math.max(0, lengthMinutes() - breakMinutes);
        }

        /** "데이(D)" — 모임 근무는 근무표의 근무 이름("오픈"). */
        public String shiftLabel() {
            return team() ? name : name + "(" + code + ")";
        }

        /** "‘카페팀’ 오픈" · "‘근무’ 데이(D)" — 모델과 고르기 카드에 보이는 한 줄. 이름은 따옴표 안의 자료다. */
        public String label() {
            return quoted(group) + " " + shiftLabel();
        }

        /** "07:00~15:00" — 근무의 시간대로. */
        public String hours() {
            return ShiftWords.clock(start(), zone()) + "~" + ShiftWords.clock(end(), zone());
        }
    }

    // ---- 근무 종류 ----

    /** 내 근무 종류와 그 시간대, 이름 차례. 성격이 근무인 것만. */
    public List<ShiftCategory> categories(UUID userId) {
        return shiftTypes.shiftCategoryIds(userId).stream()
                .map(id -> shiftTypes.shiftCategory(userId, id))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(ShiftCategory::name).thenComparing(ShiftCategory::id))
                .toList();
    }

    public Optional<ShiftCategory> category(UUID userId, UUID categoryId) {
        return shiftTypes.shiftCategory(userId, categoryId);
    }

    // ---- 내 근무 ----

    /** {@code [from, to)}에 걸친 내 근무, 시작 차례. 반복 일정·종일 일정은 근무가 아니다. */
    public List<MyShift> shiftsBetween(UUID userId, Instant from, Instant to) {
        List<Schedule> found = schedules
                .findOverlapping(
                        userId,
                        OffsetDateTime.ofInstant(from, ZoneOffset.UTC),
                        OffsetDateTime.ofInstant(to, ZoneOffset.UTC))
                .stream()
                .filter(Schedule::isShift)
                .filter(schedule -> !schedule.allDay() && schedule.recurrence() == ScheduleRecurrence.NONE)
                .filter(schedule -> schedule.startAt().toInstant().isBefore(to)
                        && endOf(schedule).isAfter(from))
                .toList();
        if (found.isEmpty()) {
            return List.of();
        }
        List<UUID> teamShiftIds =
                found.stream().filter(Schedule::isRosterShift).map(Schedule::id).toList();
        Map<UUID, ScheduledShift> teamShifts =
                teamShiftIds.isEmpty() ? Map.of() : rosters.shiftsOfSchedules(teamShiftIds);
        Map<UUID, String> teamNames = teamShiftIds.isEmpty() ? Map.of() : this.teamNames.of(userId);
        Map<UUID, Optional<ShiftCategory>> categories = new HashMap<>();
        List<MyShift> mine = new ArrayList<>();
        for (Schedule schedule : found) {
            if (schedule.isRosterShift()) {
                ScheduledShift team = teamShifts.get(schedule.id());
                if (team == null || !teamNames.containsKey(team.teamId())) {
                    continue;
                }
                mine.add(new MyShift(
                        schedule,
                        team.teamId(),
                        null,
                        teamNames.get(team.teamId()),
                        team.shift().code(),
                        team.shift().name(),
                        team.date(),
                        team.shift().breakMinutes()));
                continue;
            }
            PersonalShift personal = schedule.personalShift();
            Optional<ShiftCategory> category = schedule.categoryId() == null
                    ? Optional.empty()
                    : categories.computeIfAbsent(schedule.categoryId(), id -> shiftTypes.shiftCategory(userId, id));
            // 넣을 때 복사한 휴게 — 시간대를 나중에 고치거나 지워도 지난 근무의 합계가 바뀌지 않는다(앱 합계와 같은 값, #535).
            int breakMinutes = personal.breakMinutes() == null ? 0 : personal.breakMinutes();
            mine.add(new MyShift(
                    schedule,
                    null,
                    category.map(ShiftCategory::id).orElse(null),
                    category.map(ShiftCategory::name).orElse(schedule.title()),
                    personal.code(),
                    personal.name() == null ? personal.code() : personal.name(),
                    personal.date() != null
                            ? personal.date()
                            : schedule.startAt()
                                    .atZoneSameInstant(schedule.timezone())
                                    .toLocalDate(),
                    breakMinutes));
        }
        mine.sort(Comparator.comparing(MyShift::start).thenComparing(MyShift::code));
        return mine;
    }

    /** 그날 시작한 내 근무 — 근무 날로 센다(나이트는 시작한 날의 근무다). */
    public List<MyShift> shiftsOn(UUID userId, LocalDate day, ZoneId zone) {
        Instant from = day.minusDays(1).atStartOfDay(zone).toInstant();
        Instant to = day.plusDays(2).atStartOfDay(zone).toInstant();
        return shiftsBetween(userId, from, to).stream()
                .filter(shift -> shift.date().equals(day))
                .toList();
    }

    /** 그 일정이 지금 내 근무이면 그것. */
    public Optional<MyShift> shift(UUID userId, UUID scheduleId) {
        Optional<Schedule> schedule = schedules.findByIdAndUserId(scheduleId, userId);
        if (schedule.isEmpty() || schedule.get().startAt() == null) {
            return Optional.empty();
        }
        Instant start = schedule.get().startAt().toInstant();
        return shiftsBetween(userId, start, start.plusSeconds(1)).stream()
                .filter(shift -> shift.id().equals(scheduleId))
                .findFirst();
    }

    // ---- 카드 ----

    /** 사람의 시간대. */
    ZoneId zoneOf(ToolContext context) {
        return zones.apply(context.principal().userId());
    }

    PendingActions actions() {
        return actions.get();
    }

    ObjectMapper json() {
        return json;
    }

    /** 카드를 누르면 열 앱 화면 — 근무 카드와 같은 꼴 {@code {screen, …id}}. */
    ObjectNode screen(String screen) {
        return json.createObjectNode().put("screen", screen);
    }

    /**
     * 고르기 카드의 보기 하나 — 누르면 {@code reply}가 사람의 다음 말이 된다. 사람의 말로 들어가므로 <b>사람이 지은 이름(근무 종류·모임 이름)은
     * {@link #quoted}로 감싸고 나머지는 서버가 정한 글</b>로 짓는다 — 이름에 숨은 글이 사람의 지시처럼 읽히지 않게.
     */
    record Choice(String label, String reply) {}

    /**
     * 되물을 것 하나만 고르기 카드로 남긴다 — 근무 종류가 둘, 그날 근무가 둘. 모델에게는 질문과 보기만 알린다 — 사람이 고르면 그 답이 다음 말로
     * 온다.
     */
    ToolOutput choose(ToolContext context, String question, List<Choice> choices) {
        ObjectNode payload = json.createObjectNode();
        ObjectNode shown = payload.putObject("shown").put("question", question);
        ArrayNode options = shown.putArray("options");
        choices.forEach(
                choice -> options.addObject().put("label", choice.label()).put("reply", choice.reply()));
        PendingAction card = actions.get().offer(context, ChoiceCards.KIND, payload, question);
        context.trail().produced(AssistantKinds.ACTION, card.id());
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", CHOOSE);
        notes.put("question", question);
        notes.put("choices", choices.stream().map(Choice::label).toList());
        // 보기에 모임 이름이 들 수 있다 — 사람이 말한 글 그대로가 아니면 남의 글을 읽은 턴이다(TurnTaint).
        return new ToolOutput(
                        List.of(new ToolEntity(
                                AssistantKinds.ACTION, card.id(), Map.of("waiting_for", "the user to choose"))),
                        notes)
                .withOthersText(context, choices.stream().map(Choice::label).toList());
    }

    // ---- 말 ----

    static ToolOutput refusal(String reason, String message) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", reason);
        notes.put("message", message);
        return new ToolOutput(List.of(), notes);
    }

    /**
     * 고르기 답에 싣는 이름 — 작은따옴표 ‘…’ 안의 자료로. 이름 속 따옴표·줄바꿈은 지워 감싼 밖으로 나오지 못하게 한다. 지시문이 ‘…’ 안의 글을 자료로
     * 읽게 한다.
     */
    static String quoted(String name) {
        String plain = name == null ? "" : name.replaceAll("[‘’'\"“”\r\n]", "").strip();
        return "‘" + plain + "’";
    }

    /** "12월 12일(토)". */
    static String dayLabel(LocalDate date) {
        return date.getMonthValue() + "월 " + date.getDayOfMonth() + "일("
                + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }

    /** "12월 1일~31일", "12월 15일~1월 14일". */
    static String period(LocalDate start, LocalDate end) {
        String head = start.getMonthValue() + "월 " + start.getDayOfMonth() + "일~";
        return start.getMonthValue() == end.getMonthValue()
                ? head + end.getDayOfMonth() + "일"
                : head + end.getMonthValue() + "월 " + end.getDayOfMonth() + "일";
    }

    /** 도구가 받은 날짜("2026-12-12"). */
    static LocalDate dateOf(String text) {
        try {
            return LocalDate.parse(text.strip());
        } catch (DateTimeException invalid) {
            throw ToolRejectedException.invalidInput("dates are YYYY-MM-DD");
        }
    }

    static Optional<LocalDate> optionalDate(ToolInput input, String name) {
        return input.text(name).filter(text -> !text.isBlank()).map(ShiftDesk::dateOf);
    }

    /** 이 사람이 그 근무 종류를 말했나 — 근무 종류가 둘 이상일 때 모델이 고른 것인지 가른다. */
    static boolean named(String turnText, String name) {
        return name != null
                && !name.isBlank()
                && turnText.replaceAll("\\s+", "").contains(name.replaceAll("\\s+", ""));
    }

    private static Instant endOf(Schedule schedule) {
        return schedule.endAt() == null
                ? schedule.startAt().toInstant()
                : schedule.endAt().toInstant();
    }
}

package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 새 일정 제안. 자동화 설정에 따라 바로 들어가거나 AI Inbox에서 확인을 기다린다.
 *
 * <p>같은 날 같은 이름·같은 시작(종일이면 같은 날)의 일정이 이미 내 달력에 있으면 제안하지 않고 그 일정을 돌려준다
 * ({@code ALREADY_ON_THE_CALENDAR}) — 지시문의 "같은 날 먼저 보기"를 코드로(2026-10-28 점검 D). 이름은 공백·대소문자를 가리지 않는다.
 */
@RequiredArgsConstructor
public final class ProposeCreateTool implements AgentTool {
    static final ToolSpec SPEC = new ToolSpec(
            "propose_create",
            "Propose a new schedule. It may be added at once or wait for the user's confirmation, by the user's settings.",
            List.of(
                    ToolParam.text("title", "short title"),
                    ToolParam.text("start", "2026-11-04T19:00, or 2026-11-04 for an all-day schedule"),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.optionalText("notes", "a short note on the schedule, e.g. which round falls when"),
                    ToolParam.optionalText("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY, or ITINERARY (default PLAIN)"),
                    ToolParam.optionalText("repeat", "NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: days as numbers 1=Mon .. 7=Sun"),
                    ToolParam.optionalText("repeat_until", "last day of the repeat, 2026-12-24"),
                    ToolParam.texts("steps", "sub-tasks for a TODO"),
                    ToolParam.optionalInteger("since_year", "ANNIVERSARY only: the year it began, if said"),
                    ToolParam.texts(
                            "stops",
                            "ITINERARY only: each stop as day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; "
                                    + "leave unknown parts empty"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "일정 제안 만드는 중");

    private final ProposalDesk desk;
    private final ListScheduleOccurrences occurrences;
    private final ObjectMapper json;
    /** 새 여정 하나의 코스 수. 넘으면 앞의 것만 두고 잘렸다고 적는다 — 해석 길과 같은 상한이다. */
    private final int maxCourseStops;

    private final Clock clock;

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
        return offer(draftOf(input, context), context);
    }

    /**
     * 모델이 낸 새 일정 하나를 해석 결과의 모양으로 — 아직 제안하지 않는다. 여럿을 한 번에 받는 도구({@code ProposeCreatesTool})가 항목마다 같은
     * 길로 옮기고 시각 순으로 줄 세운 뒤 {@link #offer}로 낸다. 시각이 읽히지 않는 등 어긋나면 {@code ToolRejectedException}이다.
     */
    NewSchedule draftOf(ToolInput input, ToolContext context) {
        ZoneId zone = desk.zoneOf(context);
        String said = input.requireText("start");
        // 음력 날의 규칙은 그 날을 두고 만든 카드에만 — 종일이고 기념일·해마다·메모의 "음력" 중 하나가 있다. 한 말에 같이 든 다른 일정은 건드리지 않는다.
        Optional<LunarDay> lunar = LunarDay.in(context.turnText())
                .filter(day -> said.length() <= 10
                        && (input.text("kind")
                                        .filter("ANNIVERSARY"::equalsIgnoreCase)
                                        .isPresent()
                                || input.text("repeat")
                                        .filter("YEARLY"::equalsIgnoreCase)
                                        .isPresent()
                                || input.text("notes")
                                        .filter(notes -> notes.contains("음력"))
                                        .isPresent()));
        String start = lunar.map(
                        day -> day.nextFrom(LocalDate.now(clock.withZone(zone))).toString())
                .orElse(said);
        // 날을 되돌렸으면 모델이 바꾼 날에 맞춘 끝은 버린다 — 하루짜리 종일이 된다.
        boolean moved = !start.equals(said);
        ObjectNode event =
                json.createObjectNode().put("action", "CREATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode schedule = event.putObject("schedule");
        schedule.put("title", input.requireText("title"));
        OffsetDateTime startAt = ProposalDesk.timeOf(start, zone, "start");
        schedule.put("startAt", startAt.toString());
        input.text("end")
                .filter(end -> !moved)
                .ifPresent(end -> schedule.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "end").toString()));
        schedule.put("allDay", start.length() <= 10);
        input.text("location").ifPresent(location -> schedule.put("location", location));
        input.text("notes").ifPresent(notes -> schedule.put("description", notes));
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        lunar.ifPresent(day -> lunarRules(day, context.turnText(), input, schedule));
        // 여정은 날 단위다 — 시각은 코스의 줄이 갖는다(해석 길과 같다).
        if (input.text("kind").filter("ITINERARY"::equalsIgnoreCase).isPresent()) {
            schedule.put("allDay", true);
        }
        input.text("repeat")
                .filter(repeat -> !schedule.has("recurrence"))
                .ifPresent(repeat -> schedule.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), schedule);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, schedule);
        input.integer("since_year").ifPresent(year -> schedule.put("anniversarySinceYear", year));
        ProposalDesk.putCourseStops(input.texts("stops"), maxCourseStops, schedule);
        List<String> steps = input.texts("steps");
        if (!steps.isEmpty()) {
            steps.forEach(schedule.putArray("steps")::add);
        }
        return new NewSchedule(
                event,
                input.requireText("title"),
                startAt,
                schedule.path("allDay").asBoolean(),
                zone);
    }

    /** 옮긴 새 일정 하나를 제안으로 — 같은 날 같은 일정이 이미 있으면 제안하지 않고 그 일정을 돌려준다. */
    ToolOutput offer(NewSchedule draft, ToolContext context) {
        if (!desk.fromTeamRoom(context)) {
            Optional<ScheduleOccurrence> same = sameOnTheDay(
                    context.principal().userId(), draft.zone(), draft.title(), draft.startAt(), draft.allDay());
            if (same.isPresent()) {
                return new ToolOutput(
                        List.of(ScheduleFields.of(same.get(), draft.zone())),
                        Map.of("not_proposed", "ALREADY_ON_THE_CALENDAR"));
            }
        }
        return desk.propose(context, draft.event(), Optional.empty(), Optional.empty(), false);
    }

    /**
     * 제안하기 전의 새 일정 하나.
     *
     * @param startAt 그 사람의 시간대로 읽은 시작. 종일이면 그날 0시다
     * @param zone 그 사람의 시간대
     */
    record NewSchedule(ObjectNode event, String title, OffsetDateTime startAt, boolean allDay, ZoneId zone) {

        /** 줄 세우는 기준. 종일은 그날 0시로 센다 — 여정처럼 시각을 들고 와도 날 단위다. */
        OffsetDateTime sortKey() {
            if (!allDay) {
                return startAt;
            }
            return startAt.atZoneSameInstant(zone)
                    .toLocalDate()
                    .atStartOfDay(zone)
                    .toOffsetDateTime();
        }
    }

    /** 음력 생일·기념일은 해마다 도는 종일 기념일이고, 메모에 "음력 M월 D일"이 있다. */
    private static void lunarRules(LunarDay day, String said, ToolInput input, ObjectNode schedule) {
        String notes = schedule.path("description").asText("");
        if (!notes.contains(day.note())) {
            schedule.put("description", notes.isBlank() ? day.note() : day.note() + " · " + notes);
        }
        boolean plain = input.text("kind")
                .filter(kind -> !kind.equalsIgnoreCase("PLAIN"))
                .isEmpty();
        if (plain && LunarDay.yearly(said)) {
            schedule.put("kind", "ANNIVERSARY");
            schedule.put("recurrence", "YEARLY");
        }
    }

    private Optional<ScheduleOccurrence> sameOnTheDay(
            UUID userId, ZoneId zone, String title, OffsetDateTime start, boolean allDay) {
        LocalDate day = start.atZoneSameInstant(zone).toLocalDate();
        String wanted = normalized(title);
        return occurrences
                .list(
                        userId,
                        day.atStartOfDay(zone).toOffsetDateTime(),
                        day.plusDays(1).atStartOfDay(zone).toOffsetDateTime(),
                        zone)
                .stream()
                .filter(occurrence -> normalized(occurrence.title()).equals(wanted))
                .filter(occurrence -> allDay
                        ? occurrence.allDay() && occurrence.date().equals(day)
                        : !occurrence.allDay()
                                && occurrence.startAt().toInstant().equals(start.toInstant()))
                .findFirst();
    }

    private static String normalized(String title) {
        return title == null ? "" : title.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}

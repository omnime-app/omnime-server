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
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 새 일정 제안. 자동화 설정에 따라 바로 들어가거나 AI Inbox에서 확인을 기다린다.
 *
 * <p>같은 날 같은 이름·같은 시작(종일이면 같은 날)의 일정이 이미 내 달력에 있으면 제안하지 않고 그 일정을 돌려준다
 * ({@code ALREADY_ON_THE_CALENDAR}) — 지시문의 "같은 날 먼저 보기"를 코드로(2026-10-28 점검 D). 이름은 공백·대소문자를 가리지 않는다.
 *
 * <p><b>확인을 기다리는 내 카드 중 같은 날 같은 일정이 있어도 만들지 않고 그 카드를 돌려준다</b>({@code ALREADY_A_WAITING_CARD}) — 사진에서
 * 8장을 만든 뒤 "달님반만"에 해님반 카드를 닫지 않고 달님반 카드를 다시 만들어 같은 날 카드가 두 장이 됐다(여러 턴 실측 11-03, 22번).
 * 맡은 에이전트는 앞 대화를 받지 않아 앞 카드를 모른다 — 모델이 아니라 서버가 막는다. 같은 날이고 이름이 같거나 한쪽이 다른 쪽을 품으면
 * 같은 일정으로 본다("이동 동물원 체험" · "이동동물원 체험활동"). 직접 친 목록은 시각이 없어 종일이므로 시각은 보지 않는다.
 */
@RequiredArgsConstructor
public final class ProposeCreateTool implements AgentTool {
    /** 시작 칸 — 음력은 말한 그대로 적고 서버가 양력 날을 찾는다(LunarDay). 모임 일정 제안도 같다. */
    static final String START =
            "2026-11-04T19:00, or 2026-11-04 for an all-day schedule; a lunar date as said, 음력 9월 20일 (19:00 after it if timed)";

    static final ToolSpec SPEC = new ToolSpec(
            "propose_create",
            "Propose a new schedule. It may be added at once or wait for the user's confirmation, by the user's settings.",
            List.of(
                    ToolParam.text("title", "short title"),
                    ToolParam.text("start", START),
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
    private final ScheduleProposalRepository proposals;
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
        LocalDate today = LocalDate.now(clock.withZone(zone));
        String said = input.requireText("start");
        Optional<LunarDay.Written> written =
                LunarDay.written(said, "start").or(() -> lunarFromTurn(said, input, context));
        Optional<LunarDay.Start> lunar = written.map(day -> day.startFrom(today, "start"));
        ObjectNode event =
                json.createObjectNode().put("action", "CREATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode schedule = event.putObject("schedule");
        schedule.put("title", input.requireText("title"));
        OffsetDateTime startAt = lunar.isPresent()
                ? written.get().at(lunar.get().date(), zone)
                : ProposalDesk.timeOf(said, zone, "start");
        schedule.put("startAt", startAt.toString());
        input.text("end")
                .flatMap(end -> endOf(end, startAt.atZoneSameInstant(zone).toLocalDate(), lunar.isPresent(), zone))
                .ifPresent(endAt -> schedule.put("endAt", endAt.toString()));
        schedule.put("allDay", lunar.isPresent() ? written.get().allDay() : said.length() <= 10);
        input.text("location").ifPresent(location -> schedule.put("location", location));
        input.text("notes").ifPresent(notes -> schedule.put("description", notes));
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        lunar.ifPresent(start -> lunarRules(start, input, context.turnText(), schedule));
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
            Optional<ScheduleProposal> waiting =
                    waitingOnTheDay(context.principal().userId(), draft.zone(), draft.title(), draft.startAt());
            if (waiting.isPresent()) {
                return new ToolOutput(
                        List.of(ProposalDesk.entityOf(waiting.get(), draft.zone())),
                        Map.of("not_proposed", "ALREADY_A_WAITING_CARD"));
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

    /**
     * 모델이 날 칸에 음력을 적지 않고 양력으로 적었는데 그 항목이 이 턴의 하나뿐인 음력 날을 가리키면 그 음력 날이다 — 규칙은 {@link
     * LunarDay#meantInTurn}. 성격(기념일)·반복(매년)만으로는 옮기지 않는다: "엄마 생신 음력 9월 20일, 아빠 생신 3월 5일"의 아빠 생신도 기념일이다.
     */
    private static Optional<LunarDay.Written> lunarFromTurn(String said, ToolInput input, ToolContext context) {
        return LunarDay.meantInTurn(context.turnText(), said, input.text("notes"));
    }

    /**
     * 끝 칸. 음력으로 적었으면 시작 날부터 처음 오는 그 음력 날이다. 시작이 음력인데 끝을 양력으로 적었으면 버린다 — 모델이 스스로 셈한 날이라
     * 믿지 않는다(종일은 하루짜리, 시각 일정은 길이 없이 들어간다).
     */
    static Optional<OffsetDateTime> endOf(String end, LocalDate startDay, boolean lunarStart, ZoneId zone) {
        Optional<LunarDay.Written> written = LunarDay.written(end, "end");
        if (written.isPresent()) {
            LunarDay.Start day = written.get().startFrom(startDay, "end");
            return Optional.of(written.get().at(day.date(), zone));
        }
        return lunarStart ? Optional.empty() : Optional.of(ProposalDesk.timeOf(end, zone, "end"));
    }

    /**
     * 음력 날로 만드는 일정 — 음력 날을 초안에 단다(수락하면 일정의 음력 곁 줄, 메모에는 적지 않는다). 해마다 도는 날(생일·생신·기일·제사·기념일,
     * 그날의 모임은 아님)은 기념일·매년이고, "매달 음력 …"은 매월이다. 정해진 규칙이라 코드가 맞춘다. 음력 날은 첫 회차와 반복에 맞춘다(한 번뿐이면
     * 그 날 정확히 — 올해 윤달이 없으면 평달, 30일이 없으면 29일).
     */
    static void lunarRules(LunarDay.Start start, ToolInput input, String turn, ObjectNode schedule) {
        // 이 일정의 말 — 이름과, 음력 날이 하나뿐인 턴이면 그 턴의 말. 다른 음력 일정과 함께 말한 턴의 "생신"을 이 일정에 붙이지 않는다.
        String words = input.requireText("title") + " " + (LunarDay.count(turn) == 1 ? turn : "");
        boolean plain = input.text("kind")
                .filter(kind -> !kind.equalsIgnoreCase("PLAIN"))
                .isEmpty();
        if (plain && LunarDay.yearly(words)) {
            schedule.put("kind", "ANNIVERSARY");
            schedule.put("recurrence", "YEARLY");
        } else if (input.text("repeat").isEmpty() && LunarDay.monthly(words)) {
            schedule.put("recurrence", "MONTHLY");
        }
        ScheduleRecurrence recurrence = schedule.path("kind").asText("").equalsIgnoreCase("ANNIVERSARY")
                ? ScheduleRecurrence.YEARLY
                : recurrenceOf(
                        schedule.path("recurrence").asText(input.text("repeat").orElse("NONE")));
        ScheduleLunar fitted = start.lunar().fittedTo(start.date(), recurrence);
        schedule.putObject("lunar")
                .put("calendar", fitted.calendar().name())
                .put("month", fitted.month())
                .put("day", fitted.day())
                .put("leap", fitted.leap());
        // 옛 지시문은 메모에 "음력 M월 D일"을 적게 했다 — 음력은 이제 일정의 것이라 메모에서 뺀다.
        if (schedule.has("description")) {
            Optional<String> notes =
                    LunarDay.withoutLunarWords(schedule.path("description").asText());
            if (notes.isPresent()) {
                schedule.put("description", notes.get());
            } else {
                schedule.remove("description");
            }
        }
    }

    private static ScheduleRecurrence recurrenceOf(String said) {
        try {
            return ScheduleRecurrence.valueOf(said.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return ScheduleRecurrence.NONE;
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

    /** 확인을 기다리는 내 개인 새 일정 카드 중 같은 날, 같거나 서로 품는 이름. */
    private Optional<ScheduleProposal> waitingOnTheDay(UUID userId, ZoneId zone, String title, OffsetDateTime start) {
        LocalDate day = start.atZoneSameInstant(zone).toLocalDate();
        String wanted = normalized(title);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        return proposals.findByUserIdAndStatus(userId, ProposalStatus.PENDING).stream()
                .filter(proposal -> proposal.type() == ProposalType.CREATE && !proposal.ofTeam())
                .filter(proposal -> proposal.proposedSchedule() != null
                        && proposal.proposedSchedule().startAt() != null)
                .filter(proposal -> proposal.proposedSchedule()
                        .startAt()
                        .atZoneSameInstant(zone)
                        .toLocalDate()
                        .equals(day))
                .filter(proposal -> {
                    String other = normalized(proposal.proposedSchedule().title());
                    return !other.isEmpty() && (other.contains(wanted) || wanted.contains(other));
                })
                .findFirst();
    }

    private static String normalized(String title) {
        return title == null ? "" : title.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }
}

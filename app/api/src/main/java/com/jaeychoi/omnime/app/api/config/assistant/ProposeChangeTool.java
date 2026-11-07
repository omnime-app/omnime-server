package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.ScheduleKindChanges;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 고르고 난 일정을 바꾸자는 제안. 대상은 앞에서 받은 참조로만 가리킨다. 반영은 자동화 설정을 따르고, 새 이름·새 종류는 언제나 묻는다
 * (2026-10-28). 종류는 이름으로 받아 서버가 사용자의 종류에 맞춘다 — 못 맞추면 카드가 "‘이름’ 종류를 찾지 못했어요"라고 알린다.
 *
 * <p>반복 일정은 {@code occurrence_date}로 그 회차 하나를, {@code whole_series}로 전부를 가리킨다.
 *
 * <p>앱 편집 화면이 고치는 설정(알림·메모·색·시간대·카테고리 빼기·반복 끝 지우기·성격·기념일·모임 일정의 참여자 편집)도 같은 카드로
 * 바꾼다({@link ChangeSettings}, 2026-10-28). 설정은 회차마다 다를 수 없어 "이번 회차만"이어도 계열에 적는다.
 *
 * <p><b>모임 에이전트도 이 도구로 모임 일정을 바꾼다</b>(2026-10-29 실측: 바꿀 도구가 없어 "기능이 없어요"로 끝났다). 규칙은 한 벌이다.
 * 모임 일정은 남에게 닿아 언제나 카드이고({@code reachesOthers}), 누가 고칠 수 있는지는 앱의 수정과 같은 판단
 * ({@link ResolveScheduleAccess} → {@link ScheduleAccess#requireEdit})으로 먼저 거른다 — 만든 사람(넘겨받은 관리자)은 늘, 참여자는
 * "참여자도 수정할 수 있어요"가 켜졌을 때만, 참여하지 않은 멤버는 못 한다. 끝난 모임은 보기만이고, 삭제 대기 모임·나간 모임·모임 밖의
 * 일정은 보이지 않는다. 확인할 때 반영({@code ProposalScheduleMutator})이 확인하는 사람으로 같은 판단을 다시 본다.
 *
 * <p><b>자기 알림은 참여자 편집이 꺼져 있어도 바꾼다</b>(2026-10-29 결정) — 앱의 수정({@code UpdateSharedSchedule})이 알림을 그 사람의
 * 멤버 줄에 적는 것과 같다({@link ScheduleAccess#canChangeOwnTeamReminders}). 알림만 바꾸는 변경일 때만이고, 다른 칸과 섞이면
 * {@link #ONLY_OWN_REMINDERS}로 거절한다. 참여하지 않은 멤버는 알림도 없다. <b>근무도 자기 알림만은 바꾼다</b>(2026-10-31 사용자,
 * {@link RosterShiftWrites}) — 다른 칸이 섞이면 {@code ROSTER_SHIFT}다.
 */
@RequiredArgsConstructor
public final class ProposeChangeTool implements AgentTool {
    /** 모임 일정에 참여하지 않는다(요청받음·신청 가능·관심 없음) — 고칠 수 없다. */
    static final String NOT_A_PARTICIPANT = "NOT_A_PARTICIPANT";

    /** 참여자인데 만든 사람이 "참여자도 수정할 수 있어요"를 꺼 두었다. */
    static final String PARTICIPANT_EDITING_OFF = "PARTICIPANT_EDITING_OFF";

    /** 참여자 편집이 꺼진 참여자가 알림과 다른 칸을 함께 바꾸려 했다 — 자기 알림만은 바꿀 수 있다(알림만 다시 제안할 수 있다). */
    static final String ONLY_OWN_REMINDERS = "ONLY_OWN_REMINDERS";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_update",
            "Propose changing a schedule found earlier. Give only what changes.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to change"),
                    ToolParam.optionalText(
                            "occurrence_date", "for a repeating schedule, which day's occurrence (YYYY-MM-DD)"),
                    ToolParam.flag("whole_series", "true to change every occurrence of a repeating schedule"),
                    ToolParam.optionalText("new_title", "new title"),
                    ToolParam.optionalText("new_start", "new start, 2026-11-04T19:00"),
                    ToolParam.optionalText("new_end", "new end, 2026-11-04T20:00"),
                    ToolParam.optionalText(
                            "new_date",
                            "move to this day, keeping the time (YYYY-MM-DD, or a lunar date as said: 음력 9월 21일)"),
                    ToolParam.optionalText("new_time", "move to this time on the same day (HH:mm)"),
                    ToolParam.optionalText("new_location", "new place"),
                    ToolParam.optionalText("new_category", "move to the user's category with this name"),
                    ToolParam.optionalText("all_day", "true to make it all-day, false to give it a time"),
                    ToolParam.optionalText("repeat", "new repeat: NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: days as numbers 1=Mon .. 7=Sun"),
                    ToolParam.optionalText("repeat_until", "new last day of the repeat, 2026-12-24"),
                    ToolParam.flag("clear_repeat_until", "true to repeat with no last day"),
                    ToolParam.texts(
                            "reminders",
                            "replace the reminders, minutes before: 0, 10, 30, 60, 1440; all-day: -420 (7am), -540 (9am), "
                                    + "-720 (noon), -1080 (6pm), -1260 (9pm), 180 (9pm the day before)"),
                    ToolParam.texts("reminders_add", "reminders to add to the current ones, same values"),
                    ToolParam.flag("reminders_off", "true to turn every reminder off"),
                    ToolParam.optionalText("notes_append", "text to add to the end of the schedule's notes"),
                    ToolParam.optionalText("notes_replace", "new notes replacing the old ones"),
                    ToolParam.optionalText("color", "the schedule's own color, #RRGGBB"),
                    ToolParam.optionalText("timezone", "the schedule's time zone, IANA name like America/New_York"),
                    ToolParam.flag("clear_category", "true to take it out of its category"),
                    ToolParam.optionalText(
                            "new_kind", "change its kind: PLAIN, TODO, CHALLENGE, ANNIVERSARY or ITINERARY"),
                    ToolParam.optionalInteger("anniversary_since_year", "ANNIVERSARY: the year it first happened"),
                    ToolParam.texts("milestone_days", "ANNIVERSARY counted in days: days to be told about, 100, 1000"),
                    ToolParam.optionalText(
                            "participants_can_edit", "group schedule: true to let participants edit it, false to stop"),
                    ToolParam.integer("confidence", "0-100")),
            "변경 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;
    private final ViewSchedule viewSchedule;
    private final ScheduleMembers members;
    private final ScheduleKindChanges kinds;
    private final ResolveScheduleAccess access;
    private final OccurrenceCheck occurrences;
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
        ChangeSettings.Said said = saidOf(input);
        boolean ownReminders = said.changesOnlyReminders() && !changesScheduleFields(input);
        // 근무는 모임 일정의 편집 판단보다 먼저 — 근무표의 길을 가리킨다(READ_ONLY로 끝내지 않는다). 자기 알림만은 바꾼다(2026-10-31).
        Optional<ToolOutput> shift = desk.refusedIfShift(context, input.ref("schedule"), ownReminders);
        if (shift.isPresent()) {
            return shift.get();
        }
        Optional<String> denied =
                teamScheduleRefusal(context.principal().userId(), input.ref("schedule"), ownReminders, said);
        if (denied.isPresent()) {
            return ToolOutput.note("not_proposed", denied.get());
        }
        ZoneId zone = desk.zoneOf(context);
        ObjectNode event =
                json.createObjectNode().put("action", "UPDATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode changes = event.putObject("changes");
        input.text("new_title").ifPresent(title -> changes.put("newTitle", title));
        LocalDate today = LocalDate.now(clock.withZone(zone));
        boolean lunarStart = ProposalDesk.putLunarDate(input.text("new_start"), "new_start", today, changes);
        input.text("new_start")
                .filter(start -> !lunarStart)
                .ifPresent(start -> changes.put(
                        "startAt", ProposalDesk.timeOf(start, zone, "new_start").toString()));
        input.text("new_end")
                .ifPresent(end -> changes.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "new_end").toString()));
        if (!ProposalDesk.putLunarDate(input.text("new_date"), "new_date", today, changes)) {
            ProposalDesk.dayOf(input.text("new_date"), "new_date")
                    .ifPresent(day -> changes.put("date", day.toString()));
        }
        input.text("new_time")
                .ifPresent(time -> changes.put("timeOfDay", timeOf(time).toString()));
        input.text("new_location").ifPresent(location -> changes.put("location", location));
        input.text("new_category").ifPresent(category -> changes.put("category", category));
        input.text("all_day").ifPresent(allDay -> changes.put("allDay", Boolean.parseBoolean(allDay.strip())));
        input.text("repeat").ifPresent(repeat -> changes.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), changes);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, changes);
        if (said.saysAnything() || said.changesKind()) {
            Optional<String> refused = settingsInto(said, input.ref("schedule"), context, changes, ownReminders);
            if (refused.isPresent()) {
                return ToolOutput.note("not_proposed", refused.get());
            }
        }
        if (changes.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one thing to change");
        }
        Optional<LocalDate> occurrence = ProposalDesk.dayOf(input.text("occurrence_date"), "occurrence_date");
        boolean wholeSeries = input.bool("whole_series").orElse(false);
        Optional<ToolOutput> mismatch = occurrences.refusal(
                context, input.ref("schedule"), occurrence, wholeSeries, movesTo(changes, zone), zone);
        if (mismatch.isPresent()) {
            return mismatch.get();
        }
        return desk.propose(context, event, Optional.of(input.ref("schedule")), occurrence, wholeSeries);
    }

    /** 이 바꾸기가 회차를 옮길 날 — 새 날({@code date}) 또는 새 시작의 날. 날을 옮기지 않으면 비었다. */
    static Optional<LocalDate> movesTo(ObjectNode changes, ZoneId zone) {
        if (changes.hasNonNull("date")) {
            return Optional.of(LocalDate.parse(changes.get("date").asText()));
        }
        if (changes.hasNonNull("startAt")) {
            return Optional.of(
                    java.time.OffsetDateTime.parse(changes.get("startAt").asText())
                            .atZoneSameInstant(zone)
                            .toLocalDate());
        }
        return Optional.empty();
    }

    /**
     * 모임 일정을 이 사람이 고칠 수 없으면 그 까닭. 앱의 수정이 쓰는 판단 그대로다 — 따로 규칙을 두지 않는다. 볼 수 없는 일정은
     * {@code NOT_FOUND}이고(가르지 않는다), 모임 일정이 아니면 지금처럼 제안 규칙이 가른다. 알림만 바꾸면 참여자는 편집 자리가 없어도
     * 된다.
     */
    private Optional<String> teamScheduleRefusal(
            UUID userId, UUID scheduleId, boolean ownReminders, ChangeSettings.Said said) {
        ScheduleAccess granted;
        try {
            granted = access.of(userId, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return Optional.of("NOT_FOUND");
        }
        if (granted.teamPlace().isEmpty() || (ownReminders && granted.canChangeOwnTeamReminders())) {
            return Optional.empty();
        }
        try {
            granted.requireEdit();
            return Optional.empty();
        } catch (SchedulePermissionDeniedException refused) {
            return Optional.of(
                    switch (refused.reason()) {
                        case READ_ONLY -> ChangeSettings.READ_ONLY;
                        case CHECK_ONLY -> said.saysReminders() ? ONLY_OWN_REMINDERS : PARTICIPANT_EDITING_OFF;
                        default -> NOT_A_PARTICIPANT;
                    });
        }
    }

    /** 설정 칸을 싣는다. 이 사람이 그 일정에서 그것을 고칠 수 없으면 까닭을 돌려준다(앱보다 더 하지 않는다). */
    private Optional<String> settingsInto(
            ChangeSettings.Said said, UUID scheduleId, ToolContext context, ObjectNode changes, boolean ownReminders) {
        UUID userId = context.principal().userId();
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(userId, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return Optional.of("NOT_FOUND");
        }
        ScheduleAccess access = viewed.access();
        String kind = members.ownerCategoryTypesOf(List.of(scheduleId)).getOrDefault(scheduleId, "PLAIN");
        ChangeSettings.Target target = new ChangeSettings.Target(
                userId,
                viewed.schedule(),
                access.isOwner(),
                (access.isOwner() ? !access.readOnly() : access.canEdit())
                        || (ownReminders && access.canChangeOwnTeamReminders()),
                access.teamPlace().isPresent(),
                kind);
        return ChangeSettings.write(said, target, kinds, changes).refused();
    }

    /** 설정 밖의 칸(제목·시각·날짜·장소·종일·반복)을 말했는가. 종류는 {@link ChangeSettings.Said}가 안다. */
    private static boolean changesScheduleFields(ToolInput input) {
        return input.text("new_title").isPresent()
                || input.text("new_start").isPresent()
                || input.text("new_end").isPresent()
                || input.text("new_date").isPresent()
                || input.text("new_time").isPresent()
                || input.text("new_location").isPresent()
                || input.text("all_day").isPresent()
                || input.text("repeat").isPresent()
                || !input.texts("repeat_weekdays").isEmpty()
                || input.text("repeat_until").isPresent();
    }

    private static ChangeSettings.Said saidOf(ToolInput input) {
        return new ChangeSettings.Said(
                input.texts("reminders"),
                input.texts("reminders_add"),
                input.bool("reminders_off").orElse(false),
                input.text("notes_append").filter(text -> !text.isBlank()),
                input.text("notes_replace").filter(text -> !text.isBlank()),
                input.text("color").filter(text -> !text.isBlank()),
                input.text("timezone").filter(text -> !text.isBlank()),
                input.bool("clear_category").orElse(false),
                input.bool("clear_repeat_until").orElse(false),
                input.integer("anniversary_since_year"),
                input.texts("milestone_days"),
                input.text("new_kind").filter(text -> !text.isBlank()),
                input.text("participants_can_edit").filter(text -> !text.isBlank()),
                input.text("new_category").filter(text -> !text.isBlank()),
                input.text("repeat_until").isPresent(),
                input.text("all_day").map(value -> Boolean.parseBoolean(value.strip())));
    }

    private static LocalTime timeOf(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput("new_time must look like 16:00");
        }
    }
}

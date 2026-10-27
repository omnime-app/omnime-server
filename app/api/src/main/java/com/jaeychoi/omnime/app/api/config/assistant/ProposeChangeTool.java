package com.jaeychoi.omnime.app.api.config.assistant;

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
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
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
 */
@RequiredArgsConstructor
public final class ProposeChangeTool implements AgentTool {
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
                    ToolParam.optionalText("new_date", "move to this day, keeping the time (YYYY-MM-DD)"),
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
        ZoneId zone = desk.zoneOf(context);
        ObjectNode event =
                json.createObjectNode().put("action", "UPDATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode changes = event.putObject("changes");
        input.text("new_title").ifPresent(title -> changes.put("newTitle", title));
        input.text("new_start")
                .ifPresent(start -> changes.put(
                        "startAt", ProposalDesk.timeOf(start, zone, "new_start").toString()));
        input.text("new_end")
                .ifPresent(end -> changes.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "new_end").toString()));
        ProposalDesk.dayOf(input.text("new_date"), "new_date").ifPresent(day -> changes.put("date", day.toString()));
        input.text("new_time")
                .ifPresent(time -> changes.put("timeOfDay", timeOf(time).toString()));
        input.text("new_location").ifPresent(location -> changes.put("location", location));
        input.text("new_category").ifPresent(category -> changes.put("category", category));
        input.text("all_day").ifPresent(allDay -> changes.put("allDay", Boolean.parseBoolean(allDay.strip())));
        input.text("repeat").ifPresent(repeat -> changes.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), changes);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, changes);
        ChangeSettings.Said said = saidOf(input);
        if (said.saysAnything() || said.changesKind()) {
            Optional<String> refused = settingsInto(said, input.ref("schedule"), context, changes);
            if (refused.isPresent()) {
                return ToolOutput.note("not_proposed", refused.get());
            }
        }
        if (changes.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one thing to change");
        }
        return desk.propose(
                context,
                event,
                Optional.of(input.ref("schedule")),
                ProposalDesk.dayOf(input.text("occurrence_date"), "occurrence_date"),
                input.bool("whole_series").orElse(false));
    }

    /** 설정 칸을 싣는다. 이 사람이 그 일정에서 그것을 고칠 수 없으면 까닭을 돌려준다(앱보다 더 하지 않는다). */
    private Optional<String> settingsInto(
            ChangeSettings.Said said, UUID scheduleId, ToolContext context, ObjectNode changes) {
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
                access.isOwner() ? !access.readOnly() : access.canEdit(),
                access.teamPlace().isPresent(),
                kind);
        return ChangeSettings.write(said, target, kinds, changes).refused();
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

package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 일정 하나 자세히 — 앱의 일정 상세와 같은 권한 검사({@link ViewSchedule#view})와 같은 가림을 쓴다. 남이 글을 쓴 일정이면(메모·하위 작업 이름까지 실린다)
 * 턴을 오염시킨다({@link ScheduleFields#othersTextIfAny}).
 */
@RequiredArgsConstructor
public final class GetScheduleTool implements AgentTool {
    static final int MAX_DESCRIPTION = 400;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_schedule",
            "Open one schedule found earlier: its kind, description, sub-tasks (TODO), whether the user can edit it, "
                    + "how it repeats, and its reminders.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to open")),
            "일정 여는 중");

    private final ViewSchedule viewSchedule;
    private final UserTimezoneResolver timezones;
    private final ScheduleMembers members;
    private final ListScheduleSteps listScheduleSteps;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(context.principal().userId(), input.ref("schedule"));
        } catch (ScheduleNotFoundException hidden) {
            throw ToolRejectedException.notFound();
        }
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        Schedule seen = viewed.hidden().applyTo(viewed.schedule());
        ToolEntity summary = ScheduleFields.of(seen, zone);
        Map<String, Object> fields = new LinkedHashMap<>(summary.fields());
        // 근무의 메모는 근무표를 짠 사람의 글이라 싣지 않는다(ScheduleFields#withoutFreeText).
        if (!ScheduleFields.withoutFreeText(seen)
                && seen.description() != null
                && !seen.description().isBlank()) {
            String description = seen.description().strip();
            fields.put(
                    "description",
                    description.length() > MAX_DESCRIPTION
                            ? description.substring(0, MAX_DESCRIPTION) + "…"
                            : description);
        }
        String kind = members.ownerCategoryTypesOf(List.of(seen.id())).getOrDefault(seen.id(), "PLAIN");
        fields.put("kind", kind);
        // 하위 작업은 이름과 끝냈는지만 — 줄은 이름으로 가리켜 고친다(propose_steps). 가린 칸이면 싣지 않는다.
        List<Map<String, Object>> steps =
                viewed.hidden().applyToSteps(listScheduleSteps.forSchedule(seen.id())).stream()
                        .map(step -> {
                            Map<String, Object> line = new LinkedHashMap<>();
                            line.put("name", step.title());
                            line.put("done", step.doneAt() != null);
                            return line;
                        })
                        .toList();
        if (!steps.isEmpty()) {
            fields.put("steps", steps);
        }
        fields.put("repeat", seen.recurrence().name());
        // 알림은 이 사람의 것(분 전) — "하나 더"·"빼 줘"가 지금 목록을 본다.
        fields.put("reminders", seen.reminderMinutesBeforeList());
        fields.put("can_edit", viewed.access().canEdit());
        fields.put("mine", viewed.access().isOwner());
        fields.put("people", viewed.memberCount());
        return ScheduleFields.othersTextIfAny(
                ToolOutput.of(List.of(new ToolEntity(AssistantKinds.SCHEDULE, seen.id(), fields))),
                members,
                context.principal().userId());
    }
}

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
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/** 일정 하나 자세히 — 앱의 일정 상세와 같은 권한 검사({@link ViewSchedule#view})와 같은 가림을 쓴다. */
@RequiredArgsConstructor
public final class GetScheduleTool implements AgentTool {
    static final int MAX_DESCRIPTION = 400;

    private static final ToolSpec SPEC = new ToolSpec(
            "get_schedule",
            "Open one schedule found earlier: its description, whether the user can edit it, and how it repeats.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to open")),
            "일정 여는 중");

    private final ViewSchedule viewSchedule;
    private final UserTimezoneResolver timezones;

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
        if (seen.description() != null && !seen.description().isBlank()) {
            String description = seen.description().strip();
            fields.put(
                    "description",
                    description.length() > MAX_DESCRIPTION
                            ? description.substring(0, MAX_DESCRIPTION) + "…"
                            : description);
        }
        fields.put("repeat", seen.recurrence().name());
        fields.put("can_edit", viewed.access().canEdit());
        fields.put("mine", viewed.access().isOwner());
        fields.put("people", viewed.memberCount());
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.SCHEDULE, seen.id(), fields)));
    }
}

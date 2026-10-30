package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleDismissNotAllowedException;

import lombok.RequiredArgsConstructor;

/**
 * 신청할 수 있는 모임 일정을 내 목록에서 숨기거나 다시 보이기("관심 없음"). 나만 보는 목록의 표시라 남에게 닿지 않고 되돌릴 수 있어 바로 한다 —
 * 앱의 [관심 없음]과 같은 {@link DismissTeamSchedule}이다.
 */
@RequiredArgsConstructor
public final class SetTeamScheduleHiddenTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "set_team_schedule_hidden",
            "Hide a group schedule the user could ask to join from their list, or show a hidden one again.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the group schedule"),
                    ToolParam.flag("hidden", "true to hide, false to show again")),
            "모임 일정 숨기는 중");

    private final DismissTeamSchedule dismissTeamSchedule;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ToolOutput> refused = AutoApply.refusedWhenTainted(context, "not_changed");
        if (refused.isPresent()) {
            return refused.get();
        }
        boolean hide = input.bool("hidden").orElse(true);
        try {
            if (hide) {
                dismissTeamSchedule.dismiss(context.principal().userId(), input.ref("schedule"));
            } else {
                dismissTeamSchedule.undismiss(context.principal().userId(), input.ref("schedule"));
            }
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_changed", "NOT_FOUND");
        } catch (TeamScheduleDismissNotAllowedException notApplicable) {
            return ToolOutput.note("not_changed", "ONLY_SCHEDULES_YOU_CAN_ASK_TO_JOIN");
        }
        return ToolOutput.note(hide ? "hidden" : "shown_again", true);
    }
}

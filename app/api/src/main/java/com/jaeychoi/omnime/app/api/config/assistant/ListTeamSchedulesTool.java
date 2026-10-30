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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 목록 — 앱의 모임 일정 탭과 같은 {@link ListTeamSchedules}다. 내 자리(주인·참여·요청 받음·못 감·신청 가능·신청함), 들어온 신청 수,
 * 내가 숨긴 일정인지가 함께 간다.
 */
@RequiredArgsConstructor
public final class ListTeamSchedulesTool implements AgentTool {
    static final int PAGE = 20;

    private static final ToolSpec SPEC = new ToolSpec(
            "list_team_schedules",
            "List a group's schedules with the user's place in each (CREATOR, PARTICIPANT, INVITED, DECLINED, CAN_APPLY, "
                    + "APPLIED), pending join requests, and whether the user hid it.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.flag("past", "true for past schedules instead of upcoming")),
            "모임 일정 보는 중");

    private final ListTeamSchedules listTeamSchedules;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 다른 사람이 지은 이름·제목·닉네임을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        var me = context.principal().userId();
        TeamScheduleScope scope =
                input.bool("past").orElse(false) ? TeamScheduleScope.PAST : TeamScheduleScope.UPCOMING;
        List<TeamScheduleRow> rows;
        try {
            rows = listTeamSchedules
                    .list(me, input.ref("team"), scope, null, PAGE)
                    .content();
        } catch (TeamUnavailableException hidden) {
            return ToolOutput.note("not_shown", "NOT_FOUND");
        }
        ZoneId zone = timezones.timezoneOf(me);
        return ToolOutput.of(rows.stream()
                .map(row -> {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    fields.put("title", row.schedule().title());
                    fields.put(
                            "start",
                            row.schedule()
                                    .startAt()
                                    .atZoneSameInstant(zone)
                                    .toLocalDateTime()
                                    .toString());
                    fields.put(
                            "kind",
                            row.categoryType() == null
                                    ? "PLAIN"
                                    : row.categoryType().name());
                    fields.put(
                            "my_place",
                            row.myPlace() == null ? null : row.myPlace().name());
                    fields.put("participants", row.participantCount());
                    if (row.pendingApplications() != null) {
                        fields.put("join_requests", row.pendingApplications());
                    }
                    fields.put("hidden", row.dismissed());
                    return new ToolEntity(
                            AssistantKinds.SCHEDULE, row.schedule().id(), fields);
                })
                .toList());
    }
}

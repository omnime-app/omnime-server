package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListTeamTimePolls;

import lombok.RequiredArgsConstructor;

/** 모임의 일정 조율 목록 — 앱의 모임 조율 목록과 같은 {@link ListTeamTimePolls}다. 만든 사람의 이름은 싣지 않는다(답할 때 쓸 일이 없다). */
@RequiredArgsConstructor
public final class ListTimePollsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_time_polls",
            "List a group's time polls (일정 조율): title, status, deadline, how many answered, and whether the user "
                    + "answered or made it.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the group")),
            "일정 조율 보는 중");

    private final ListTeamTimePolls listTeamTimePolls;
    private final PollDesk desk;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        List<TimePollRow> rows;
        try {
            rows = listTeamTimePolls.list(me, input.ref("team"));
        } catch (TeamUnavailableException hidden) {
            return ToolOutput.note("not_shown", "NOT_FOUND");
        }
        ZoneId zone = desk.zoneOf(context);
        // 남이 만든 조율의 제목만 남의 글이다(TurnTaint) — 내가 만든 것·수·상태는 아니다.
        List<String> others = rows.stream()
                .filter(row -> !me.equals(row.poll().createdBy()))
                .map(row -> row.poll().title())
                .toList();
        return ToolOutput.of(rows.stream()
                        .map(row -> {
                            Map<String, Object> fields = new LinkedHashMap<>();
                            fields.put("title", row.poll().title());
                            fields.put("status", row.poll().status().name());
                            fields.put("unit", row.poll().unit().name());
                            if (row.poll().deadlineAt() != null) {
                                fields.put(
                                        "deadline",
                                        row.poll()
                                                .deadlineAt()
                                                .atZone(zone)
                                                .toLocalDateTime()
                                                .toString());
                            }
                            fields.put("answered", row.answeredCount() + "/" + row.memberCount());
                            fields.put(
                                    "i_answered", row.myAnswer() != null && row.myAnswer() != TimePollAnswer.PENDING);
                            fields.put("i_made_it", me.equals(row.poll().createdBy()));
                            return new ToolEntity(
                                    AssistantKinds.POLL, row.poll().id(), fields);
                        })
                        .toList())
                .withOthersText(context, others);
    }
}

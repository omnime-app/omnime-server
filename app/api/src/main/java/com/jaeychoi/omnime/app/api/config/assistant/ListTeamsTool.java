package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.team.view.ListMyTeams;

import lombok.RequiredArgsConstructor;

/** 내가 속한 모임 — 앱의 모임 목록과 같은 조회다. */
@RequiredArgsConstructor
public final class ListTeamsTool implements AgentTool {
    private static final ToolSpec SPEC =
            new ToolSpec("list_teams", "List the groups (모임) the user belongs to.", List.of(), "모임 보는 중");

    private final ListMyTeams listMyTeams;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        var details = listMyTeams.list(context.principal().userId()).teams();
        List<ToolEntity> teams = details.stream()
                .map(detail -> {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    fields.put(
                            "name",
                            detail.team().name() == null ? "" : detail.team().name());
                    fields.put("members", detail.memberCount());
                    fields.put("i_lead", detail.isOwner());
                    return new ToolEntity(AssistantKinds.TEAM, detail.team().id(), fields);
                })
                .toList();
        ToolOutput output = ToolOutput.of(teams);
        // 내가 모임장이 아닌 모임의 이름은 남이 지은 글이다 — 턴을 오염시킨다(TurnTaint). 사람이 말한 그대로의 이름이면 새로 읽은 것이 없다.
        return output.withOthersText(
                context,
                details.stream()
                        .filter(detail -> !detail.isOwner())
                        .map(detail -> detail.team().name())
                        .toList());
    }
}

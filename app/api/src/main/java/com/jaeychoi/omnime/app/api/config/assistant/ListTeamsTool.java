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
        List<ToolEntity> teams = listMyTeams.list(context.principal().userId()).teams().stream()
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
        return ToolOutput.of(teams);
    }
}

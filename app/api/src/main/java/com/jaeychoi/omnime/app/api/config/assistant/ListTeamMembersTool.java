package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeamMembers;

import lombok.RequiredArgsConstructor;

/**
 * 모임 멤버의 이름 — 나와 차단 사이는 빼고(지금 @모임 만들기가 쓰는 {@link AskedTeamMembers}와 같다). 사람은 참조가 아니라 이름으로만
 * 준다. 함께할 사람을 고를 때도 이름으로 받고, 이름을 사람에 맞추는 일은 서버가 한다.
 */
@RequiredArgsConstructor
public final class ListTeamMembersTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_team_members",
            "List the other members' names in one of the user's groups.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the group")),
            "모임 멤버 보는 중");

    private final AskedTeamMembers members;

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
        List<String> names = members.of(context.principal().userId(), input.ref("team")).stream()
                .map(AskedTeamMembers.Member::nickname)
                .toList();
        return new ToolOutput(List.of(), Map.of("members", names));
    }
}

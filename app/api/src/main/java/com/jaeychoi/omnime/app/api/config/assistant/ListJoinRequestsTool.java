package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.team.join.ListJoinRequests;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

import lombok.RequiredArgsConstructor;

/** 기다리는 가입 신청 — 모임장만, 앱의 신청 목록과 같은 조회다. 사람은 이름으로만 준다. */
@RequiredArgsConstructor
public final class ListJoinRequestsTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_join_requests",
            "List the names of people waiting to join a group. Only the group leader can.",
            List.of(ToolParam.ref("team", AssistantKinds.TEAM, "the group")),
            "가입 신청 보는 중");

    private final TeamDesk desk;
    private final ListJoinRequests listJoinRequests;
    private final ScheduleMembers people;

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
        UUID teamId = input.ref("team");
        if (desk.owned(context, teamId).isEmpty()) {
            return ToolOutput.note("not_listed", TeamDesk.NOT_OWNER);
        }
        List<TeamJoinRequest> requests =
                listJoinRequests.list(context.principal().userId(), teamId);
        Map<UUID, String> names = people.nicknamesOf(
                requests.stream().map(TeamJoinRequest::userId).toList());
        List<String> waiting = requests.stream()
                .map(request -> names.getOrDefault(request.userId(), ""))
                .filter(name -> !name.isBlank())
                .toList();
        return new ToolOutput(List.of(), Map.of("waiting", waiting));
    }
}

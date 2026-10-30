package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharedMember;

import lombok.RequiredArgsConstructor;

/**
 * 내 일정의 공유 — 함께하는 사람의 이름과 자리, 켜진 링크의 수와 자리. 링크 주소는 싣지 않는다(모델이 남에게 옮길 거리가 없게). 사람의
 * id도 가지 않는다 — 카드 도구가 이름을 서버에서 맞춘다.
 */
@RequiredArgsConstructor
public final class ListSharingTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_sharing",
            "Show who a personal schedule of the user is shared with (name and role) and its open invite links.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule")),
            "공유 보는 중");

    private final ShareDesk desk;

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
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_shown", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ToolOutput.note("not_shown", ShareDesk.TEAM_SCHEDULE);
        }
        Map<UUID, ScheduleRole> roles = new LinkedHashMap<>();
        for (SharedMember person : owned.sharing().people()) {
            roles.put(person.userId(), person.role());
        }
        List<Map<String, Object>> people = owned.others().entrySet().stream()
                .map(person -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", person.getValue());
                    row.put("role", ShareDesk.labelOf(roles.get(person.getKey())));
                    return row;
                })
                .toList();
        List<String> links = owned.sharing().links().stream()
                .map(link -> ShareDesk.labelOf(link.link().role()))
                .toList();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", owned.title());
        fields.put("people", people);
        fields.put("open_links", links);
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.SCHEDULE, owned.scheduleId(), fields)));
    }
}

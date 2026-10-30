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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;

import lombok.RequiredArgsConstructor;

/** 나에게 열린 모임 일정 참여 요청 — AI 탭의 참여 답 카드가 고르는 것과 같은 목록이다. */
@RequiredArgsConstructor
public final class ListOpenInvitesTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_open_invites",
            "List group schedules the user was invited to and can still answer (join or decline).",
            List.of(),
            "참여 요청 보는 중");

    private final OpenInvites openInvites;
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
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        List<ToolEntity> invites = openInvites.of(context.principal().userId()).stream()
                .map(invite -> {
                    Map<String, Object> fields = new LinkedHashMap<>();
                    fields.put("title", invite.title() == null ? "" : invite.title());
                    ScheduleFields.when(fields, invite.startAt(), null, invite.allDay(), zone);
                    fields.put("group", invite.teamName() == null ? "" : invite.teamName());
                    return new ToolEntity(AssistantKinds.INVITE, invite.scheduleId(), fields);
                })
                .toList();
        return ToolOutput.of(invites);
    }
}

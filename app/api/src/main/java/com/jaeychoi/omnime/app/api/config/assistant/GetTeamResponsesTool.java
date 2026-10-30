package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamResponder;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정의 답 현황("토요일 러닝 누가 와?") — 앱의 응답 현황과 같은 {@link ViewTeamScheduleResponses}다. 그 화면은 일정 주인만 보고, 들어온
 * 신청도 주인만 본다. 이름만 가고 나와 차단 사이인 사람은 빠진다.
 */
@RequiredArgsConstructor
public final class GetTeamResponsesTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_team_responses",
            "Who is joining, declined, has not answered, or asked to join a group schedule. Only for its creator.",
            List.of(ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the group schedule")),
            "답 현황 보는 중");

    private final ViewTeamScheduleResponses responses;
    private final BlockedPeople blockedPeople;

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
        UUID me = context.principal().userId();
        UUID scheduleId = input.ref("schedule");
        TeamScheduleResponses found;
        List<TeamResponder> applicants;
        try {
            found = responses.responses(me, scheduleId);
            applicants = responses.applications(me, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_shown", "NOT_FOUND");
        } catch (SchedulePermissionDeniedException notOwner) {
            return ToolOutput.note("not_shown", "ONLY_THE_SCHEDULE_CREATOR_SEES_RESPONSES");
        }
        Set<UUID> blocked = blockedPeople.of(me);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("joining", namesOf(found.participants(), blocked));
        fields.put("waiting_for_answer", namesOf(found.pending(), blocked));
        fields.put("declined", namesOf(found.declined(), blocked));
        fields.put("no_response", namesOf(found.noResponse(), blocked));
        fields.put("asked_to_join", namesOf(applicants, blocked));
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.SCHEDULE, scheduleId, fields)));
    }

    static List<String> namesOf(List<TeamResponder> people, Set<UUID> blocked) {
        return people == null
                ? List.of()
                : people.stream()
                        .filter(person -> !blocked.contains(person.userId()))
                        .map(person -> person.name() == null ? "" : person.name())
                        .toList();
    }
}

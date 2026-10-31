package com.jaeychoi.omnime.app.api.e2e;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

/**
 * 모임 연동 E2E의 에이전트 대역 — 이 시험이 보는 것은 모델이 아니라 연동 → 잡 → 제안 → 처리라서, 해석 길의 대역(새 일정 하나, 확신 0.95)과
 * 같은 일을 에이전트 모양으로 한다. 도구를 한 번 부르고, 결과가 돌아오면 말로 끝낸다.
 *
 * <ul>
 *   <li>메신저·일정 에이전트: "프로젝트 회의" 새 일정 제안
 *   <li>안내: 고른 모임({@code [t1]})이 있으면 모임 에이전트에게, 없으면 일정 에이전트에게 맡긴다
 *   <li>모임 에이전트: 고른 모임에 같은 새 일정
 * </ul>
 */
final class CannedAgentModel implements AgentModel {
    private static final Pattern PICKED_TEAM = Pattern.compile("\\[(t\\d+)]");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        AgentMessage last = request.messages().getLast();
        if (last.role() == AgentMessage.Role.TOOL) {
            return AgentModelReply.answer("프로젝트 회의를 제안했어요.");
        }
        String said = request.messages().stream()
                .filter(message -> message.role() == AgentMessage.Role.USER)
                .map(AgentMessage::text)
                .reduce("", (left, right) -> left + "\n" + right);
        Matcher team = PICKED_TEAM.matcher(said);
        ObjectNode meeting = JSON.createObjectNode()
                .put("title", "프로젝트 회의")
                .put("start", "2026-11-12T15:00")
                .put("end", "2026-11-12T16:00")
                .put("confidence", 95);
        return switch (request.agentKey()) {
            case "guide" -> call(
                    team.find() ? "ask_team" : "ask_schedule",
                    JSON.createObjectNode().put("task", said.strip()));
            case "team" -> team.find() ? call("propose_team_event", meeting.put("team", team.group(1))) : done();
            case "messenger" -> call("propose_create", meeting);
            default -> call("propose_creates", items(meeting));
        };
    }

    /** 일정 에이전트는 새 일정을 여럿 받는 도구로 낸다 — 하나여도 항목 하나짜리 목록이다. */
    private static ObjectNode items(ObjectNode schedule) {
        ObjectNode arguments = JSON.createObjectNode();
        arguments.putArray("items").add(schedule);
        return arguments;
    }

    private static AgentModelReply call(String tool, ObjectNode arguments) {
        return AgentModelReply.calls(new ToolCall(UUID.randomUUID().toString(), tool, arguments));
    }

    private static AgentModelReply done() {
        return AgentModelReply.answer("");
    }
}

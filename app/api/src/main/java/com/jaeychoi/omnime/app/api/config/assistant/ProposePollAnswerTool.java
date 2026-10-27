package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;

import lombok.RequiredArgsConstructor;

/**
 * 일정 조율 답 카드("27~29일 돼", "다 안 돼"). 말한 덩어리를 그 조율의 후보 날짜·시간 안의 칸으로 서버가 바꾸고, 사람이 카드에서 보고 보낸다
 * (설계 2026-10-23 — 내 답은 답 카드 한 번). 카드에서 칸을 고쳐 칠하면 그 답이 확인 요청의 {@code myAnswer}로 온다. 답은 앱처럼 통째로
 * 갈아 끼운다.
 */
@RequiredArgsConstructor
public final class ProposePollAnswerTool implements AgentTool, ActionHandler {
    static final String KIND = "poll_answer";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_poll_answer",
            "Propose the user's answer to a group time poll from what they said. The user checks it on a card and sends it. "
                    + "The answer replaces any earlier one.",
            List.of(
                    ToolParam.ref("poll", AssistantKinds.POLL, "the time poll"),
                    ToolParam.texts(
                            "my_times",
                            "times the user said they are free: 2026-11-07T14:00/18:00 for TIME, 2026-11-07 for DAY"),
                    ToolParam.flag("none", "true when the user said no time works")),
            "조율 답 준비 중");

    private final Supplier<PendingActions> actions;
    private final PollDesk desk;
    private final AnswerTimePoll answerTimePoll;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<TimePollView> found = desk.view(context, input.ref("poll"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        TimePoll poll = found.get().poll();
        if (poll.status() != TimePollStatus.OPEN) {
            return ToolOutput.note("not_proposed", "POLL_NOT_OPEN");
        }
        boolean none = input.bool("none").orElse(false);
        List<TimePollCell> cells = none
                ? List.of()
                : ProposeTimePollTool.cellsOf(
                        input.texts("my_times"),
                        poll.unit(),
                        PollDesk.candidatesOf(poll),
                        poll.windowStart(),
                        poll.windowEnd(),
                        poll.timezone());
        if (!none && cells.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SAID_TIME_IS_A_CANDIDATE");
        }
        ObjectNode answer =
                none ? json.createObjectNode().put("none", true) : ProposeTimePollTool.answerJson(json, cells);
        ObjectNode payload = json.createObjectNode().put("poll", poll.id().toString());
        payload.set("myAnswer", answer);
        payload.putObject("shown")
                .put("pollId", poll.id().toString())
                .put("title", poll.title())
                .put("unit", poll.unit().name())
                .set("myAnswer", answer.deepCopy());
        String summary = "‘" + ActionCards.clipped(poll.title()) + "’ 조율에 " + (none ? "되는 때가 없다고 답해요" : "내 되는 때를 보내요");
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        JsonNode answer = input.has("myAnswer") ? input.get("myAnswer") : payload.path("myAnswer");
        answerTimePoll.answer(
                userId, UUID.fromString(payload.path("poll").asText()), ProposeTimePollTool.replyOf(answer));
        return Optional.empty();
    }
}

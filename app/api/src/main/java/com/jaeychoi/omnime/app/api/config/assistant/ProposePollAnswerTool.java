package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAnswerChangedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RestoreTimePollAnswer;

import lombok.RequiredArgsConstructor;

/**
 * 일정 조율 답 카드("27~29일 돼", "다 안 돼"). 말한 덩어리를 그 조율의 후보 날짜·시간 안의 칸으로 서버가 바꾸고, 사람이 카드에서 보고 보낸다
 * (설계 2026-10-23 — 내 답은 답 카드 한 번). 카드에서 칸을 고쳐 칠하면 그 답이 확인 요청의 {@code myAnswer}로 온다. 답은 앱처럼 통째로
 * 갈아 끼운다.
 *
 * <p>자동 모드에서 확신이 하한을 넘으면 카드 없이 바로 보낸다({@link AutoApply}). 다만 둘은 확신과 상관없이 늘 카드다 — <b>이 답이 마지막
 * 답</b>이면(답하면 조율이 마감되고 만든 사람에게 "모두 답했어요"가 가서 되돌릴 수 없다 — 투표를 잠근 뒤에 본다, {@link #executeNow}),
 * <b>말을 칸으로 옮긴 것이 흐릿하면</b>({@link PollAnswerClarity}). 되돌리기는 앞의 답으로, 처음 답이었으면 답을 거둔다
 * ({@link RestoreTimePollAnswer}) — 그사이 다시 답했으면 되돌리지 않는다.
 */
@RequiredArgsConstructor
public final class ProposePollAnswerTool implements AgentTool, ActionHandler {
    static final String KIND = "poll_answer";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_poll_answer",
            "Send the user's answer to a group time poll from what they said. Sent right away when the user's settings"
                    + " allow it; otherwise the user checks it on a card and sends it. The answer replaces any earlier one.",
            List.of(
                    ToolParam.ref("poll", AssistantKinds.POLL, "the time poll"),
                    ToolParam.texts(
                            "my_times",
                            "times the user said they are free: 2026-11-07T14:00/18:00 for TIME, 2026-11-07 for DAY"),
                    ToolParam.flag("none", "true when the user said no time works"),
                    AutoApply.CONFIDENCE),
            "조율 답 준비 중");

    private final Supplier<PendingActions> actions;
    private final PollDesk desk;
    private final AnswerTimePoll answerTimePoll;
    private final RestoreTimePollAnswer restoreTimePollAnswer;
    private final ObjectMapper json;
    private final AutoApply autoApply;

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
        List<String> said = none ? List.of() : input.texts("my_times");
        List<TimePollCell> cells = cellsOf(said, poll);
        if (!none && cells.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SAID_TIME_IS_A_CANDIDATE");
        }
        // 말한 때마다 따로 옮겨 칸이 되지 못한 것을 센다 — 일부만 칸이 되었으면 말한 것과 다른 답이다.
        int dropped = (int) said.stream()
                .filter(chunk -> cellsOf(List.of(chunk), poll).isEmpty())
                .count();
        ObjectNode answer =
                none ? json.createObjectNode().put("none", true) : ProposeTimePollTool.answerJson(json, cells);
        ObjectNode payload = json.createObjectNode().put("poll", poll.id().toString());
        payload.set("myAnswer", answer);
        ObjectNode shown = payload.putObject("shown")
                .put("pollId", poll.id().toString())
                .put("teamId", poll.teamId().toString())
                .put("title", poll.title())
                .put("unit", poll.unit().name());
        shown.set("myAnswer", answer.deepCopy());
        ObjectNode answering = ActionCards.screen("time_poll_answer")
                .put("teamId", poll.teamId().toString())
                .put("pollId", poll.id().toString());
        ObjectNode prefill = ActionCards.prefill();
        prefill.set("answer", answer.deepCopy());
        ActionCards.entry(shown, answering, ActionCards.edit(answering, prefill));
        String head = "‘" + ActionCards.clipped(poll.title()) + "’ 조율에 ";
        String summary = head + (none ? "되는 때가 없다고 답해요" : "내 되는 때를 보내요");
        String doneSummary = head + (none ? "되는 때가 없다고 답했어요" : "내 되는 때를 보냈어요");
        List<LocalDate> candidates = PollDesk.candidatesOf(poll);
        boolean unclear = !none
                && (PollAnswerClarity.unclear(context.turnText(), candidates, poll.unit(), dropped)
                        || PollAnswerClarity.slotsUnclear(
                                context.turnText(),
                                said,
                                candidates,
                                poll.unit(),
                                poll.windowStart(),
                                poll.windowEnd()));
        if (unclear) {
            return ActionCards.offer(actions.get(), context, KIND, payload, summary);
        }
        return autoApply.offer(
                actions.get(), context, KIND, payload, summary, doneSummary, AutoApply.confidenceOf(input));
    }

    private static List<TimePollCell> cellsOf(List<String> said, TimePoll poll) {
        if (said.isEmpty()) {
            return List.of();
        }
        return ProposeTimePollTool.cellsOf(
                said, poll.unit(), PollDesk.candidatesOf(poll), poll.windowStart(), poll.windowEnd(), poll.timezone());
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

    /**
     * 바로 보내는 답은 <b>마지막 답이면 보내지 않는다</b> — 마지막인지는 투표를 잠근 뒤에 본다({@link AnswerTimePoll#answerUnlessLast}). 걸리면
     * 아무것도 쓰지 않았으니 기다리는 카드가 된다.
     */
    @Override
    public Optional<JsonNode> executeNow(UUID userId, JsonNode payload) {
        answerTimePoll.answerUnlessLast(
                userId,
                UUID.fromString(payload.path("poll").asText()),
                ProposeTimePollTool.replyOf(payload.path("myAnswer")));
        return Optional.empty();
    }

    /**
     * 보내기 직전의 내 답 — 처음이면 {@code {"before":null}}, 있으면 답 모양 그대로. 투표를 볼 수 없으면 실행도 걸리니 재료를 만들지 않는다
     * (그러면 바로 하지 않고 카드가 된다).
     */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        TimePollView view = desk.viewAs(
                        userId, UUID.fromString(payload.path("poll").asText()))
                .orElseThrow(() -> new IllegalStateException("time poll is not visible"));
        ObjectNode undo = json.createObjectNode();
        if (view.me().pending()) {
            undo.putNull("before");
        } else if (view.me().answer() == TimePollAnswer.NONE) {
            undo.set("before", json.createObjectNode().put("none", true));
        } else {
            undo.set("before", ProposeTimePollTool.answerJson(json, view.myCells()));
        }
        return Optional.of(undo);
    }

    /** 지금 내 답이 Omni가 보낸 답일 때만 돌린다 — 그사이 다시 답했으면 그 답을 덮지 않고 되돌릴 수 없다고 답한다. */
    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        JsonNode before = undo.path("before");
        try {
            restoreTimePollAnswer.restore(
                    userId,
                    UUID.fromString(payload.path("poll").asText()),
                    ProposeTimePollTool.replyOf(payload.path("myAnswer")),
                    before.isObject() ? Optional.of(ProposeTimePollTool.replyOf(before)) : Optional.empty());
        } catch (TimePollAnswerChangedException changed) {
            throw new ActionNoLongerReversibleException("the answer was changed since");
        }
    }
}

package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollView;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CancelTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CloseTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.DecideTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RemindTimePoll;

import lombok.RequiredArgsConstructor;

/**
 * 일정 조율 관리 카드 — 마감·다시 알림·확정·지우기. 만든 사람만 할 수 있고(앱과 같다), 다시 알림·확정은 멤버에게 알림이 가서 언제나 사람이
 * 누른다. 확정의 시각은 앱처럼 후보 안이어야 하며 그 검사는 {@link DecideTimePoll}이 한다.
 */
@RequiredArgsConstructor
public final class ProposePollActionTool implements AgentTool, ActionHandler {
    static final String KIND = "poll_action";
    private static final Set<String> ACTIONS = Set.of("CLOSE", "REMIND", "DECIDE", "CANCEL");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_poll_action",
            "Propose managing a time poll the user made: CLOSE (stop collecting), REMIND (nudge who has not answered), "
                    + "DECIDE (fix the time and make the group schedule) or CANCEL (delete the poll). The user confirms it on a card.",
            List.of(
                    ToolParam.ref("poll", AssistantKinds.POLL, "the time poll"),
                    ToolParam.text("action", "CLOSE, REMIND, DECIDE or CANCEL"),
                    ToolParam.optionalText("start", "DECIDE only: 2026-11-07T19:00 for TIME, 2026-11-07 for DAY")),
            "일정 조율 관리 준비 중");

    private final Supplier<PendingActions> actions;
    private final PollDesk desk;
    private final CloseTimePoll closeTimePoll;
    private final RemindTimePoll remindTimePoll;
    private final DecideTimePoll decideTimePoll;
    private final CancelTimePoll cancelTimePoll;
    private final ObjectMapper json;
    private final Clock clock;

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
        String action = input.requireText("action").strip().toUpperCase(Locale.ROOT);
        if (!ACTIONS.contains(action)) {
            throw ToolRejectedException.invalidInput("action must be CLOSE, REMIND, DECIDE or CANCEL");
        }
        Optional<TimePollView> found = desk.view(context, input.ref("poll"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        TimePoll poll = found.get().poll();
        if (!context.principal().userId().equals(poll.createdBy())) {
            return ToolOutput.note("not_proposed", "NOT_POLL_OWNER");
        }
        Optional<String> refused = refusalOf(poll, action);
        if (refused.isPresent()) {
            return ToolOutput.note("not_proposed", refused.get());
        }
        ObjectNode payload =
                json.createObjectNode().put("poll", poll.id().toString()).put("action", action);
        String when = "";
        if (action.equals("DECIDE")) {
            String start =
                    input.text("start").orElseThrow(() -> ToolRejectedException.invalidInput("DECIDE needs start"));
            if (poll.unit() == TimePollUnit.DAY) {
                LocalDate day = ProposalDesk.dayOf(Optional.of(start), "start").orElseThrow();
                payload.put("startDay", day.toString());
                when = day.toString();
            } else {
                LocalDateTime at;
                try {
                    at = LocalDateTime.parse(start);
                } catch (DateTimeParseException wrong) {
                    throw ToolRejectedException.invalidInput("start must look like 2026-11-07T19:00");
                }
                payload.put(
                        "startAt", at.atZone(poll.timezone()).toOffsetDateTime().toString());
                when = at.toString().replace('T', ' ');
            }
        }
        ObjectNode manage = ActionCards.screen("time_poll_manage")
                .put("teamId", poll.teamId().toString())
                .put("pollId", poll.id().toString());
        // 정하기만 고칠 값(정할 때)이 있다 — 직접 고르기에 그 때를 채워 연다. 마감·다시 알리기·지우기는 정하는 카드다.
        ObjectNode decide = null;
        if (action.equals("DECIDE")) {
            ObjectNode slot = ActionCards.prefill();
            if (payload.has("startDay")) {
                slot.put("startDay", payload.path("startDay").asText());
            } else {
                slot.put("startAt", payload.path("startAt").asText());
            }
            decide = ActionCards.edit(manage, slot);
        }
        ActionCards.entry(
                payload.putObject("shown")
                        .put("pollId", poll.id().toString())
                        .put("teamId", poll.teamId().toString())
                        .put("title", poll.title())
                        .put("action", action)
                        .put("when", when),
                manage,
                decide);
        String title = "‘" + ActionCards.clipped(poll.title()) + "’ 조율";
        String summary =
                switch (action) {
                    case "CLOSE" -> title + "을 마감해요";
                    case "REMIND" -> title + " 답을 다시 부탁해요";
                    case "DECIDE" -> title + "을 " + when + "로 정해요";
                    default -> title + "을 지워요";
                };
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    /**
     * 앱과 같은 상태 규칙(OwnedTimePoll) — 정한 조율은 아무것도, 마감·다시 알리기는 모으는 중일 때만(다시 알리기는 하루 한 번), 정하기는
     * 마감한 뒤, 지우기는 모으는 중이거나 마감일 때만. 누를 때 잠근 뒤 다시 본다.
     */
    private Optional<String> refusalOf(TimePoll poll, String action) {
        if (poll.status() == TimePollStatus.DECIDED) {
            return Optional.of("POLL_ALREADY_DECIDED");
        }
        boolean live = poll.status() == TimePollStatus.OPEN || poll.status() == TimePollStatus.CLOSED;
        if (!live) {
            return Optional.of("POLL_ENDED");
        }
        return switch (action) {
            case "CLOSE" -> poll.isOpen() ? Optional.empty() : Optional.of("POLL_NOT_OPEN");
            case "REMIND" -> !poll.isOpen()
                    ? Optional.of("POLL_NOT_OPEN")
                    : RemindTimePoll.nextAt(poll)
                            .filter(clock.instant()::isBefore)
                            .map(next -> "REMINDED_WITHIN_A_DAY");
            case "DECIDE" -> poll.isOpen() ? Optional.of("POLL_STILL_OPEN") : Optional.empty();
            default -> Optional.empty();
        };
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID pollId = UUID.fromString(payload.path("poll").asText());
        switch (payload.path("action").asText()) {
            case "CLOSE" -> closeTimePoll.close(userId, pollId);
            case "REMIND" -> remindTimePoll.remind(userId, pollId);
            case "DECIDE" -> {
                var schedule = decideTimePoll.decide(
                        userId,
                        pollId,
                        payload.hasNonNull("startAt")
                                ? OffsetDateTime.parse(payload.get("startAt").asText())
                                : null,
                        payload.hasNonNull("startDay")
                                ? LocalDate.parse(payload.get("startDay").asText())
                                : null);
                return Optional.of(
                        json.createObjectNode().put("scheduleId", schedule.id().toString()));
            }
            default -> cancelTimePoll.cancel(userId, pollId);
        }
        return Optional.empty();
    }
}

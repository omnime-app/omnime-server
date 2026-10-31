package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.ask.AskRosterMember;
import com.jaeychoi.omnime.domain.roster.ask.AskView;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장의 물어보기에 말로 답하기(2-4절 "24일 맡을게" · "어려워요") — 앱의 물어보기 시트와 같은 {@link AskRosterMember#accept}·{@link
 * AskRosterMember#decline}을 누른 멤버로 부른다. 내게 온 대기 중인 물어보기({@link AskRosterMember#pendingFor})에서 날짜·근무로 찾고, 여럿이면
 * 고르기 카드로 묻는다. 지난날의 물어보기는 답할 수 없다(누르면 유스케이스가 닫는다 — 여기서 미리 막는다). 수락하면 그 칸이 근무표에 들어가고 모임장에게
 * 알림이 가는 일이라 늘 카드다.
 */
@RequiredArgsConstructor
public final class ProposeRosterAskAnswerTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_ask_answer";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_roster_ask_answer",
            "Answer the group leader's ask (물어보기) to take one shift: ACCEPT (\"맡을게\") or DECLINE (\"어려워요\"). Give"
                    + " the day and/or shift to pick the ask when the user has several.",
            List.of(
                    ToolParam.text("answer", "ACCEPT or DECLINE"),
                    ToolParam.optionalText("date", "the day of the asked shift, " + RosterDesk.DAY_FORMAT),
                    ToolParam.optionalText("shift", "the asked shift name"),
                    RosterDesk.TEAM),
            "물어보기 답 준비 중");

    private final RosterDesk desk;
    private final AskRosterMember asks;
    private final Clock clock;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    /** 근무 도구는 남의 닉네임·하고 싶은 말·근무 바꾸기의 말·모임장이 지은 이름을 낸다 — 턴을 오염시킨다({@code TurnTaint}). */
    @Override
    public boolean surfacesOthersText() {
        return true;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        String answer = input.requireText("answer").strip().toUpperCase(Locale.ROOT);
        if (!answer.equals("ACCEPT") && !answer.equals("DECLINE")) {
            throw ToolRejectedException.invalidInput("answer is ACCEPT or DECLINE");
        }
        UUID me = context.principal().userId();
        Optional<LocalDate> date = desk.optionalDay(context, input, "date");
        Optional<String> shiftSaid = input.text("shift").filter(text -> !text.isBlank());
        List<Found> found = new ArrayList<>();
        for (RosterDesk.TeamLabel team : desk.teams(context, input)) {
            List<AskView> pending;
            try {
                pending = asks.pendingFor(me, team.id());
            } catch (DomainException hidden) {
                continue;
            }
            pending.stream()
                    .filter(view -> date.isEmpty() || view.ask().date().equals(date.get()))
                    .filter(view -> shiftSaid.isEmpty()
                            || RosterDesk.shifts(view.roster().rules(), shiftSaid.get()).stream()
                                    .map(ShiftType::id)
                                    .anyMatch(view.ask().shiftId()::equals))
                    .forEach(view -> found.add(new Found(view, team)));
        }
        if (found.isEmpty()) {
            // 물어보기가 없으면 "맡을게"는 근무 바꾸기에 대한 답이다(실측 10-31: 민지가 보낸 근무 바꾸기에 "민지 근무 맡을게"를 물어보기 답으로
            // 불렀다) — 같은 답으로 근무 바꾸기 답 도구를 이어 부르게 한다. 그쪽도 없으면 그 도구가 "찾지 못했어요"라고 한다.
            Map<String, Object> notes = new LinkedHashMap<>();
            notes.put("not_done", "NO_OPEN_ASK");
            notes.put("message", "답할 물어보기를 찾지 못했어요.");
            notes.put("call_next", "propose_roster_swap_answer");
            Map<String, Object> arguments = new LinkedHashMap<>();
            arguments.put("answer", answer);
            input.text("date").filter(text -> !text.isBlank()).ifPresent(day -> arguments.put("date", day));
            notes.put("arguments", arguments);
            return new ToolOutput(List.of(), notes);
        }
        Instant now = clock.instant();
        List<Found> open = found.stream()
                .filter(one -> !one.view().roster().isPastDay(one.view().ask().date(), now))
                .toList();
        if (open.isEmpty()) {
            Roster roster = found.getFirst().view().roster();
            return RosterDesk.refusal(
                    new RosterStateException(roster.id(), roster.status(), RosterStateException.Reason.DAY_PASSED));
        }
        if (open.size() > 1) {
            return desk.choose(
                    context,
                    "어느 물어보기에 답할까요?",
                    open.stream()
                            .limit(RosterDesk.MAX_CHOICES)
                            .map(one -> new RosterDesk.Choice(labelOf(one.view()), labelOf(one.view()) + " 물어보기요"))
                            .toList());
        }
        AskView view = open.getFirst().view();
        RosterAsk ask = view.ask();
        Roster roster = view.roster();
        ObjectNode payload =
                desk.json().createObjectNode().put("ask", ask.id().toString()).put("answer", answer);
        ObjectNode shown = payload.putObject("shown")
                .put("rosterId", roster.id().toString())
                .put("teamId", roster.teamId().toString())
                .put("teamName", open.getFirst().team().name())
                .put("rosterTitle", roster.title())
                .put("period", RosterDesk.period(roster))
                .put("askId", ask.id().toString())
                .put("answer", answer)
                .put("date", ask.date().toString())
                .put("shiftId", ask.shiftId())
                .put("positionId", ask.positionId())
                .put("label", labelOf(view));
        // 물은 사람(모임장)의 이름도 보는 사람의 눈으로 가린다 — 차단 관계면 "멤버"(앱의 근무표 화면·다른 근무 도구와 같다).
        Map<UUID, String> names =
                desk.shownNames(me, desk.isOwner(me, open.getFirst().team().id()), List.of(ask.askedBy()));
        shown.put("askedByName", names.getOrDefault(ask.askedBy(), RosterDesk.HIDDEN_NAME));
        shown.set(
                "open",
                desk.screen("roster_ask_sheet", roster).put("askId", ask.id().toString()));
        shown.putNull("edit");
        String summary = labelOf(view) + (answer.equals("ACCEPT") ? " 근무를 맡을게요" : " 근무는 어렵다고 답해요");
        return desk.offer(context, KIND, payload, summary);
    }

    private record Found(AskView view, RosterDesk.TeamLabel team) {}

    private static String labelOf(AskView view) {
        return RosterDesk.dayLabel(view.ask().date()) + " "
                + RosterDesk.cellLabel(
                        view.roster().rules(), view.ask().shiftId(), view.ask().positionId());
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("ask=" + payload.path("ask").asText());
    }

    /** 확인한 멤버로 답한다 — 그사이 닫혔거나 지난날이 됐으면 유스케이스가 막고 카드가 닫힌다. */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID askId = UUID.fromString(payload.path("ask").asText());
        RosterAsk answered = payload.path("answer").asText().equals("ACCEPT")
                ? asks.accept(userId, askId)
                : asks.decline(userId, askId);
        return Optional.of(
                desk.json().createObjectNode().put("status", answered.status().name()));
    }
}

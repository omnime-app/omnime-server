package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Step;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 만들기의 한 단계로 되돌아간다(기획 7-2절 "아까 근무 시간대 다시", [다른 규칙]). 그 단계의 "답했다" 표시만 지우고 값은 그대로 둔다 — 뒤에
 * 정한 값도 그대로이고, 앞 값이 바뀌어 뒤 값이 맞지 않게 되면 그 단계만 다시 묻는다. 근무 규칙으로 돌아가면 고른 규칙을 비우고 고르기부터 다시
 * 한다. 이미 있는 근무 규칙을 골랐으면 그 규칙의 칸(근무 시간대 등)은 여기서 고치지 않는다 — 근무 규칙 화면에서 고친다.
 */
@RequiredArgsConstructor
public final class RosterSessionBackTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "roster_session_back",
            "Go back to one step of the roster-making session (\"아까 근무 시간대 다시\", \"다른 규칙\"). Values stay; that"
                    + " step is asked again.",
            List.of(ToolParam.text(
                    "step",
                    "RULE, SHIFTS, DEMAND, POSITIONS, CONDITIONS, MEMBERS, PERIOD, MODE, DEADLINE or DAY_DEMAND")),
            "근무표 만들기 되돌리는 중");

    private final RosterSessionDesk sessions;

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
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Step step;
        try {
            step = Step.valueOf(input.requireText("step").strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw ToolRejectedException.invalidInput("unknown step");
        }
        if (step == Step.RULE_CONFIRM || step == Step.CONFIRM) {
            throw ToolRejectedException.invalidInput("unknown step");
        }
        Optional<RosterSession> found = sessions.current(context);
        if (found.isEmpty()) {
            return RosterDesk.refusal(RosterSessionDesk.NO_SESSION, RosterSessionDesk.NO_SESSION_MESSAGE);
        }
        RosterSessionDesk.Opened opened = sessions.open(context, input, false);
        if (opened instanceof RosterSessionDesk.Stopped stopped) {
            return stopped.output();
        }
        RosterSession session = ((RosterSessionDesk.Ready) opened).session();
        boolean ruleStep =
                step == Step.SHIFTS || step == Step.DEMAND || step == Step.POSITIONS || step == Step.CONDITIONS;
        if (ruleStep && session.draft == null) {
            return RosterDesk.refusal(
                    "RULE_ALREADY_CHOSEN",
                    "근무 규칙은 ‘" + (session.rule == null ? "" : session.rule.name())
                            + "’으로 골랐어요. 근무 규칙을 고치려면 근무 규칙 화면에서 고쳐 주세요.");
        }
        if (step == Step.RULE) {
            session.rule = null;
            session.ruleShown = false;
            session.draft = null;
        } else if (ruleStep) {
            session.rule = null;
        }
        session.done.remove(step);
        RosterSessionDesk.Turn turn = new RosterSessionDesk.Turn();
        turn.force = true;
        try {
            return sessions.advance(context, session, turn, false);
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }
}

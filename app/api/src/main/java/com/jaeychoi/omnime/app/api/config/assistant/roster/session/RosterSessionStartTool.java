package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.util.List;

import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 만들기를 시작하거나 이어 간다(기획 7-2절 1단계, "아까 근무표 이어서"). 이 대화에 세션이 있으면 그 단계부터 다시 묻고 그 단계의 카드를
 * 다시 보인다. 없으면 새로 연다 — 근무 규칙이 0개면 새로 만들기(1-a)로, 1개 이상이면 고르기 카드로. 모임장만({@link RosterSessionDesk#open}).
 * 말에 값이 함께 있으면 {@code roster_session_set}이 시작까지 한다.
 */
@RequiredArgsConstructor
public final class RosterSessionStartTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "roster_session_start",
            "Start making a new roster (근무표 만들기) or resume the one in progress (\"아까 근무표 이어서\"). It returns the"
                    + " next question. If the user's words already hold values, call roster_session_set instead.",
            List.of(RosterDesk.TEAM, ToolParam.flag("restart", "drop the session in progress and start over")),
            "근무표 만들기 준비 중");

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
        RosterSessionDesk.Opened opened =
                sessions.open(context, input, input.bool("restart").orElse(false));
        if (opened instanceof RosterSessionDesk.Stopped stopped) {
            return stopped.output();
        }
        RosterSessionDesk.Ready ready = (RosterSessionDesk.Ready) opened;
        RosterSessionDesk.Turn turn = new RosterSessionDesk.Turn();
        turn.force = true;
        try {
            return sessions.advance(context, ready.session(), turn, ready.fresh());
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }
}

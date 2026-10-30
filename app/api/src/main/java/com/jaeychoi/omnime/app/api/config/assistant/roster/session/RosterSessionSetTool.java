package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 만들기 세션에 말에 든 값을 채운다(기획 7-2절 "한 번에 여러 개 · 순서 없이") — "12월" → 기간, "A 규칙으로" → 근무 규칙, "민지, 서연 넣고" →
 * 근무할 멤버, "신청 받아서" → 배정 방식. 어느 단계 것이든 먼저 채우고, 채운 것·막힌 것·다음에 물을 것·남은 단계를 돌려준다. 세션이 없으면 시작한다.
 * 이름은 모임 멤버와 맞춰 보고 없거나 겹치면 그것만 묻는다. 확인 카드는 내지 않는다 — 남은 단계가 없으면 {@code roster_confirm}을 부르라고
 * 돌려준다.
 */
@RequiredArgsConstructor
public final class RosterSessionSetTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "roster_session_set",
            "Fill the roster-making session with every value in the user's words, any step (period, rule, members,"
                    + " mode, deadline, special days, new rule parts). Starts the session if none. Returns what was"
                    + " filled, problems, the next question and the steps left.",
            RosterSessionDesk.FILL,
            "근무표 만들기 정리 중");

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
        RosterSessionDesk.Opened opened = sessions.open(context, input, false);
        if (opened instanceof RosterSessionDesk.Stopped stopped) {
            return stopped.output();
        }
        RosterSessionDesk.Ready ready = (RosterSessionDesk.Ready) opened;
        RosterSessionDesk.Turn turn = new RosterSessionDesk.Turn();
        try {
            sessions.fill(context, ready.session(), input, turn);
            return sessions.advance(context, ready.session(), turn, ready.fresh());
        } catch (DomainException refused) {
            return RosterDesk.refusal(refused);
        }
    }
}

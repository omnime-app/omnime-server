package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.time.ZoneId;
import java.util.Optional;
import java.util.function.Function;

import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.domain.assistant.AgentPrompts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/**
 * 근무 에이전트의 지시문 끝에 이 대화의 근무표 만들기 세션을 붙인다(기획 7-2절 "매 턴 서버가 이것을 모델에 함께 준다"). 앞문에서 바로 왔든 안내가
 * 맡겼든({@code ask_roster} — 앞 대화를 받지 않는다) 같은 대화의 세션이 붙는다. 바뀌는 값이라 글 맨 끝, 오늘 줄 뒤다 — 앞부분은 그대로라 접두어
 * 캐시를 탄다. 세션이 없거나 다른 에이전트면 그대로 둔다.
 */
public final class RosterSessionPrompts implements AgentPrompts {
    private final AgentPrompts delegate;
    private final RosterSessionDesk sessions;
    private final Function<ToolContext, ZoneId> zones;

    public RosterSessionPrompts(
            AgentPrompts delegate, RosterSessionDesk sessions, Function<ToolContext, ZoneId> zones) {
        this.delegate = delegate;
        this.sessions = sessions;
        this.zones = zones;
    }

    @Override
    public String textOf(String promptKey, ToolContext context) {
        String text = delegate.textOf(promptKey, context);
        if (!AssistantAgents.ROSTER.promptKey().equals(promptKey)) {
            return text;
        }
        Optional<String> session =
                sessions.describe(context.conversationId(), context.principal().userId(), zones.apply(context));
        return session.map(line -> text.stripTrailing() + "\n" + line).orElse(text);
    }
}

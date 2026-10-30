package com.jaeychoi.omnime.app.api.config.assistant.roster;

import com.jaeychoi.omnime.app.api.config.assistant.AssistantAgents;
import com.jaeychoi.omnime.domain.assistant.AgentPrompts;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/**
 * 안내의 지시문 끝에 이 사람의 근무표 일 줄({@link RosterTurnContext.Line#text})을 붙인다 — 앞문이 애매해서 안내로 보낸 "신청 마감해 줘"·"14일도 안 돼"를
 * 안내가 {@code ask_roster}로 맡길 근거다(실측 10-31: 근무표가 있는 줄 모르고 되물었다). 수와 참거짓만이고 이름·제목은 없다. 바뀌는 값이라 글 맨 끝,
 * 오늘 줄 뒤다 — 앞부분은 그대로라 접두어 캐시를 탄다. 근무표 일이 없거나 다른 에이전트(읽기만 하는 안내 포함 — 맡기기 도구가 없다)면 그대로 둔다.
 */
public final class RosterContextPrompts implements AgentPrompts {
    private final AgentPrompts delegate;
    private final RosterTurnContext rosterContext;

    public RosterContextPrompts(AgentPrompts delegate, RosterTurnContext rosterContext) {
        this.delegate = delegate;
        this.rosterContext = rosterContext;
    }

    @Override
    public String textOf(String promptKey, ToolContext context) {
        String text = delegate.textOf(promptKey, context);
        if (!AssistantAgents.GUIDE.key().equals(context.agentKey())
                || !AssistantAgents.GUIDE.promptKey().equals(promptKey)) {
            return text;
        }
        return rosterContext
                .of(context.principal().userId())
                .map(line -> text.stripTrailing() + "\n" + line.text())
                .orElse(text);
    }
}

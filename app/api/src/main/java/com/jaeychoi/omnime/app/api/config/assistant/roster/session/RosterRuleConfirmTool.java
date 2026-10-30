package com.jaeychoi.omnime.app.api.config.assistant.roster.session;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.assistant.roster.RosterDesk;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Rule;
import com.jaeychoi.omnime.app.api.config.assistant.roster.session.RosterSession.Step;
import com.jaeychoi.omnime.app.api.controller.RosterErrorSentences;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException;
import com.jaeychoi.omnime.domain.roster.template.SaveRosterTemplate;

import lombok.RequiredArgsConstructor;

/**
 * 근무 규칙 확인 카드(기획 7-2절 1-e, {@code roster_rule_confirm}) — 말로 정한 근무 규칙 초안을 요약(기본값과 다른 항목 강조)과 이름(기본 "{모임}
 * 근무 규칙")으로 보인다. 초안의 꼭 정할 것(근무 시간대·필요 인원·포지션·근무 조건)이 다 찬 뒤에만 낸다 — 모임 설정을 바꾸는 일이라 자동 모드여도
 * 카드다. [이대로 만들기]를 누르면 앱의 근무 규칙 폼과 같은 {@link SaveRosterTemplate}로 누른 사람이 저장하고(이 세션에서 이미 저장한 초안이면 그
 * 근무 규칙을 고친다), 세션의 근무 규칙이 그것으로 정해진다. [폼에서 고치기]({@code edit})는 근무 규칙 폼을 이 값으로 연다.
 */
@RequiredArgsConstructor
public final class RosterRuleConfirmTool implements AgentTool, ActionHandler {
    public static final String KIND = "roster_rule_confirm";

    /** 누른 뒤 앱이 사람의 다음 말로 보내는 글 — 세션이 다음 단계(근무할 멤버)를 묻는다. */
    static final String REPLY = "이어서 근무표를 만들어 주세요";

    private static final ToolSpec SPEC = new ToolSpec(
            "roster_rule_confirm",
            "Make the confirm card that saves the new 근무 규칙 drafted in the session. Only when the session says"
                    + " call_next roster_rule_confirm.",
            List.of(ToolParam.optionalText("name", "the rule name if the user gave one")),
            "근무 규칙 확인 카드 준비 중");

    private final RosterSessionDesk sessions;
    private final SaveRosterTemplate save;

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
        if (sessions.current(context).isEmpty()) {
            return RosterDesk.refusal(RosterSessionDesk.NO_SESSION, RosterSessionDesk.NO_SESSION_MESSAGE);
        }
        RosterSessionDesk.Opened opened = sessions.open(context, input, false);
        if (opened instanceof RosterSessionDesk.Stopped stopped) {
            return stopped.output();
        }
        RosterSession session = ((RosterSessionDesk.Ready) opened).session();
        List<Step> left = RosterSessionDesk.missing(session, Optional.empty());
        if (session.rule != null || session.draft == null || left.getFirst() != Step.RULE_CONFIRM) {
            return notReady(session, left);
        }
        input.text("name").filter(text -> !text.isBlank()).ifPresent(name -> session.draft.name = name.strip());
        String name = sessions.ruleName(session);
        if (name.codePointCount(0, name.length()) > RosterTemplate.MAX_NAME_LENGTH) {
            return RosterDesk.refusal(
                    "ROSTER_NAME_TOO_LONG",
                    RosterErrorSentences.of(
                            new InvalidRosterException(InvalidRosterException.Reason.NAME_TOO_LONG, "name")));
        }
        RuleBook book;
        try {
            book = RuleWords.bookOf(session.draft);
        } catch (InvalidRuleBookException invalid) {
            return RosterDesk.refusal("ROSTER_RULES_" + invalid.reason().name(), RuleWords.sentenceOf(invalid));
        }
        RosterDesk desk = sessions.desk();
        ObjectNode payload = sessions.payloadOf(session)
                .put("conversation", context.conversationId().toString())
                .put("team", session.teamId.toString())
                .put("name", name);
        if (session.draft.savedTemplateId != null) {
            payload.put("template", session.draft.savedTemplateId.toString());
        }
        payload.set("rules", RuleWords.json(book));
        ObjectNode shown = sessions.shownOf(payload, session).put("name", name).put("question", "이 근무 규칙으로 만들까요?");
        ArrayNode lines = shown.putArray("lines");
        RuleWords.lines(book).forEach(lines::add);
        ArrayNode changed = shown.putArray("changed");
        RosterSessionDesk.changedLines(session.draft).forEach(changed::add);
        shown.set("groups", RuleWords.briefing(session.draft.conditions, book.hasNightShift()));
        ObjectNode form = sessions.ruleForm(session);
        shown.set("open", form);
        shown.set("edit", form.deepCopy());
        session.updatedAt = desk.clock().instant();
        sessions.sessions().save(context.conversationId(), session);
        return desk.offer(context, KIND, payload, "‘" + name + "’ 근무 규칙을 만들어요");
    }

    static ToolOutput notReady(RosterSession session, List<Step> left) {
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_done", RosterSessionDesk.NOT_READY);
        notes.put("message", "아직 정할 것이 남았어요.");
        notes.put("steps_left", left.stream().map(Step::name).toList());
        if (session.lastAsk != null) {
            notes.put("ask", session.lastAsk);
        }
        return new ToolOutput(List.of(), notes);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<String> targetOf(JsonNode payload) {
        return Optional.of("roster-session=" + payload.path("session").asText());
    }

    /**
     * 누른 사람으로 저장한다 — 모임장인지·짝의 두 사람이 모임 멤버인지는 {@link SaveRosterTemplate}가 다시 본다. 이 세션에서 저장한 초안을 고친 것이면
     * 그 근무 규칙을 고친다(그사이 지웠으면 새로 만든다). 세션이 아직 있으면 근무 규칙을 이것으로 정한다.
     */
    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        String name = payload.path("name").asText();
        RuleBook book = RuleWords.fromJson(payload.path("rules"));
        RosterTemplate saved;
        if (payload.hasNonNull("template")) {
            UUID templateId = UUID.fromString(payload.get("template").asText());
            try {
                saved = save.edit(userId, teamId, templateId, name, book);
            } catch (RosterTemplateNotFoundException gone) {
                saved = save.create(userId, teamId, name, book);
            }
        } else {
            saved = save.create(userId, teamId, name, book);
        }
        UUID conversation = UUID.fromString(payload.path("conversation").asText());
        String sessionId = payload.path("session").asText();
        RosterTemplate template = saved;
        sessions.sessions()
                .of(conversation, userId)
                .filter(session -> session.id.toString().equals(sessionId) && session.draft != null)
                .ifPresent(session -> {
                    session.rule = new Rule(template.id(), template.name());
                    session.ruleShown = false;
                    session.draft.savedTemplateId = template.id();
                    session.draft.name = template.name();
                    session.asked = null;
                    session.missing = session.missing.stream()
                            .filter(step -> !List.of(
                                            "SHIFTS", "DEMAND", "POSITIONS", "CONDITIONS", "RULE_CONFIRM", "RULE")
                                    .contains(step))
                            .toList();
                    session.lastAsk = null;
                    session.updatedAt = sessions.desk().clock().instant();
                    sessions.sessions().save(conversation, session);
                });
        return Optional.of(JsonNodeFactory.instance
                .objectNode()
                .put("templateId", template.id().toString())
                .put("name", template.name())
                .put("reply", REPLY));
    }
}

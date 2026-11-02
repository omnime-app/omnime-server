package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;

/**
 * 모임 에이전트의 도구가 앱보다 더 하지 못하는지 — 보이는 모임이어도 지금 일정을 만들 수 없으면 제안하지 않고, 보이는 모임 일정이어도
 * 나에게 열린 요청이 아니면 답 카드를 만들지 않는다. 둘 다 해석 서비스에 닿기 전에 멈춘다(서비스 자리는 비워 둔다).
 */
class TeamToolsTest {
    private static final AgentDefinition TEAM = new AgentDefinition(
            "team",
            "agent-team",
            Set.of("propose_team_event", "propose_invite_answer"),
            new AgentLimits(5, 4, 8, 4000),
            true);

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final List<OpenInvites.Invite> open = new ArrayList<>();
    private final List<UUID> activeTeams = new ArrayList<>();

    private ToolGate gate() {
        ProposalDesk desk = new ProposalDesk(null, userId -> ZoneId.of("Asia/Seoul"), null, null, null);
        return new ToolGate(
                List.of(
                        new ProposeTeamEventTool(
                                desk,
                                (userId, teamIds) -> teamIds.stream()
                                        .filter(activeTeams::contains)
                                        .toList(),
                                json,
                                30,
                                java.time.Clock.systemUTC()),
                        new ProposeInviteAnswerTool(
                                userId -> List.copyOf(open), null, userId -> ZoneId.of("Asia/Seoul"))),
                refs,
                (principal, kind, id) -> true,
                call -> {},
                json);
    }

    private ToolResult call(String name, String arguments) throws Exception {
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "team");
        return gate().call(TEAM, context, new ToolCall("c1", name, json.readTree(arguments)));
    }

    @Test
    void aGroupThatHasEndedGetsNoSchedule() throws Exception {
        String team = refs.register(conversation, me, AssistantKinds.TEAM, UUID.randomUUID());

        ToolResult result = call(
                "propose_team_event",
                "{\"team\":\"%s\",\"title\":\"러닝\",\"start\":\"2026-11-07T07:00\",\"confidence\":90}".formatted(team));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.OK);
        assertThat(result.content()).contains("GROUP_NOT_ACTIVE");
    }

    @Test
    void aVisibleGroupScheduleThatIsNotAnOpenInviteGetsNoAnswerCard() throws Exception {
        open.add(new OpenInvites.Invite(
                UUID.randomUUID(), "토요일 러닝", OffsetDateTime.parse("2026-11-07T07:00+09:00"), false, null, "", null));
        String other = refs.register(conversation, me, AssistantKinds.INVITE, UUID.randomUUID());

        ToolResult result = call(
                "propose_invite_answer", "{\"invite\":\"%s\",\"answer\":\"JOIN\",\"confidence\":90}".formatted(other));

        assertThat(result.content()).contains("INVITE_NOT_OPEN");
    }

    @Test
    void anAnswerOtherThanJoinOrDeclineIsRejected() throws Exception {
        String invite = refs.register(conversation, me, AssistantKinds.INVITE, UUID.randomUUID());

        ToolResult result = call(
                "propose_invite_answer",
                "{\"invite\":\"%s\",\"answer\":\"MAYBE\",\"confidence\":90}".formatted(invite));

        assertThat(result.outcome()).isEqualTo(ToolCallOutcome.INVALID_INPUT);
    }

    @Test
    void twoOpenInvitesWithTheSameNameOnTheSameDayAreListedNotAnswered() throws Exception {
        UUID picked = UUID.randomUUID();
        open.add(new OpenInvites.Invite(
                picked, "토요일 러닝", OffsetDateTime.parse("2026-11-07T07:00+09:00"), false, null, "러닝크루", null));
        open.add(new OpenInvites.Invite(
                UUID.randomUUID(),
                "토요일  러닝",
                OffsetDateTime.parse("2026-11-07T09:00+09:00"),
                false,
                null,
                "산악회",
                null));
        String invite = refs.register(conversation, me, AssistantKinds.INVITE, picked);

        ToolResult result = call(
                "propose_invite_answer", "{\"invite\":\"%s\",\"answer\":\"JOIN\",\"confidence\":90}".formatted(invite));

        assertThat(result.content()).contains("SEVERAL_INVITES_MATCH", "러닝크루", "산악회");
    }
}

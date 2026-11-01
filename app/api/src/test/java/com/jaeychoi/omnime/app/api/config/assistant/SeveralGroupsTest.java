package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryConversationRefs;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamStatus;

/**
 * 말에 모임이 없고 그 사람이 내가 이끄는 모임 둘 이상에 있으면 카드를 만들지 않고 모임 이름을 돌려주는지. 말에 모임이 있거나(이름·앱에서 고른
 * 참조), 그 사람이 내가 이끄는 모임 하나에만 있으면 막지 않는다.
 */
class SeveralGroupsTest {

    private final UUID me = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final InMemoryConversationRefs refs = new InMemoryConversationRefs();
    private final Team running = team("러닝크루");
    private final Team hiking = team("산악회");
    private final Team reading = team("독서 모임");
    /** 지수가 있는 모임. */
    private final Set<UUID> withJisu = Set.of(running.id(), hiking.id());

    private final SeveralGroups guard = new SeveralGroups(userId -> List.of(running, hiking, reading), refs);

    private Optional<ToolOutput> check(String said, Team chosen) {
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "team")
                .forTurn(said, Optional.empty(), Optional.empty());
        return guard.refusal(context, chosen, withJisu::contains);
    }

    @Test
    void asksWhichGroupWhenThePersonIsInSeveral() {
        Optional<ToolOutput> refused = check("지수 내보내 줘", running);

        assertThat(refused).isPresent();
        assertThat(refused.get().notes()).containsEntry("not_proposed", SeveralGroups.REASON);
        assertThat(refused.get().notes()).containsEntry("groups", List.of("러닝크루", "산악회"));
    }

    @Test
    void aGroupNamedInTheWordsIsTrusted() {
        assertThat(check("러닝 크루에서 지수 내보내 줘", running)).isEmpty();
    }

    @Test
    void aGroupPickedInTheAppIsTrusted() {
        String ref = refs.register(conversation, me, AssistantKinds.TEAM, running.id());

        assertThat(check("@러닝[" + ref + "] 지수 내보내 줘", running)).isEmpty();
    }

    @Test
    void namingAnotherGroupDoesNotCount() {
        assertThat(check("산악회 말고 지수 내보내 줘", running)).isPresent();
    }

    /** 내가 이끄는 모임 하나에만 있으면 고른 모임이 그것이다. */
    @Test
    void onePlaceIsNoQuestion() {
        SeveralGroups single = new SeveralGroups(userId -> List.of(running, reading), refs);
        ToolContext context = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), conversation, "team")
                .forTurn("지수 내보내 줘", Optional.empty(), Optional.empty());

        assertThat(single.refusal(context, running, withJisu::contains)).isEmpty();
    }

    private static Team team(String name) {
        Instant now = Instant.parse("2026-10-28T00:00:00Z");
        return new Team(
                UUID.randomUUID(),
                name,
                null,
                null,
                "#21B273",
                null,
                null,
                null,
                null,
                TeamStatus.ACTIVE,
                null,
                null,
                now,
                now,
                0,
                null,
                null);
    }
}

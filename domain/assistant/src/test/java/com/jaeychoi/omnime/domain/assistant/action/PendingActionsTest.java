package com.jaeychoi.omnime.domain.assistant.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/** 확인 카드 — 남긴 사람만, 한 번만, 기다리는 시간 안에서만 실행된다. 실행은 확인한 사람의 id로 한다. */
class PendingActionsTest {
    private static final Instant NOW = Instant.parse("2026-10-27T12:00:00Z");

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final List<UUID> executedAs = new ArrayList<>();
    private RuntimeException refusal;
    private Instant now = NOW;

    private final ActionHandler deleteTeam = new ActionHandler() {
        @Override
        public String kind() {
            return "delete_team";
        }

        @Override
        public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
            if (refusal != null) {
                throw refusal;
            }
            executedAs.add(userId);
            return Optional.of(
                    json.createObjectNode().put("deleted", payload.get("team").asText()));
        }
    };

    private PendingActions actions() {
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        return new PendingActions(store, List.of(deleteTeam), clock, Duration.ofHours(24));
    }

    private PendingAction offered(UUID owner) {
        ToolContext context = ToolContext.root(AgentPrincipal.of(owner, AgentChannel.APP), UUID.randomUUID(), "team");
        return actions().offer(context, "delete_team", json.createObjectNode().put("team", "t-1"), "모임을 지워요");
    }

    @Test
    void aConfirmedActionRunsOnceAsTheConfirmingUser() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);

        PendingAction done = actions().confirm(me, action.id(), json.createObjectNode());

        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result()).isPresent();
        assertThat(executedAs).containsExactly(me);
        assertThatThrownBy(() -> actions().confirm(me, action.id(), json.createObjectNode()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThat(executedAs).hasSize(1);
    }

    @Test
    void someoneElsesActionIsNotFound() {
        PendingAction action = offered(UUID.randomUUID());

        assertThatThrownBy(() -> actions().confirm(UUID.randomUUID(), action.id(), json.createObjectNode()))
                .isInstanceOf(PendingActionNotFoundException.class);
        assertThat(executedAs).isEmpty();
    }

    @Test
    void anActionLeftTooLongIsNotFound() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);
        now = NOW.plus(Duration.ofHours(25));

        assertThatThrownBy(() -> actions().confirm(me, action.id(), json.createObjectNode()))
                .isInstanceOf(PendingActionNotFoundException.class);
        assertThat(actions().pending(me)).isEmpty();
    }

    @Test
    void aRefusedActionWaitsAgainAndTheRefusalPassesThrough() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);
        refusal = new IllegalStateException("my answer is missing");

        assertThatThrownBy(() -> actions().confirm(me, action.id(), json.createObjectNode()))
                .isSameAs(refusal);
        assertThat(store.find(me, action.id()).orElseThrow().status()).isEqualTo(PendingAction.Status.PENDING);

        refusal = null;
        assertThat(actions().confirm(me, action.id(), json.createObjectNode()).status())
                .isEqualTo(PendingAction.Status.DONE);
        assertThat(executedAs).containsExactly(me);
    }

    @Test
    void aDeclinedActionNeverRuns() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);

        actions().decline(me, action.id());

        assertThatThrownBy(() -> actions().confirm(me, action.id(), json.createObjectNode()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThat(executedAs).isEmpty();
        assertThat(actions().pending(me)).isEmpty();
    }
}

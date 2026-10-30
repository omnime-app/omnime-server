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
        return new PendingActions(
                store,
                List.of(deleteTeam),
                clock,
                Duration.ofHours(24),
                failure -> failure instanceof IllegalArgumentException ? Optional.of("끝난 모임이에요.") : Optional.empty());
    }

    private PendingAction offeredFor(UUID owner, String team, UUID request) {
        ToolContext context = ToolContext.root(AgentPrincipal.of(owner, AgentChannel.APP), UUID.randomUUID(), "team")
                .forTurn("", Optional.empty(), Optional.of(request));
        return actions().offer(context, "delete_team", json.createObjectNode().put("team", team), "모임을 지워요");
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

    @Test
    void aNewCardForTheSameTargetClosesTheWaitingOneAndNamesTheTurnThatDidIt() {
        UUID owner = UUID.randomUUID();
        UUID firstTurn = UUID.randomUUID();
        UUID secondTurn = UUID.randomUUID();
        PendingAction first = offeredFor(owner, "t-1", firstTurn);
        PendingAction other = offeredFor(owner, "t-2", firstTurn);

        PendingAction second = offeredFor(owner, "t-1", secondTurn);

        assertThat(store.find(owner, first.id()).orElseThrow()).satisfies(closed -> {
            assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
            assertThat(closed.closure().orElseThrow().reason()).isEqualTo(PendingAction.Closure.Reason.SUPERSEDED);
        });
        assertThat(actions().pending(owner)).extracting(PendingAction::id).containsExactly(other.id(), second.id());
        assertThat(actions().closedBy(owner, List.of(secondTurn)).get(secondTurn))
                .extracting(PendingAction::id)
                .containsExactly(first.id());
    }

    /**
     * 같은 대화에서 같은 사람·같은 일을 다시 말한 카드는 날(대상)이 달라도 앞 카드를 닫는다 — "민지 6일 빼 줘" → "아니 11일로"(실측 10-31). 다른 대화의
     * 카드는 고침이 아니라 따로 기다린다.
     */
    @Test
    void aCorrectionInTheSameConversationClosesTheEarlierCardEvenForAnotherDay() {
        ActionHandler cells = new ActionHandler() {
            @Override
            public String kind() {
                return "fix_cells";
            }

            @Override
            public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
                return Optional.empty();
            }

            @Override
            public Optional<String> targetOf(JsonNode payload) {
                return Optional.of(
                        payload.path("who").asText() + "@" + payload.path("day").asText());
            }

            @Override
            public Optional<String> correctedOf(JsonNode payload) {
                return Optional.of(payload.path("who").asText());
            }
        };
        PendingActions actions = new PendingActions(store, List.of(cells), Clock.systemUTC(), Duration.ofHours(24));
        UUID me = UUID.randomUUID();
        UUID here = UUID.randomUUID();
        ToolContext first = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), here, "roster")
                .forTurn("민지 6일 빼 줘", Optional.empty(), Optional.of(UUID.randomUUID()));
        ToolContext elsewhere = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), UUID.randomUUID(), "roster")
                .forTurn("민지 9일 빼 줘", Optional.empty(), Optional.of(UUID.randomUUID()));
        ToolContext correction = ToolContext.root(AgentPrincipal.of(me, AgentChannel.APP), here, "roster")
                .forTurn("아니 11일로", Optional.empty(), Optional.of(UUID.randomUUID()));

        PendingAction sixth = actions.offer(
                first, "fix_cells", json.createObjectNode().put("who", "민지").put("day", 6), "6일");
        PendingAction ninth = actions.offer(
                elsewhere, "fix_cells", json.createObjectNode().put("who", "민지").put("day", 9), "9일");
        PendingAction eleventh = actions.offer(
                correction,
                "fix_cells",
                json.createObjectNode().put("who", "민지").put("day", 11),
                "11일");

        PendingAction closed = store.find(me, sixth.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
        assertThat(closed.closure().orElseThrow().reason()).isEqualTo(PendingAction.Closure.Reason.SUPERSEDED);
        assertThat(actions.pending(me))
                .extracting(PendingAction::id)
                .as("다른 대화의 카드는 고침이 아니다")
                .containsExactlyInAnyOrder(ninth.id(), eleventh.id());
    }

    @Test
    void confirmingOneCardClosesItsSiblingsAndALastingFailureClosesTheCardItself() {
        UUID owner = UUID.randomUUID();
        UUID turn = UUID.randomUUID();
        PendingAction first = offeredFor(owner, "t-1", turn);
        // 같은 대상의 형제 카드는 저장소에 직접 둔다 — 남길 때 서로 갈음하기 때문이다.
        PendingAction sibling = new PendingAction(
                UUID.randomUUID(),
                owner,
                first.conversationId(),
                Optional.of(turn),
                "delete_team",
                first.payload(),
                "모임을 지워요",
                PendingAction.Status.PENDING,
                NOW,
                Optional.empty(),
                Optional.empty());
        store.save(sibling);

        actions().confirm(owner, first.id(), json.createObjectNode());

        assertThat(store.find(owner, sibling.id())
                        .orElseThrow()
                        .closure()
                        .orElseThrow()
                        .reason())
                .isEqualTo(PendingAction.Closure.Reason.SIBLING_DONE);

        PendingAction ended = offeredFor(owner, "t-9", turn);
        refusal = new IllegalArgumentException("team ended");
        assertThatThrownBy(() -> actions().confirm(owner, ended.id(), json.createObjectNode()))
                .isSameAs(refusal);
        assertThat(store.find(owner, ended.id()).orElseThrow()).satisfies(closed -> {
            assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
            assertThat(closed.closure().orElseThrow().reason()).isEqualTo(PendingAction.Closure.Reason.CANNOT_SUCCEED);
            assertThat(closed.closure().orElseThrow().message()).contains("끝난 모임이에요.");
        });

        PendingAction transient1 = offeredFor(owner, "t-8", turn);
        refusal = new IllegalStateException("changed meanwhile");
        assertThatThrownBy(() -> actions().confirm(owner, transient1.id(), json.createObjectNode()));
        assertThat(store.find(owner, transient1.id()).orElseThrow().status()).isEqualTo(PendingAction.Status.PENDING);
    }

    @Test
    void aCardSavedInTheAppScreenClosesAsDoneInAppWithoutRunningAndOnlyWhileWaiting() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);

        assertThatThrownBy(() -> actions().doneInApp(UUID.randomUUID(), action.id()))
                .isInstanceOf(PendingActionNotFoundException.class);

        PendingAction closed = actions().doneInApp(me, action.id());

        assertThat(closed.status()).isEqualTo(PendingAction.Status.DECLINED);
        assertThat(closed.closure().orElseThrow().reason()).isEqualTo(PendingAction.Closure.Reason.DONE_IN_APP);
        assertThat(closed.closure().orElseThrow().byRequestId()).isEmpty();
        assertThat(executedAs).isEmpty();
        assertThat(actions().pending(me)).isEmpty();
        assertThatThrownBy(() -> actions().doneInApp(me, action.id()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThatThrownBy(() -> actions().confirm(me, action.id(), json.createObjectNode()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThat(executedAs).isEmpty();
    }

    @Test
    void aConfirmedOrDeclinedCardCannotBeClosedAsDoneInApp() {
        UUID me = UUID.randomUUID();
        PendingAction confirmed = offeredFor(me, "t-1", UUID.randomUUID());
        PendingAction declined = offeredFor(me, "t-2", UUID.randomUUID());
        actions().confirm(me, confirmed.id(), json.createObjectNode());
        actions().decline(me, declined.id());

        assertThatThrownBy(() -> actions().doneInApp(me, confirmed.id()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThatThrownBy(() -> actions().doneInApp(me, declined.id()))
                .isInstanceOf(PendingActionDecidedException.class);
        assertThat(store.find(me, confirmed.id()).orElseThrow().closure()).isEmpty();
        assertThat(store.find(me, declined.id()).orElseThrow().closure()).isEmpty();
    }

    @Test
    void aCardLeftTooLongCannotBeClosedAsDoneInApp() {
        UUID me = UUID.randomUUID();
        PendingAction action = offered(me);
        now = NOW.plus(Duration.ofHours(25));

        assertThatThrownBy(() -> actions().doneInApp(me, action.id()))
                .isInstanceOf(PendingActionNotFoundException.class);
    }
}

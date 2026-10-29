package com.jaeychoi.omnime.domain.assistant.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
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

/**
 * 바로 하기와 되돌리기 — 확인과 같은 실행기를 그 사람으로 부르고, 걸리면 기다리는 카드가 된다. 되돌리기는 바로 한 일 중 실행기가 재료를
 * 준 것만, 그 사람만, 기한 안에서 한 번이다.
 */
class PendingActionsAutoApplyTest {
    private static final Instant NOW = Instant.parse("2026-10-29T12:00:00Z");
    private static final Duration UNDO_WINDOW = Duration.ofDays(7);

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryPendingActionStore store = new InMemoryPendingActionStore();
    private final List<String> ran = new ArrayList<>();
    private RuntimeException refusal;
    private RuntimeException undoRefusal;
    private Instant now = NOW;

    /** 되돌릴 수 있는 일 — 앞 모습을 재료로 준다. */
    private final ActionHandler complete = new ActionHandler() {
        @Override
        public String kind() {
            return "complete";
        }

        @Override
        public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
            if (refusal != null) {
                throw refusal;
            }
            ran.add("check " + payload.path("schedule").asText() + " as " + userId);
            return Optional.empty();
        }

        @Override
        public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
            return Optional.of(json.createObjectNode().put("wasDone", false));
        }

        @Override
        public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
            if (undoRefusal != null) {
                throw undoRefusal;
            }
            ran.add("uncheck " + payload.path("schedule").asText() + " as " + userId);
        }
    };

    /** 되돌리는 길이 없는 일(메모 지우기). */
    private final ActionHandler finishMemo = new ActionHandler() {
        @Override
        public String kind() {
            return "finish_memo";
        }

        @Override
        public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
            ran.add("delete memo");
            return Optional.empty();
        }
    };

    private PendingActions actions() {
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        return new PendingActions(
                store, List.of(complete, finishMemo), clock, Duration.ofHours(24), ActionFailures.NONE, UNDO_WINDOW);
    }

    private ToolContext contextOf(UUID owner) {
        return ToolContext.root(AgentPrincipal.of(owner, AgentChannel.APP), UUID.randomUUID(), "schedule")
                .forTurn("치과 다 했어", Optional.of("text"), Optional.of(UUID.randomUUID()));
    }

    private PendingAction applied(UUID owner, String kind) {
        return actions()
                .apply(
                        contextOf(owner),
                        kind,
                        json.createObjectNode().put("schedule", "s-1"),
                        "‘치과’를 완료로 체크해요",
                        "‘치과’를 완료로 체크했어요");
    }

    @Test
    void appliesRightAwayAsTheUserAndKeepsTheCardAsDone() {
        UUID me = UUID.randomUUID();

        PendingAction action = applied(me, "complete");

        assertThat(action.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(action.autoApplied()).isTrue();
        assertThat(action.decidedAt()).contains(NOW);
        assertThat(action.summary()).isEqualTo("‘치과’를 완료로 체크했어요");
        assertThat(ran).containsExactly("check s-1 as " + me);
        assertThat(store.find(me, action.id())).contains(action);
        assertThat(actions().pending(me)).as("기다리는 카드가 아니다").isEmpty();
        assertThat(actions().undoableUntil(action)).contains(NOW.plus(UNDO_WINDOW));
    }

    /** 실행이 걸리면 아무것도 쓰지 않은 채 기다리는 카드가 된다 — 사람이 보고 누르거나 거절한다. */
    @Test
    void fallsBackToAWaitingCardWhenTheRunIsRefused() {
        UUID me = UUID.randomUUID();
        refusal = new IllegalStateException("schedule changed meanwhile");

        PendingAction action = applied(me, "complete");

        assertThat(action.status()).isEqualTo(PendingAction.Status.PENDING);
        assertThat(action.autoApplied()).isFalse();
        assertThat(action.summary()).isEqualTo("‘치과’를 완료로 체크해요");
        assertThat(actions().undoableUntil(action)).isEmpty();
        assertThat(actions().pending(me)).extracting(PendingAction::id).containsExactly(action.id());

        refusal = null;
        assertThat(actions().confirm(me, action.id(), json.createObjectNode()).status())
                .isEqualTo(PendingAction.Status.DONE);
    }

    /** 바로 한 일은 같은 대상의 기다리는 카드를 닫는다 — 실행한 카드와 같다. */
    @Test
    void closesWaitingCardsOfTheSameTarget() {
        UUID me = UUID.randomUUID();
        PendingAction waiting = actions()
                .offer(contextOf(me), "complete", json.createObjectNode().put("schedule", "s-1"), "‘치과’를 완료로 체크해요");

        applied(me, "complete");

        assertThat(store.find(me, waiting.id())
                        .orElseThrow()
                        .closure()
                        .orElseThrow()
                        .reason())
                .isEqualTo(PendingAction.Closure.Reason.SIBLING_DONE);
    }

    @Test
    void undoesOnceAsTheUser() {
        UUID me = UUID.randomUUID();
        PendingAction action = applied(me, "complete");
        now = NOW.plus(Duration.ofHours(30));

        PendingAction undone = actions().undo(me, action.id());

        assertThat(undone.automatic().orElseThrow().undoneAt()).contains(now);
        assertThat(actions().undoableUntil(undone)).isEmpty();
        assertThat(ran).containsExactly("check s-1 as " + me, "uncheck s-1 as " + me);
        assertThatThrownBy(() -> actions().undo(me, action.id()))
                .isInstanceOf(PendingActionAlreadyUndoneException.class);
        assertThat(ran).hasSize(2);
    }

    @Test
    void someoneElseCannotUndo() {
        PendingAction action = applied(UUID.randomUUID(), "complete");

        assertThatThrownBy(() -> actions().undo(UUID.randomUUID(), action.id()))
                .isInstanceOf(PendingActionNotFoundException.class);
        assertThat(ran).hasSize(1);
    }

    /** 사람이 눌러 실행한 카드는 되돌리기가 없다 — 앱의 화면에서 되돌린다. */
    @Test
    void aConfirmedCardIsNotUndoable() {
        UUID me = UUID.randomUUID();
        PendingAction offered = actions()
                .offer(contextOf(me), "complete", json.createObjectNode().put("schedule", "s-1"), "‘치과’를 완료로 체크해요");
        PendingAction confirmed = actions().confirm(me, offered.id(), json.createObjectNode());

        assertThat(actions().undoableUntil(confirmed)).isEmpty();
        assertThatThrownBy(() -> actions().undo(me, offered.id()))
                .isInstanceOf(PendingActionNotUndoableException.class);
    }

    /** 되돌리는 길이 없는 일은 바로 해도 되돌리기가 없다. */
    @Test
    void anActionWithoutAnInverseIsNotUndoable() {
        UUID me = UUID.randomUUID();
        PendingAction action = applied(me, "finish_memo");

        assertThat(action.autoApplied()).isTrue();
        assertThat(actions().undoableUntil(action)).isEmpty();
        assertThatThrownBy(() -> actions().undo(me, action.id())).isInstanceOf(PendingActionNotUndoableException.class);
    }

    @Test
    void cannotUndoAfterTheWindow() {
        UUID me = UUID.randomUUID();
        PendingAction action = applied(me, "complete");
        now = NOW.plus(UNDO_WINDOW);

        assertThatThrownBy(() -> actions().undo(me, action.id())).isInstanceOf(PendingActionUndoExpiredException.class);
        assertThat(ran).hasSize(1);
    }

    /** 되돌리기가 규칙에 걸리면 되돌린 것으로 남기지 않는다 — 다시 누를 수 있다. */
    @Test
    void aRefusedUndoCanBeTriedAgain() {
        UUID me = UUID.randomUUID();
        PendingAction action = applied(me, "complete");
        undoRefusal = new IllegalStateException("poll closed");

        assertThatThrownBy(() -> actions().undo(me, action.id())).isSameAs(undoRefusal);
        assertThat(actions().undoableUntil(store.find(me, action.id()).orElseThrow()))
                .isPresent();

        undoRefusal = null;
        assertThat(actions().undo(me, action.id()).automatic().orElseThrow().undoneAt())
                .isPresent();
    }
}

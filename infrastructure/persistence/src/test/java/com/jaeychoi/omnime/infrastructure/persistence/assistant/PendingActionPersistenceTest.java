package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 확인을 기다리는 일이 주인으로 걸러지고, 잠겨 들어가고, 상태가 지금 값이 맞을 때만 한 번 바뀌는지. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class PendingActionPersistenceTest {
    private static final Instant T0 = Instant.parse("2026-10-27T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private AiPendingActionJpaRepository rows;

    @Autowired
    private JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();
    private JpaPendingActionStore store;
    private UUID alice;
    private UUID bob;
    private UUID conversation;

    @BeforeEach
    void setUp() {
        store = new JpaPendingActionStore(rows, json);
        alice = user();
        bob = user();
        conversation = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO ai_conversations (id, user_id, channel, started_at, last_message_at) VALUES (?, ?, 'APP', ?, ?)",
                conversation,
                alice,
                java.sql.Timestamp.from(T0),
                java.sql.Timestamp.from(T0));
    }

    private PendingAction offered() {
        PendingAction action = new PendingAction(
                UUID.randomUUID(),
                alice,
                conversation,
                Optional.empty(),
                "delete_team",
                json.createObjectNode().put("team", "비밀모임-payload"),
                "‘비밀모임’ 모임을 지워요",
                PendingAction.Status.PENDING,
                T0,
                Optional.empty(),
                Optional.empty());
        store.save(action);
        rows.flush();
        return action;
    }

    @Test
    void onlyTheOwnerSeesItAndItIsSealed() {
        PendingAction action = offered();

        assertThat(store.find(alice, action.id())).isPresent();
        assertThat(store.find(bob, action.id())).isEmpty();
        assertThat(store.pending(bob, T0.minusSeconds(1))).isEmpty();
        assertThat(store.pending(alice, T0.minusSeconds(1)))
                .extracting(PendingAction::id)
                .containsExactly(action.id());
        String raw = jdbc.queryForObject(
                "SELECT encode(payload_enc, 'escape') || encode(summary_enc, 'escape') FROM ai_pending_actions WHERE id = ?",
                String.class,
                action.id());
        assertThat(raw).doesNotContain("비밀모임");
    }

    @Test
    void movesOnceAndOnlyFromTheExpectedStateWithinTheWindow() {
        PendingAction action = offered();
        Instant since = T0.minus(Duration.ofHours(1));

        assertThat(store.move(bob, action.id(), PendingAction.Status.PENDING, PendingAction.Status.RUNNING, since, T0))
                .isFalse();
        assertThat(store.move(
                        alice,
                        action.id(),
                        PendingAction.Status.PENDING,
                        PendingAction.Status.RUNNING,
                        T0.plusSeconds(1),
                        T0))
                .as("기다리는 시간이 지났다")
                .isFalse();
        assertThat(store.move(
                        alice, action.id(), PendingAction.Status.PENDING, PendingAction.Status.RUNNING, since, T0))
                .isTrue();
        assertThat(store.move(
                        alice, action.id(), PendingAction.Status.PENDING, PendingAction.Status.RUNNING, since, T0))
                .isFalse();

        store.finish(
                alice,
                action.id(),
                PendingAction.Status.DONE,
                Optional.of(json.createObjectNode().put("team", "new")),
                T0.plusSeconds(2));

        PendingAction done = store.find(alice, action.id()).orElseThrow();
        assertThat(done.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(done.result())
                .hasValueSatisfying(
                        result -> assertThat(result.get("team").asText()).isEqualTo("new"));
        assertThat(done.payload().get("team").asText()).isEqualTo("비밀모임-payload");
    }

    /** 바로 한 일은 끝난 모습으로 한 번에 들어가고, 되돌릴 재료는 잠긴다. 되돌린 것은 주인만, 한 번만 적힌다. */
    @Test
    void keepsAnAutoAppliedActionWithItsSealedUndoAndMarksTheUndoOnce() {
        PendingAction action = new PendingAction(
                UUID.randomUUID(),
                alice,
                conversation,
                Optional.empty(),
                "poll_answer",
                json.createObjectNode().put("poll", "p-1"),
                "일정 조율에 답했어요",
                PendingAction.Status.DONE,
                T0,
                Optional.of(T0),
                Optional.of(json.createObjectNode().put("teamId", "t-1")),
                Optional.empty(),
                Optional.of(new PendingAction.Automatic(
                        Optional.of(json.createObjectNode().put("before", "비밀답-undo")), Optional.empty())));
        store.save(action);
        rows.flush();

        PendingAction read = store.find(alice, action.id()).orElseThrow();
        assertThat(read.status()).isEqualTo(PendingAction.Status.DONE);
        assertThat(read.decidedAt()).contains(T0);
        assertThat(read.result().orElseThrow().get("teamId").asText()).isEqualTo("t-1");
        assertThat(read.automatic()
                        .orElseThrow()
                        .undo()
                        .orElseThrow()
                        .get("before")
                        .asText())
                .isEqualTo("비밀답-undo");
        assertThat(store.pending(alice, T0.minusSeconds(1))).isEmpty();
        String raw = jdbc.queryForObject(
                "SELECT encode(undo_enc, 'escape') FROM ai_pending_actions WHERE id = ?", String.class, action.id());
        assertThat(raw).doesNotContain("비밀답");

        assertThat(store.markUndone(bob, action.id(), T0.plusSeconds(5))).isFalse();
        assertThat(store.markUndone(alice, action.id(), T0.plusSeconds(5))).isTrue();
        assertThat(store.markUndone(alice, action.id(), T0.plusSeconds(6))).isFalse();
        assertThat(store.find(alice, action.id())
                        .orElseThrow()
                        .automatic()
                        .orElseThrow()
                        .undoneAt())
                .contains(T0.plusSeconds(5));

        store.clearUndone(alice, action.id());
        assertThat(store.find(alice, action.id())
                        .orElseThrow()
                        .automatic()
                        .orElseThrow()
                        .undoneAt())
                .isEmpty();
    }

    /** 사람이 누른 카드는 되돌린 것으로 적히지 않는다. */
    @Test
    void doesNotMarkAConfirmedCardAsUndone() {
        PendingAction action = offered();

        assertThat(store.find(alice, action.id()).orElseThrow().autoApplied()).isFalse();
        assertThat(store.markUndone(alice, action.id(), T0)).isFalse();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "t" + id);
        return id;
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentConversation;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 에이전트 대화·참조 표가 마이그레이션한 실제 표에서 주인으로 걸러지는지, 본문이 잠겨 들어가는지, 도구 호출과 결과의 짝이 그대로
 * 돌아오는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AssistantConversationPersistenceTest {

    private static final EntityKind SCHEDULE = new EntityKind("schedule", "s");
    private static final Instant T0 = Instant.parse("2026-10-27T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private AiConversationJpaRepository conversationRows;

    @Autowired
    private AiConversationMessageJpaRepository messageRows;

    @Autowired
    private InterpretationJobAnswerJpaRepository answerRows;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final ObjectMapper json = new ObjectMapper();
    private JpaConversationStore store;
    private JdbcConversationRefs refs;
    private UUID alice;
    private UUID bob;

    @BeforeEach
    void setUp() {
        store = new JpaConversationStore(
                conversationRows, messageRows, json, new TransactionTemplate(transactionManager));
        refs = new JdbcConversationRefs(jdbc);
        alice = user();
        bob = user();
    }

    @Test
    void keepsToolCallsAndResultsPairedAndInOrder() throws Exception {
        AgentConversation conversation = store.start(alice, AgentChannel.APP, T0);
        ToolCall call = new ToolCall("c1", "list_schedules", json.readTree("{\"from\":\"2026-11-02\"}"));

        store.append(
                conversation.id(),
                alice,
                "guide",
                List.of(
                        AgentMessage.user("다음 주 저녁 비어?"),
                        AgentMessage.assistant("", List.of(call)),
                        AgentMessage.toolResult("c1", "{\"items\":[{\"ref\":\"s1\",\"title\":\"치과\"}]}"),
                        AgentMessage.assistant("화요일이 비어 있어요.", List.of())),
                T0.plusSeconds(5));
        messageRows.flush();

        List<AgentMessage> lines = store.lastMessages(conversation.id(), alice, 10);
        assertThat(lines)
                .extracting(AgentMessage::role)
                .containsExactly(
                        AgentMessage.Role.USER,
                        AgentMessage.Role.ASSISTANT,
                        AgentMessage.Role.TOOL,
                        AgentMessage.Role.ASSISTANT);
        assertThat(lines.get(1).toolCalls()).singleElement().satisfies(stored -> {
            assertThat(stored.name()).isEqualTo("list_schedules");
            assertThat(stored.arguments().get("from").asText()).isEqualTo("2026-11-02");
        });
        assertThat(lines.get(2).toolCallId()).contains("c1");
        assertThat(store.latest(alice, AgentChannel.APP).orElseThrow().lastMessageAt())
                .isEqualTo(T0.plusSeconds(5));
    }

    @Test
    void sealsTheText() {
        AgentConversation conversation = store.start(alice, AgentChannel.APP, T0);

        store.append(conversation.id(), alice, "guide", List.of(AgentMessage.user("치과 예약")), T0);
        messageRows.flush();

        byte[] stored = jdbc.queryForObject(
                "SELECT content_enc FROM ai_conversation_messages WHERE conversation_id = ?",
                byte[].class,
                conversation.id());
        assertThat(new String(stored, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("치과");
    }

    @Test
    void nobodyReadsOrWritesSomeoneElsesConversation() {
        AgentConversation alices = store.start(alice, AgentChannel.APP, T0);
        store.append(alices.id(), alice, "guide", List.of(AgentMessage.user("앨리스의 말")), T0);

        store.append(alices.id(), bob, "guide", List.of(AgentMessage.user("밥이 끼워 넣은 말")), T0);
        messageRows.flush();

        assertThat(store.lastMessages(alices.id(), bob, 10)).isEmpty();
        assertThat(store.lastMessages(alices.id(), alice, 10))
                .extracting(AgentMessage::text)
                .containsExactly("앨리스의 말");
        assertThat(store.latest(bob, AgentChannel.APP)).isEmpty();
    }

    @Test
    void refsOpenOnlyInTheirOwnersConversation() {
        AgentConversation alices = store.start(alice, AgentChannel.APP, T0);
        AgentConversation bobs = store.start(bob, AgentChannel.APP, T0);
        UUID schedule = UUID.randomUUID();

        String ref = refs.register(alices.id(), alice, SCHEDULE, schedule);

        assertThat(ref).isEqualTo("s1");
        assertThat(refs.register(alices.id(), alice, SCHEDULE, schedule)).isEqualTo("s1");
        assertThat(refs.register(alices.id(), alice, SCHEDULE, UUID.randomUUID()))
                .isEqualTo("s2");
        assertThat(refs.resolve(alices.id(), alice, SCHEDULE, "s1")).contains(schedule);
        assertThat(refs.resolve(alices.id(), bob, SCHEDULE, "s1")).isEmpty();
        assertThat(refs.resolve(bobs.id(), bob, SCHEDULE, "s1")).isEmpty();
        assertThat(refs.resolve(alices.id(), alice, new EntityKind("team", "t"), "s1"))
                .isEmpty();
        assertThatThrownBy(() -> refs.register(alices.id(), bob, SCHEDULE, UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void removesInactiveConversationsWithTheirLinesAndRefs() {
        AgentConversation old = store.start(alice, AgentChannel.APP, T0.minusSeconds(40L * 24 * 3600));
        store.append(old.id(), alice, "guide", List.of(AgentMessage.user("옛 말")), T0.minusSeconds(40L * 24 * 3600));
        refs.register(old.id(), alice, SCHEDULE, UUID.randomUUID());
        AgentConversation recent = store.start(alice, AgentChannel.APP, T0);
        messageRows.flush();

        int removed = store.deleteInactiveSince(T0.minusSeconds(30L * 24 * 3600));

        assertThat(removed).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_conversation_messages", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ai_conversation_refs", Integer.class))
                .isZero();
        assertThat(store.latest(alice, AgentChannel.APP).orElseThrow().id()).isEqualTo(recent.id());
    }

    @Test
    void keepsEachRequestsWordsSealedAndOnlyForItsOwner() {
        UUID alicesJob = job(alice);
        UUID bobsJob = job(bob);
        JpaJobAnswers answers = new JpaJobAnswers(answerRows, jdbc);

        answers.save(alicesJob, "화요일 저녁이 비어 있어요.");
        answers.save(bobsJob, "밥의 답");
        answers.save(alicesJob, "화요일과 목요일 저녁이 비어 있어요.");
        answerRows.flush();

        assertThat(answers.answersOf(alice, List.of(alicesJob, bobsJob)))
                .containsExactly(java.util.Map.entry(alicesJob, "화요일과 목요일 저녁이 비어 있어요."));
        byte[] stored = jdbc.queryForObject(
                "SELECT answer_enc FROM interpretation_job_answers WHERE job_id = ?", byte[].class, alicesJob);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("화요일");
    }

    private UUID job(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at) VALUES (?, ?, 'text', 'RUNNING', ?)",
                id,
                owner,
                java.sql.Timestamp.from(T0));
        return id;
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "t" + id);
        return id;
    }
}

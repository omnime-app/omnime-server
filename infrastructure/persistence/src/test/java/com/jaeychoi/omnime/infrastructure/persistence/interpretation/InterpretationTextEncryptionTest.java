package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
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

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * <b>일정만 잠그면 절반만 막힌다.</b> 같은 문장이 제안·잡·받은 메시지에 그대로 남아 덤프 한 벌에서
 * 읽히는지 — 그리고 잠근 뒤에도 읽히는지 — 실제 Postgres에서 본다.
 *
 * <p>특히 {@code interpretations.result}는 <b>모델 원응답 전문</b>이라 제목·설명·장소가 통째로 들어 있다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class InterpretationTextEncryptionTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleProposalJpaRepository proposals;

    @Autowired
    private InterpretationJobJpaRepository jobs;

    @Autowired
    private InterpretationJobMessageJpaRepository messages;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createUser() {
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
    }

    /** 제안에 남는 넷과 원응답 전문까지 다섯 칸을 본다. */
    @Test
    void aProposalKeepsNoPlainTextWhenSaved() {
        UUID id = insertPlainProposal("산부인과 진료", "보험증 챙기기", "3층 접수처", "엄마 산부인과 예약 잡아줘");

        assertThat(rawOf("interpretations", "proposed_title_enc", id)).doesNotContain("산부인과");
        assertThat(rawOf("interpretations", "proposed_description_enc", id)).doesNotContain("보험증");
        assertThat(rawOf("interpretations", "proposed_location_enc", id)).doesNotContain("접수처");
        assertThat(rawOf("interpretations", "original_message_enc", id)).doesNotContain("산부인과");
        assertThat(rawOf("interpretations", "result_enc", id))
                .as("모델 원응답에는 제목이 통째로 들어 있다")
                .doesNotContain("산부인과");
    }

    @Test
    void aProposalReadsBackWhatWasSealed() {
        UUID id = insertPlainProposal("산부인과 진료", "보험증 챙기기", "3층 접수처", "엄마 산부인과 예약 잡아줘");

        ScheduleProposalEntity found = proposals.findById(id).orElseThrow();

        assertThat(found.toDomain(java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of())
                        .proposedSchedule()
                        .title())
                .isEqualTo("산부인과 진료");
    }

    /** 열쇠 번호가 복호화 없이 읽혀야 회전할 때 "몇 건 남았나"를 셀 수 있다. */
    @Test
    void theKeyVersionIsCountableFromSqlAlone() {
        UUID id = insertPlainProposal("무엇", null, null, "원문");

        assertThat(jdbc.queryForObject(
                        "SELECT get_byte(proposed_title_enc, 1) FROM interpretations WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    /** 요청의 글은 말마다 따로 잠긴다. 잡에는 글 칸이 없다. */
    @Test
    void aJobKeepsNoPlainInputWhenSaved() {
        UUID id = insertPlainJob("내일 3시 강남에서 미팅");

        assertThat(rawOfMessage("text_enc", id)).doesNotContain("강남");
        assertThat(messagesOf(id)).extracting(InterpretationMessage::text).containsExactly("내일 3시 강남에서 미팅");
    }

    /** 함께 보낸 메모도 잠근다. 칸 안은 JSON 배열이고, 읽으면 글과 쓴 시각이 그대로 돌아온다. */
    @Test
    void aJobKeepsItsMemosSealedAndReadsThemBack() {
        java.time.Instant writtenAt = java.time.Instant.parse("2026-09-20T04:05:00.123456Z");
        InterpretationJob job = save(InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        null,
                        "",
                        List.of(),
                        List.of(new WrittenNote("내일 강남에서 민지랑 저녁", writtenAt)),
                        java.time.Instant.now(),
                        null),
                false,
                false));

        assertThat(rawOfMessage("memos_enc", job.id())).doesNotContain("강남").doesNotContain("writtenAt");
        assertThat(messagesOf(job.id()).getFirst().memos())
                .containsExactly(new WrittenNote("내일 강남에서 민지랑 저녁", writtenAt));
    }

    /** 메모 없이 보낸 말은 칸이 비어 있다. */
    @Test
    void aJobWithoutMemosLeavesTheColumnEmpty() {
        UUID id = insertPlainJob("내일 3시 강남에서 미팅");

        assertThat(jdbc.queryForObject(
                        "SELECT memos_enc IS NULL FROM interpretation_job_messages WHERE job_id = ?",
                        Boolean.class,
                        id))
                .isTrue();
        assertThat(messagesOf(id).getFirst().memos()).isEmpty();
    }

    /** <b>저장 경로가 잠근다.</b> 평문 칸이 없어진 뒤로는 그것이 유일한 길이다. */
    private UUID insertPlainProposal(String title, String description, String location, String originalMessage) {
        ScheduleProposal proposal = new ScheduleProposal(
                UUID.randomUUID(),
                userId,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalStatus.PENDING,
                null,
                0.9,
                false,
                originalMessage,
                List.of(),
                new ScheduleDraft(
                        title,
                        OffsetDateTime.parse("2026-02-09T09:00:00+09:00"),
                        null,
                        null,
                        null,
                        null,
                        null,
                        location,
                        description,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                List.of(),
                new InterpretationTrace("test", "test", "{\"events\":[{\"schedule\":{\"title\":\"" + title + "\"}}]}"));
        proposals.saveAndFlush(ScheduleProposalEntity.from(proposal));
        return proposal.id();
    }

    private UUID insertPlainJob(String inputText) {
        return save(InterpretationJob.userSubmitted(
                        userId,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, inputText, List.of(), List.of(), java.time.Instant.now(), null),
                        false,
                        false))
                .id();
    }

    /** 실제 어댑터로 쓴다 — 잡과 말을 함께 넣는 것이 그쪽 일이다. */
    private InterpretationJob save(InterpretationJob job) {
        return new JpaInterpretationJobRepository(jobs, messages, new TransactionTemplate(transactionManager))
                .save(job);
    }

    private List<InterpretationMessage> messagesOf(UUID jobId) {
        return messages.findByJobIds(List.of(jobId)).stream()
                .map(InterpretationJobMessageEntity::toDomain)
                .toList();
    }

    private String rawOfMessage(String column, UUID jobId) {
        byte[] sealed = jdbc.queryForObject(
                "SELECT " + column + " FROM interpretation_job_messages WHERE job_id = ?", byte[].class, jobId);
        assertThat(sealed)
                .as("interpretation_job_messages." + column + " 가 비어 있다")
                .isNotNull();
        return new String(sealed, StandardCharsets.UTF_8);
    }

    private String rawOf(String table, String column, UUID id) {
        byte[] sealed = jdbc.queryForObject("SELECT " + column + " FROM " + table + " WHERE id = ?", byte[].class, id);
        assertThat(sealed).as(table + "." + column + " 가 비어 있다").isNotNull();
        return new String(sealed, StandardCharsets.UTF_8);
    }
}

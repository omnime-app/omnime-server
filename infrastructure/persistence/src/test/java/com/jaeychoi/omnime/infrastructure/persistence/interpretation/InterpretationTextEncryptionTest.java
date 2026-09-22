package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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
    private JdbcTemplate jdbc;

    private UUID userId;

    @BeforeEach
    void createUser() {
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
    }

    /** 제안에 남는 넷과 원응답 전문까지 다섯 칸을 본다. */
    @Test
    void aProposalKeepsNoPlainTextAfterBackfill() {
        UUID id = insertPlainProposal("산부인과 진료", "보험증 챙기기", "3층 접수처", "엄마 산부인과 예약 잡아줘");
        sealProposals();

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
        sealProposals();

        ScheduleProposalEntity found = proposals.findById(id).orElseThrow();

        assertThat(found.toDomain(java.util.List.of(), java.util.List.of(), java.util.List.of())
                        .proposedSchedule()
                        .title())
                .isEqualTo("산부인과 진료");
    }

    /** 열쇠 번호가 복호화 없이 읽혀야 회전할 때 "몇 건 남았나"를 셀 수 있다. */
    @Test
    void theKeyVersionIsCountableFromSqlAlone() {
        UUID id = insertPlainProposal("무엇", null, null, "원문");
        sealProposals();

        assertThat(jdbc.queryForObject(
                        "SELECT get_byte(proposed_title_enc, 1) FROM interpretations WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    /**
     * <b>제목이 없는 제안이 백필을 영영 안 끝나게 하면 안 된다.</b> 변경·취소 제안은 제목이 비어 있을
     * 수 있고, 그런 행까지 "아직 안 잠겼다"로 세면 0건에 닿지 못해 평문 칸을 영영 못 지운다.
     */
    @Test
    void aProposalWithoutATitleIsNotCountedAsUnsealed() {
        insertPlainProposal(null, null, null, "내일 일정 전부 미뤄줘");

        assertThat(proposals.countByProposedTitleEncIsNullAndProposedTitleIsNotNull())
                .isZero();
    }

    @Test
    void aJobKeepsNoPlainInputAfterBackfill() {
        UUID id = insertPlainJob("내일 3시 강남에서 미팅");
        sealJobs();

        assertThat(rawOf("interpretation_jobs", "input_text_enc", id)).doesNotContain("강남");
        assertThat(jobs.findById(id).orElseThrow().toDomain().inputText()).isEqualTo("내일 3시 강남에서 미팅");
    }

    /** 이미지만 보낸 잡은 입력 글이 없다. 조건에서 빠져야 0건에 닿는다. */
    @Test
    void aJobWithoutInputTextIsNotCountedAsUnsealed() {
        insertPlainJob(null);

        assertThat(jobs.countByInputTextEncIsNullAndInputTextIsNotNull()).isZero();
    }

    /** 백필이 닿기 전의 옛 행은 평문으로 읽혀야 이 배포를 되돌릴 수 있다. */
    @Test
    void anOldRowStillReads() {
        UUID id = insertPlainJob("아직 안 잠긴 입력");

        assertThat(jobs.findById(id).orElseThrow().toDomain().inputText()).isEqualTo("아직 안 잠긴 입력");
    }

    private void sealProposals() {
        proposals
                .findByProposedTitleEncIsNullAndProposedTitleIsNotNull(Limit.of(100))
                .forEach(entity -> {
                    entity.sealText();
                    proposals.save(entity);
                });
        proposals.flush();
    }

    private void sealJobs() {
        jobs.findByInputTextEncIsNullAndInputTextIsNotNull(Limit.of(100)).forEach(entity -> {
            entity.sealText();
            jobs.save(entity);
        });
        jobs.flush();
    }

    private UUID insertPlainProposal(String title, String description, String location, String originalMessage) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretations
                  (id, user_id, type, status, confidence, truncated, proposed_recurrence,
                   proposed_title, proposed_description, proposed_location, original_message, result,
                   proposed_start_at)
                VALUES (?, ?, 'CREATE', 'PENDING', 0.9, false, 'NONE', ?, ?, ?, ?, ?, NOW())
                """,
                id,
                userId,
                title,
                description,
                location,
                originalMessage,
                "{\"events\":[{\"schedule\":{\"title\":\"" + title + "\"}}]}");
        return id;
    }

    private UUID insertPlainJob(String inputText) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, input_text, status, attempts)
                VALUES (?, ?, 'TEXT', ?, 'PENDING', 0)
                """,
                id,
                userId,
                inputText);
        return id;
    }

    private String rawOf(String table, String column, UUID id) {
        byte[] sealed = jdbc.queryForObject("SELECT " + column + " FROM " + table + " WHERE id = ?", byte[].class, id);
        assertThat(sealed).as(table + "." + column + " 가 비어 있다").isNotNull();
        return new String(sealed, StandardCharsets.UTF_8);
    }
}

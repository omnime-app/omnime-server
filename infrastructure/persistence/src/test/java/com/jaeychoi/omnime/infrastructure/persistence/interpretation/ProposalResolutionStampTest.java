package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 제안이 정해진 시각({@code resolved_at})과 고쳐서 수락했는지({@code accepted_edited})는 도메인 모델에 없는 칸이고 트리거와
 * 조건부 UPDATE가 적는다. 상태를 바꾸는 길이 여럿이라(조건부 UPDATE·엔티티 저장) 길마다 실제 Postgres에서 확인한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class ProposalResolutionStampTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleProposalJpaRepository proposalJpaRepository;

    @Autowired
    private InterpretationAssetJpaRepository sourceAssetJpaRepository;

    @Autowired
    private InterpretationTargetCandidateJpaRepository targetCandidateJpaRepository;

    @Autowired
    private InterpretationTargetJpaRepository targetJpaRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private ScheduleProposalRepository proposals;
    private UUID userId;

    @BeforeEach
    void setUp() {
        proposals = new JpaScheduleProposalRepository(
                proposalJpaRepository, sourceAssetJpaRepository, targetCandidateJpaRepository, targetJpaRepository);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "정함-" + userId);
    }

    @Test
    @DisplayName("대기로 저장한 제안은 정해진 시각이 없고, 수락하면 찍힌다")
    void stampsTheMomentAPendingProposalIsAccepted() {
        ScheduleProposal saved = proposals.save(pending());

        assertThat(resolvedAt(saved.id())).isNull();

        proposals.compareAndSetStatus(saved.id(), userId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);

        assertThat(resolvedAt(saved.id())).isNotNull();
        assertThat(acceptedEdited(saved.id())).isFalse();
    }

    @Test
    @DisplayName("확인 없이 반영되어 수락으로 저장된 제안은 저장될 때 정해진 것이다")
    void stampsAProposalSavedAlreadyAccepted() {
        ScheduleProposal saved = proposals.save(pending().accepted());

        assertThat(resolvedAt(saved.id())).isNotNull();
    }

    /** 재시도가 옛 답을 거두는 길은 조건부 UPDATE가 아니라 엔티티 저장이다. 그 길도 찍혀야 한다. */
    @Test
    @DisplayName("엔티티 저장으로 거절해도 찍히고, 같은 상태를 다시 저장해도 시각이 밀리지 않는다")
    void stampsARejectionSavedThroughTheEntityAndKeepsItOnResave() {
        ScheduleProposal saved = proposals.save(pending());
        ScheduleProposal rejected = proposals.save(saved.rejected());
        jdbc.update("UPDATE interpretations SET resolved_at = '2026-09-01T00:00:00Z' WHERE id = ?", saved.id());

        proposals.save(rejected);

        assertThat(resolvedAt(saved.id())).isEqualTo(Timestamp.valueOf("2026-09-01 09:00:00"));
    }

    @Test
    @DisplayName("고쳐서 수락하면 수락과 함께 적히고, 대기로 되돌리면 둘 다 지워진다")
    void recordsAnEditedAcceptanceAndClearsItWhenReopened() {
        ScheduleProposal saved = proposals.save(pending());

        assertThat(proposals.acceptEdited(saved.id(), userId)).isTrue();

        assertThat(proposals.findByIdAndUserId(saved.id(), userId).orElseThrow().status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(acceptedEdited(saved.id())).isTrue();
        assertThat(resolvedAt(saved.id())).isNotNull();

        proposals.compareAndSetStatus(saved.id(), userId, ProposalStatus.ACCEPTED, ProposalStatus.PENDING);

        assertThat(acceptedEdited(saved.id())).isFalse();
        assertThat(resolvedAt(saved.id())).isNull();
    }

    @Test
    @DisplayName("이미 정해진 제안은 고쳐서 수락할 수 없다")
    void refusesToAcceptEditedWhenNotPending() {
        ScheduleProposal saved = proposals.save(pending());
        proposals.compareAndSetStatus(saved.id(), userId, ProposalStatus.PENDING, ProposalStatus.REJECTED);

        assertThat(proposals.acceptEdited(saved.id(), userId)).isFalse();
        assertThat(acceptedEdited(saved.id())).isFalse();
    }

    private Timestamp resolvedAt(UUID id) {
        // 세션 시간대를 고정해 비교를 시각 문자열에 묶지 않는다.
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT resolved_at AT TIME ZONE 'Asia/Seoul' AS at FROM interpretations WHERE id = ?", id);
        return (Timestamp) rows.getFirst().get("at");
    }

    private boolean acceptedEdited(UUID id) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT accepted_edited FROM interpretations WHERE id = ?", Boolean.class, id));
    }

    private ScheduleProposal pending() {
        ScheduleDraft draft = new ScheduleDraft(
                "스터디", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                userId,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "오늘 오후 4시 스터디",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }
}

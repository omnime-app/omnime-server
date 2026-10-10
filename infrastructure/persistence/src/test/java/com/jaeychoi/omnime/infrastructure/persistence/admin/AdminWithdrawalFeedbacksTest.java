package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedbackRepository.Position;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackSummary;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 운영 콘솔의 탈퇴 사유 읽기 — 기간의 양 끝, 새것부터의 넘기기, 목록에 글이 실리지 않는지를 실제 표에 건다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AdminWithdrawalFeedbacksTest {

    private static final Instant FROM = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-08T00:00:00Z");
    private static final MetricWindow WINDOW = new MetricWindow(FROM, TO);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcAdminWithdrawalFeedbacks feedbacks;
    private UUID member;

    @BeforeEach
    void setUp() {
        feedbacks = new JdbcAdminWithdrawalFeedbacks(new NamedParameterJdbcTemplate(jdbc));
        member = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", member, "탈퇴-" + member);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM withdrawal_feedback");
        jdbc.update("DELETE FROM users WHERE id = ?", member);
    }

    @Test
    void countsOnlyTheRangeWithItsStartAndWithoutItsEnd() {
        insert(null, "NOT_USING", null, FROM);
        insert(null, "NOT_USING", null, TO.minusSeconds(1));
        insert(null, "OTHER", "글", FROM.minusSeconds(1));
        insert(null, "OTHER", "글", TO);

        assertThat(feedbacks.countByReason(WINDOW)).containsExactlyEntriesOf(java.util.Map.of("NOT_USING", 2L));
    }

    @Test
    void pagesNewestFirstAndTheListNeverCarriesTheText() {
        UUID oldest = insert(member, "OTHER", "알림이 너무 많아요", FROM.plusSeconds(10));
        UUID middle = insert(null, "INCONVENIENT", null, FROM.plusSeconds(20));
        UUID newest = insert(member, "OTHER", null, FROM.plusSeconds(30));

        var first = feedbacks.findPage(WINDOW, Optional.empty(), 2);
        WithdrawalFeedbackSummary last = first.getLast();
        var rest = feedbacks.findPage(WINDOW, Optional.of(new Position(last.withdrawnAt(), last.id())), 2);

        assertThat(first).extracting(WithdrawalFeedbackSummary::id).containsExactly(newest, middle);
        assertThat(rest).extracting(WithdrawalFeedbackSummary::id).containsExactly(oldest);
        assertThat(rest.getFirst().hasDetail()).isTrue();
        assertThat(first.getFirst().hasDetail()).as("OTHER라도 글이 없으면 false").isFalse();
        assertThat(first.get(1).userId()).isNull();
        assertThat(WithdrawalFeedbackSummary.class.getRecordComponents())
                .extracting(component -> component.getName())
                .doesNotContain("detail");
    }

    @Test
    void readsTheLatestRowOfAPersonWithoutTheTextAndOneRowWithIt() {
        insert(member, "NOT_USING", null, FROM.plusSeconds(10));
        UUID latest = insert(member, "OTHER", "알림이 너무 많아요", FROM.plusSeconds(20));

        assertThat(feedbacks.findLatestOf(member)).get().satisfies(found -> {
            assertThat(found.id()).isEqualTo(latest);
            assertThat(found.hasDetail()).isTrue();
        });
        assertThat(feedbacks.findById(latest)).get().satisfies(found -> {
            assertThat(found.detail()).isEqualTo("알림이 너무 많아요");
            assertThat(found.daysSinceSignup()).isEqualTo(3);
            assertThat(found.userId()).isEqualTo(member);
        });
        assertThat(feedbacks.findById(UUID.randomUUID())).isEmpty();
        assertThat(feedbacks.findLatestOf(UUID.randomUUID())).isEmpty();
    }

    private UUID insert(UUID userId, String reason, String detail, Instant withdrawnAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO withdrawal_feedback (id, user_id, reason, detail, days_since_signup, withdrawn_at)"
                        + " VALUES (?, ?, ?, ?, 3, ?)",
                id,
                userId,
                reason,
                detail,
                withdrawnAt.atOffset(ZoneOffset.UTC));
        return id;
    }
}

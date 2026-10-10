package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedback;
import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedbackRepository;
import com.jaeychoi.omnime.domain.admin.withdrawal.WithdrawalFeedbackSummary;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 탈퇴 사유 읽기. 기간은 {@code withdrawn_at}에 건다 — 시작은 들고 끝은 들지 않는다(다른 운영 지표와 같다).
 *
 * <p><b>목록과 회원 상세는 글 칸을 읽지도 않는다</b> — 있는지만({@code has_detail}) 본다. 글은 {@link #findById}만 싣는다.
 *
 * <p>정렬은 {@code (withdrawn_at, id)} 내림차순이다. 같은 순간에 탈퇴한 두 줄의 순서가 페이지마다 달라지지 않게 id를 함께 건다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminWithdrawalFeedbacks implements AdminWithdrawalFeedbackRepository {

    private static final String SUMMARY_COLUMNS =
            "id, user_id, reason, detail IS NOT NULL AS has_detail, days_since_signup, withdrawn_at, restored_at";
    private static final String DETAIL_COLUMNS =
            "id, user_id, reason, detail, days_since_signup, withdrawn_at, restored_at";

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Map<String, Long> countByReason(MetricWindow window) {
        Map<String, Long> counts = new HashMap<>();
        jdbc.query(
                """
                SELECT reason, COUNT(*) AS n FROM withdrawal_feedback
                 WHERE withdrawn_at >= :from AND withdrawn_at < :to
                 GROUP BY reason
                """,
                window(window),
                rs -> {
                    counts.put(rs.getString("reason"), rs.getLong("n"));
                });
        return counts;
    }

    @Override
    public List<WithdrawalFeedbackSummary> findPage(MetricWindow window, Optional<Position> after, int limit) {
        MapSqlParameterSource params = window(window).addValue("limit", limit);
        String afterClause = "";
        if (after.isPresent()) {
            afterClause = " AND (withdrawn_at, id) < (:afterAt, :afterId)";
            params.addValue("afterAt", after.get().withdrawnAt().atOffset(ZoneOffset.UTC))
                    .addValue("afterId", after.get().id());
        }
        return jdbc.query(
                "SELECT " + SUMMARY_COLUMNS + " FROM withdrawal_feedback"
                        + " WHERE withdrawn_at >= :from AND withdrawn_at < :to" + afterClause
                        + " ORDER BY withdrawn_at DESC, id DESC LIMIT :limit",
                params,
                (rs, i) -> summary(rs));
    }

    @Override
    public Optional<WithdrawalFeedbackSummary> findLatestOf(UUID userId) {
        return jdbc
                .query(
                        "SELECT " + SUMMARY_COLUMNS + " FROM withdrawal_feedback WHERE user_id = :userId"
                                + " ORDER BY withdrawn_at DESC, id DESC LIMIT 1",
                        new MapSqlParameterSource("userId", userId),
                        (rs, i) -> summary(rs))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<AdminWithdrawalFeedback> findById(UUID id) {
        return jdbc
                .query(
                        "SELECT " + DETAIL_COLUMNS + " FROM withdrawal_feedback WHERE id = :id",
                        new MapSqlParameterSource("id", id),
                        (rs, i) -> detail(rs))
                .stream()
                .findFirst();
    }

    private static MapSqlParameterSource window(MetricWindow window) {
        return new MapSqlParameterSource("from", window.from().atOffset(ZoneOffset.UTC))
                .addValue("to", window.to().atOffset(ZoneOffset.UTC));
    }

    private static WithdrawalFeedbackSummary summary(ResultSet rs) throws SQLException {
        return new WithdrawalFeedbackSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("reason"),
                rs.getBoolean("has_detail"),
                rs.getInt("days_since_signup"),
                rs.getObject("withdrawn_at", OffsetDateTime.class).toInstant(),
                restoredAt(rs));
    }

    private static AdminWithdrawalFeedback detail(ResultSet rs) throws SQLException {
        return new AdminWithdrawalFeedback(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("reason"),
                rs.getString("detail"),
                rs.getInt("days_since_signup"),
                rs.getObject("withdrawn_at", OffsetDateTime.class).toInstant(),
                restoredAt(rs));
    }

    private static Instant restoredAt(ResultSet rs) throws SQLException {
        OffsetDateTime restoredAt = rs.getObject("restored_at", OffsetDateTime.class);
        return restoredAt == null ? null : restoredAt.toInstant();
    }
}

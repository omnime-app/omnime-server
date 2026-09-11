package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.job.QuotaResetRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 초기화 기록. 쓰기는 {@code INSERT ... SELECT}로 <b>살아 있는 회원일 때만</b> 한 행을 만든다 — 먼저 읽어
 * 보고 쓰면 그사이에 탈퇴한 회원에게 초기화가 남는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcQuotaResetRepository implements QuotaResetRepository {

    private final JdbcTemplate jdbc;

    @Override
    public Optional<Instant> latestResetAt(UUID userId) {
        OffsetDateTime latest = jdbc.queryForObject(
                "SELECT max(reset_at) FROM interpretation_quota_resets WHERE user_id = ?",
                (rs, rowNumber) -> rs.getObject(1, OffsetDateTime.class),
                userId);
        return Optional.ofNullable(latest).map(OffsetDateTime::toInstant);
    }

    @Override
    public boolean record(UUID userId, UUID adminId, Instant resetAt) {
        return jdbc.update(
                        """
                        INSERT INTO interpretation_quota_resets (id, user_id, admin_id, reset_at)
                        SELECT ?, id, ?, ? FROM users WHERE id = ? AND deleted_at IS NULL
                        """,
                        UuidV7.generate(resetAt),
                        adminId,
                        resetAt.atOffset(ZoneOffset.UTC),
                        userId)
                > 0;
    }
}

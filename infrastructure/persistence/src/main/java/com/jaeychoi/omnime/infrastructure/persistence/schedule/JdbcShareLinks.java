package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LockedSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkTokens;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 초대 링크. SQL로 쓴다 — 링크·멤버 행은 일정 엔티티의 일부가 아니고, 잠금도 {@code @Version}을 올리지 않는
 * {@code SELECT … FOR UPDATE}여야 한다(누가 들어왔다고 편집 중인 사람이 충돌하지 않게).
 *
 * <p>토큰은 해시(찾기)와 암호문(소유자에게 다시 보여 주기)으로만 둔다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcShareLinks implements ShareLinks {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    @Override
    public Optional<ShareLink> findByTokenHash(byte[] tokenHash) {
        return jdbc
                .query(
                        "SELECT * FROM schedule_share_links WHERE token_hash = :hash",
                        new MapSqlParameterSource("hash", tokenHash),
                        (rs, rowNum) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<IssuedShareLink> liveLinksOf(UUID scheduleId, Instant now) {
        return jdbc.query(
                """
                SELECT * FROM schedule_share_links
                 WHERE schedule_id = :scheduleId AND revoked_at IS NULL AND expires_at > :now
                 ORDER BY created_at, id
                """,
                new MapSqlParameterSource("scheduleId", scheduleId).addValue("now", at(now)),
                (rs, rowNum) -> new IssuedShareLink(row(rs), cipher.open(rs.getBytes("token_enc"))));
    }

    @Override
    public <T> Optional<T> locked(UUID scheduleId, Function<LockedSharing, T> work) {
        return transactions.execute(status -> {
            List<Locked> found = jdbc.query(
                    "SELECT user_id, source FROM schedules WHERE id = :scheduleId FOR UPDATE",
                    new MapSqlParameterSource("scheduleId", scheduleId),
                    (rs, rowNum) -> new Locked(
                            scheduleId,
                            rs.getObject("user_id", UUID.class),
                            "IMPORTED".equals(rs.getString("source"))));
            return found.isEmpty() ? Optional.<T>empty() : Optional.ofNullable(work.apply(found.getFirst()));
        });
    }

    @Override
    public int deleteEndedBefore(Instant before) {
        return jdbc.update(
                "DELETE FROM schedule_share_links WHERE expires_at < :before OR revoked_at < :before",
                new MapSqlParameterSource("before", at(before)));
    }

    /** 잠근 일정 하나. 이 객체의 조회는 모두 {@link #locked}의 트랜잭션 안에서 돈다. */
    private final class Locked implements LockedSharing {

        private final UUID scheduleId;
        private final UUID ownerId;
        private final boolean readOnly;

        private Locked(UUID scheduleId, UUID ownerId, boolean readOnly) {
            this.scheduleId = scheduleId;
            this.ownerId = ownerId;
            this.readOnly = readOnly;
        }

        @Override
        public UUID scheduleId() {
            return scheduleId;
        }

        @Override
        public UUID ownerId() {
            return ownerId;
        }

        @Override
        public boolean readOnly() {
            return readOnly;
        }

        @Override
        public int memberCount() {
            return jdbc.queryForObject(
                    "SELECT COUNT(*) FROM schedule_members WHERE schedule_id = :scheduleId", schedule(), Integer.class);
        }

        @Override
        public Optional<ScheduleRole> memberRoleOf(UUID userId) {
            return jdbc
                    .queryForList(
                            "SELECT role FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :userId",
                            schedule().addValue("userId", userId),
                            String.class)
                    .stream()
                    .findFirst()
                    .map(ScheduleRole::valueOf);
        }

        @Override
        public int liveLinkCount(Instant now) {
            return jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM schedule_share_links
                     WHERE schedule_id = :scheduleId AND revoked_at IS NULL AND expires_at > :now
                    """,
                    schedule().addValue("now", at(now)),
                    Integer.class);
        }

        @Override
        public Optional<ShareLink> link(UUID linkId) {
            return jdbc
                    .query(
                            "SELECT * FROM schedule_share_links WHERE id = :linkId AND schedule_id = :scheduleId",
                            schedule().addValue("linkId", linkId),
                            (rs, rowNum) -> row(rs))
                    .stream()
                    .findFirst();
        }

        @Override
        public List<IssuedShareLink> liveLinks(Instant now) {
            return liveLinksOf(scheduleId, now);
        }

        @Override
        public void changeRole(UUID linkId, ScheduleRole role) {
            jdbc.update(
                    "UPDATE schedule_share_links SET role = :role WHERE id = :linkId AND schedule_id = :scheduleId",
                    schedule().addValue("linkId", linkId).addValue("role", role.name()));
        }

        /**
         * 소유자 단위 잠금을 먼저 건다 — 일정 행 잠금은 일정마다라, 두 일정에서 동시에 첫 링크를 만들면 둘 다 한도 아래를 본다.
         * 링크 쪽은 만든 사람(= 소유자) 색인으로, 멤버 쪽은 소유자의 일정과 이어 센다.
         */
        @Override
        public int sharedScheduleCountOfOwner(Instant now) {
            MapSqlParameterSource params = new MapSqlParameterSource("ownerId", ownerId).addValue("now", at(now));
            jdbc.query(
                    "SELECT pg_advisory_xact_lock(hashtext('share-owner:' || CAST(:ownerId AS text)))",
                    params,
                    rs -> {});
            return jdbc.queryForObject(
                    """
                    SELECT COUNT(*) FROM (
                        SELECT l.schedule_id FROM schedule_share_links l
                         WHERE l.created_by = :ownerId AND l.revoked_at IS NULL AND l.expires_at > :now
                        UNION
                        SELECT m.schedule_id FROM schedule_members m
                          JOIN schedules s ON s.id = m.schedule_id
                         WHERE s.user_id = :ownerId
                    ) shared
                    """,
                    params,
                    Integer.class);
        }

        @Override
        public void insertLink(ShareLink link, String token) {
            jdbc.update(
                    """
                    INSERT INTO schedule_share_links
                        (id, schedule_id, token_hash, token_enc, role, created_by, created_at, expires_at)
                    VALUES (:id, :scheduleId, :hash, :enc, :role, :createdBy, :createdAt, :expiresAt)
                    """,
                    schedule()
                            .addValue("id", link.id())
                            .addValue("hash", ShareLinkTokens.hash(token))
                            .addValue("enc", cipher.seal(token))
                            .addValue("role", link.role().name())
                            .addValue("createdBy", link.createdBy())
                            .addValue("createdAt", at(link.createdAt()))
                            .addValue("expiresAt", at(link.expiresAt())));
        }

        @Override
        public boolean revoke(UUID linkId, Instant now) {
            return jdbc.update(
                            """
                            UPDATE schedule_share_links SET revoked_at = :now
                             WHERE id = :linkId AND schedule_id = :scheduleId AND revoked_at IS NULL
                            """,
                            schedule().addValue("linkId", linkId).addValue("now", at(now)))
                    > 0;
        }

        @Override
        public void addMember(UUID userId, ScheduleRole role, UUID viaLinkId, Instant now) {
            jdbc.update(
                    """
                    INSERT INTO schedule_members (schedule_id, user_id, role, category_id, joined_via, joined_at)
                    VALUES (:scheduleId, :userId, :role, NULL, :via, :now)
                    """,
                    schedule()
                            .addValue("userId", userId)
                            .addValue("role", role.name())
                            .addValue("via", viaLinkId)
                            .addValue("now", at(now)));
        }

        @Override
        public boolean changeMemberRole(UUID userId, ScheduleRole role) {
            return jdbc.update(
                            """
                            UPDATE schedule_members SET role = :role
                             WHERE schedule_id = :scheduleId AND user_id = :userId
                            """,
                            schedule().addValue("userId", userId).addValue("role", role.name()))
                    > 0;
        }

        /** 알림 행은 외래 키가 함께 지운다. */
        @Override
        public boolean removeMember(UUID userId) {
            return jdbc.update(
                            "DELETE FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :userId",
                            schedule().addValue("userId", userId))
                    > 0;
        }

        @Override
        public int stopSharing(Instant now) {
            jdbc.update(
                    """
                    UPDATE schedule_share_links SET revoked_at = :now
                     WHERE schedule_id = :scheduleId AND revoked_at IS NULL
                    """,
                    schedule().addValue("now", at(now)));
            return jdbc.update("DELETE FROM schedule_members WHERE schedule_id = :scheduleId", schedule());
        }

        private MapSqlParameterSource schedule() {
            return new MapSqlParameterSource("scheduleId", scheduleId);
        }
    }

    private static ShareLink row(ResultSet rs) throws SQLException {
        OffsetDateTime revokedAt = rs.getObject("revoked_at", OffsetDateTime.class);
        return new ShareLink(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                ScheduleRole.valueOf(rs.getString("role")),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                revokedAt == null ? null : revokedAt.toInstant());
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

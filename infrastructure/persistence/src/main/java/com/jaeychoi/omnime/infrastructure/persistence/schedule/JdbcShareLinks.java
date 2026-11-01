package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LiveLinkSpan;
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
 * <p>토큰은 해시(찾기)와 암호문(소유자에게 다시 보여 주기)으로만 둔다. 보낸 곳의 이름도 사용자가 적은 글이라 잠가 둔다.
 *
 * <p><b>끝 시각이 빈 링크는 끄기 전까지 켜져 있다.</b> 켜진 링크를 세는 곳은 전부 {@link #LIVE}를 쓴다 — 한 곳이라도
 * {@code expires_at > :now}만 보면 무기한 링크가 그 셈에서 조용히 빠진다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcShareLinks implements ShareLinks {

    /** 켜진 링크. 끝 시각이 비어 있으면 끄기 전까지 켜져 있다. */
    static final String LIVE = "revoked_at IS NULL AND (expires_at IS NULL OR expires_at > :now)";

    /** 링크 한 줄과, 지금 함께하는 사람 중 그 링크로 들어온 수. */
    private static final String WITH_JOINED =
            "SELECT l.*, (SELECT COUNT(*) FROM schedule_members m WHERE m.joined_via = l.id) AS joined"
                    + " FROM schedule_share_links l";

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
                WITH_JOINED
                        + """
                         WHERE l.schedule_id = :scheduleId
                           AND l.revoked_at IS NULL AND (l.expires_at IS NULL OR l.expires_at > :now)
                         ORDER BY l.created_at, l.id
                        """,
                new MapSqlParameterSource("scheduleId", scheduleId).addValue("now", at(now)),
                (rs, rowNum) ->
                        new IssuedShareLink(row(rs), cipher.open(rs.getBytes("token_enc")), rs.getInt("joined")));
    }

    @Override
    public Map<UUID, LiveLinkSpan> liveLinkSpansOf(Collection<UUID> scheduleIds, Instant now) {
        Map<UUID, LiveLinkSpan> spans = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return spans;
        }
        jdbc.query(
                """
                SELECT schedule_id, BOOL_OR(expires_at IS NULL) AS forever, MAX(expires_at) AS until
                  FROM schedule_share_links
                 WHERE schedule_id IN (:ids) AND %s
                 GROUP BY schedule_id
                """
                        .formatted(LIVE),
                new MapSqlParameterSource("ids", scheduleIds).addValue("now", at(now)),
                rs -> {
                    OffsetDateTime until = rs.getObject("until", OffsetDateTime.class);
                    spans.put(
                            rs.getObject("schedule_id", UUID.class),
                            new LiveLinkSpan(rs.getBoolean("forever") || until == null ? null : until.toInstant()));
                });
        return spans;
    }

    @Override
    public Map<UUID, String> labelsOf(UUID scheduleId) {
        Map<UUID, String> labels = new HashMap<>();
        jdbc.query(
                "SELECT id, label_enc FROM schedule_share_links WHERE schedule_id = :scheduleId AND label_enc IS NOT NULL",
                new MapSqlParameterSource("scheduleId", scheduleId),
                rs -> {
                    labels.put(rs.getObject("id", UUID.class), cipher.open(rs.getBytes("label_enc")));
                });
        return labels;
    }

    @Override
    public int joinedVia(UUID linkId) {
        return countJoinedVia(linkId);
    }

    private int countJoinedVia(UUID linkId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM schedule_members WHERE joined_via = :linkId",
                new MapSqlParameterSource("linkId", linkId),
                Integer.class);
    }

    @Override
    public <T> Optional<T> locked(UUID scheduleId, Function<LockedSharing, T> work) {
        return transactions.execute(status -> {
            List<Locked> found = jdbc.query(
                    "SELECT user_id, EXISTS (SELECT 1 FROM schedule_origins o WHERE o.schedule_id = schedules.id"
                            + " AND o.kind = 'CALENDAR_SERVER')"
                            + " OR EXISTS (SELECT 1 FROM roster_cells c WHERE c.schedule_id = schedules.id)"
                            + " AS read_only FROM schedules"
                            + " WHERE id = :scheduleId AND deleted_at IS NULL FOR UPDATE",
                    new MapSqlParameterSource("scheduleId", scheduleId),
                    (rs, rowNum) ->
                            new Locked(scheduleId, rs.getObject("user_id", UUID.class), rs.getBoolean("read_only")));
            return found.isEmpty() ? Optional.<T>empty() : Optional.ofNullable(work.apply(found.getFirst()));
        });
    }

    @Override
    public int deleteEndedBefore(Instant before) {
        return jdbc.update(
                """
                DELETE FROM schedule_share_links
                 WHERE (expires_at IS NOT NULL AND expires_at < :before) OR revoked_at < :before
                """,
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
        public int joinedVia(UUID linkId) {
            return countJoinedVia(linkId);
        }

        @Override
        public int liveLinkCount(Instant now) {
            return jdbc.queryForObject(
                    "SELECT COUNT(*) FROM schedule_share_links WHERE schedule_id = :scheduleId AND " + LIVE,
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
        public void changeLink(
                UUID linkId,
                ScheduleRole role,
                String label,
                HiddenFields hidden,
                Integer maxJoins,
                Instant expiresAt) {
            jdbc.update(
                    """
                    UPDATE schedule_share_links SET role = :role, label_enc = :label, hidden_fields = :hidden,
                           max_joins = :maxJoins, expires_at = :expiresAt
                     WHERE id = :linkId AND schedule_id = :scheduleId
                    """,
                    schedule()
                            .addValue("linkId", linkId)
                            .addValue("role", role.name())
                            .addValue("label", cipher.seal(label))
                            .addValue("hidden", hidden.commaSeparated().orElse(null))
                            .addValue("maxJoins", maxJoins)
                            .addValue("expiresAt", expiresAt == null ? null : at(expiresAt)));
        }

        /**
         * 소유자 단위 잠금을 먼저 건다 — 일정 행 잠금은 일정마다라, 두 일정에서 동시에 첫 링크를 만들면 둘 다 한도 아래를 본다.
         * 링크 쪽은 만든 사람(= 소유자) 색인으로, 멤버 쪽은 소유자의 일정과 이어 센다. 모임 일정의 참여자는 공유가 아니라 세지 않는다.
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
                          JOIN schedules ls ON ls.id = l.schedule_id AND ls.deleted_at IS NULL
                         WHERE l.created_by = :ownerId AND l.revoked_at IS NULL
                           AND (l.expires_at IS NULL OR l.expires_at > :now)
                        UNION
                        SELECT m.schedule_id FROM schedule_members m
                          JOIN schedules s ON s.id = m.schedule_id
                         WHERE s.user_id = :ownerId AND s.deleted_at IS NULL
                           AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)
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
                        (id, schedule_id, token_hash, token_enc, role, created_by, created_at, expires_at,
                         max_joins, label_enc, hidden_fields)
                    VALUES (:id, :scheduleId, :hash, :enc, :role, :createdBy, :createdAt, :expiresAt,
                            :maxJoins, :label, :hidden)
                    """,
                    schedule()
                            .addValue("id", link.id())
                            .addValue("hash", ShareLinkTokens.hash(token))
                            .addValue("enc", cipher.seal(token))
                            .addValue("role", link.role().name())
                            .addValue("createdBy", link.createdBy())
                            .addValue("createdAt", at(link.createdAt()))
                            .addValue("expiresAt", link.expiresAt() == null ? null : at(link.expiresAt()))
                            .addValue("maxJoins", link.maxJoins())
                            .addValue("label", cipher.seal(link.label()))
                            .addValue("hidden", link.hidden().commaSeparated().orElse(null)));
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
        public void addMember(UUID userId, ScheduleRole role, UUID viaLinkId, HiddenFields hidden, Instant now) {
            jdbc.update(
                    """
                    INSERT INTO schedule_members
                        (schedule_id, user_id, role, category_id, joined_via, joined_at, hidden_fields)
                    VALUES (:scheduleId, :userId, :role, NULL, :via, :now, :hidden)
                    """,
                    schedule()
                            .addValue("userId", userId)
                            .addValue("role", role.name())
                            .addValue("via", viaLinkId)
                            .addValue("now", at(now))
                            .addValue("hidden", hidden.commaSeparated().orElse(null)));
            CheckPeriodsSql.openIfChecking(jdbc, scheduleId, userId, role);
        }

        @Override
        public boolean changeMemberRole(UUID userId, ScheduleRole role) {
            boolean changed = jdbc.update(
                            """
                            UPDATE schedule_members SET role = :role
                             WHERE schedule_id = :scheduleId AND user_id = :userId
                            """,
                            schedule().addValue("userId", userId).addValue("role", role.name()))
                    > 0;
            if (changed) {
                CheckPeriodsSql.follow(jdbc, scheduleId, userId, role);
            }
            return changed;
        }

        /** 알림 행은 외래 키가 함께 지운다. */
        @Override
        public boolean removeMember(UUID userId) {
            CheckPeriodsSql.close(jdbc, scheduleId, userId);
            return jdbc.update(
                            "DELETE FROM schedule_members WHERE schedule_id = :scheduleId AND user_id = :userId",
                            schedule().addValue("userId", userId))
                    > 0;
        }

        @Override
        public int stopSharing() {
            jdbc.update("DELETE FROM schedule_share_links WHERE schedule_id = :scheduleId", schedule());
            CheckPeriodsSql.closeAllIn(jdbc, scheduleId);
            return jdbc.update("DELETE FROM schedule_members WHERE schedule_id = :scheduleId", schedule());
        }

        private MapSqlParameterSource schedule() {
            return new MapSqlParameterSource("scheduleId", scheduleId);
        }
    }

    private ShareLink row(ResultSet rs) throws SQLException {
        OffsetDateTime expiresAt = rs.getObject("expires_at", OffsetDateTime.class);
        OffsetDateTime revokedAt = rs.getObject("revoked_at", OffsetDateTime.class);
        byte[] label = rs.getBytes("label_enc");
        return new ShareLink(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                ScheduleRole.valueOf(rs.getString("role")),
                rs.getObject("created_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                expiresAt == null ? null : expiresAt.toInstant(),
                revokedAt == null ? null : revokedAt.toInstant(),
                rs.getObject("max_joins", Integer.class),
                label == null ? null : cipher.open(label),
                HiddenFields.parse(rs.getString("hidden_fields")));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}

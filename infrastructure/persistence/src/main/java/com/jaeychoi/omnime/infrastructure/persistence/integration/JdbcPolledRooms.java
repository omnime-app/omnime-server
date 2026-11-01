package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.poll.PollResult;
import com.jaeychoi.omnime.domain.integration.poll.PollTarget;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessage;
import com.jaeychoi.omnime.domain.integration.poll.PolledMessageOutbox;
import com.jaeychoi.omnime.domain.integration.poll.PolledRoomRepository;
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 주기적으로 읽는 방의 차례·지문·보낼 상자. 셋이 한 트랜잭션으로 바뀌어야 해서(읽은 결과를 반만 적으면 같은
 * 글을 두 번 싣거나 한 번도 싣지 않는다) 한 어댑터에 둔다.
 *
 * <p>JPA가 아니라 SQL로 쓴다. 집기는 {@code FOR UPDATE SKIP LOCKED}와 {@code UPDATE … RETURNING}을 한 문장에
 * 묶어야 하고, 지문은 방마다 수십 줄을 upsert한다 — 엔티티로 옮기면 둘 다 문장 수만 는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcPolledRooms implements PolledRoomRepository, PolledMessageOutbox {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    /**
     * 두 문장이다. 먼저 고른 방 가운데 차례 행이 없는 것(방금 고른 방)에 행을 만들고, 그다음 차례가 된 행을 집는다.
     * 집기는 다른 서버가 잠근 행을 건너뛰므로(SKIP LOCKED) 여러 대가 동시에 돌아도 같은 방을 둘이 집지 않는다.
     *
     * <p>고른 방·연결 상태를 매번 잇는다. 방을 뺐거나 연동이 다시 연결을 기다리면 차례가 와도 집히지 않는다.
     */
    @Override
    public List<PollTarget> claimDue(Collection<String> providerKeys, Instant now, Instant claimedUntil, int limit) {
        if (providerKeys.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("providers", providerKeys)
                .addValue("now", at(now))
                .addValue("until", at(claimedUntil))
                .addValue("limit", limit);
        return transactions.execute(status -> {
            jdbc.update(
                    """
                    INSERT INTO integration_poll_rooms (connection_id, external_room_id, next_poll_at)
                    SELECT r.connection_id, r.external_room_id, :now
                      FROM integration_rooms r
                      JOIN integration_connections c ON c.id = r.connection_id
                      JOIN teams t ON t.id = c.team_id AND t.status = 'ACTIVE' AND """
                            + VisibleTeams.VISIBLE_T
                            + """
                     WHERE c.provider_key IN (:providers) AND c.status = 'CONNECTED'
                       AND c.disconnect_requested_at IS NULL
                    ON CONFLICT DO NOTHING
                    """,
                    params);
            return jdbc.query(
                    """
                    WITH due AS (
                        SELECT p.connection_id, p.external_room_id
                          FROM integration_poll_rooms p
                          JOIN integration_rooms r
                            ON r.connection_id = p.connection_id AND r.external_room_id = p.external_room_id
                          JOIN integration_connections c ON c.id = p.connection_id
                          JOIN teams t ON t.id = c.team_id AND t.status = 'ACTIVE' AND """
                            + VisibleTeams.VISIBLE_T
                            + """
                         WHERE c.provider_key IN (:providers) AND c.status = 'CONNECTED'
                           AND c.disconnect_requested_at IS NULL
                           AND p.next_poll_at <= :now
                           AND (p.claimed_until IS NULL OR p.claimed_until <= :now)
                         ORDER BY p.next_poll_at
                         LIMIT :limit
                           FOR UPDATE OF p SKIP LOCKED
                    )
                    UPDATE integration_poll_rooms p
                       SET claimed_until = :until
                      FROM due, integration_connections c
                     WHERE p.connection_id = due.connection_id
                       AND p.external_room_id = due.external_room_id
                       AND c.id = p.connection_id
                    RETURNING p.connection_id, c.user_id, c.provider_key, p.external_room_id, p.last_polled_at,
                              p.failures, p.next_poll_at
                    """,
                    params,
                    JdbcPolledRooms::target);
        });
    }

    @Override
    public Map<String, String> fingerprints(UUID connectionId, String externalRoomId) {
        Map<String, String> fingerprints = new HashMap<>();
        jdbc.query(
                """
                SELECT external_post_id, fingerprint FROM integration_poll_seen_posts
                 WHERE connection_id = :connectionId AND external_room_id = :roomId
                """,
                room(connectionId, externalRoomId),
                rs -> {
                    fingerprints.put(rs.getString("external_post_id"), rs.getString("fingerprint"));
                });
        return fingerprints;
    }

    /**
     * 차례를 먼저 적는다. 그 사이 사용자가 방을 뺐으면 행이 없어 0행이고, 그때는 지문도 보낼 글도 적지 않는다 —
     * 뺀 방의 글은 싣지 않는다.
     */
    @Override
    public void recordPoll(PollResult result) {
        transactions.executeWithoutResult(status -> {
            int updated = jdbc.update(
                    """
                    UPDATE integration_poll_rooms
                       SET last_polled_at = :polledAt, next_poll_at = :nextPollAt, failures = 0, claimed_until = NULL
                     WHERE connection_id = :connectionId AND external_room_id = :roomId
                    """,
                    room(result.connectionId(), result.externalRoomId())
                            .addValue("polledAt", at(result.polledAt()))
                            .addValue("nextPollAt", at(result.nextPollAt())));
            if (updated == 0) {
                return;
            }
            if (!result.fingerprints().isEmpty()) {
                jdbc.batchUpdate(
                        """
                        INSERT INTO integration_poll_seen_posts
                               (connection_id, external_room_id, external_post_id, fingerprint, seen_at)
                        VALUES (:connectionId, :roomId, :postId, :fingerprint, :seenAt)
                        ON CONFLICT (connection_id, external_room_id, external_post_id)
                        DO UPDATE SET fingerprint = EXCLUDED.fingerprint, seen_at = EXCLUDED.seen_at
                        """,
                        result.fingerprints().entrySet().stream()
                                .map(entry -> (SqlParameterSource) room(result.connectionId(), result.externalRoomId())
                                        .addValue("postId", entry.getKey())
                                        .addValue("fingerprint", entry.getValue())
                                        .addValue("seenAt", at(result.polledAt())))
                                .toArray(SqlParameterSource[]::new));
            }
            if (!result.fetched().isEmpty()) {
                // 같은 글의 같은 판이 이미 상자에 있으면(적기 전에 죽었다가 다시 읽은 경우) 한 번만 남는다.
                jdbc.batchUpdate(
                        """
                        INSERT INTO integration_poll_outbox
                               (id, connection_id, external_room_id, external_message_id, body_enc, occurred_at, fetched_at)
                        VALUES (:id, :connectionId, :roomId, :messageId, :body, :occurredAt, :fetchedAt)
                        ON CONFLICT (connection_id, external_message_id) DO NOTHING
                        """,
                        result.fetched().stream()
                                .map(message ->
                                        (SqlParameterSource) room(message.connectionId(), message.externalRoomId())
                                                .addValue("id", message.id())
                                                .addValue("messageId", message.externalMessageId())
                                                .addValue("body", cipher.seal(message.text()))
                                                .addValue("occurredAt", at(message.occurredAt()))
                                                .addValue("fetchedAt", at(message.fetchedAt())))
                                .toArray(SqlParameterSource[]::new));
            }
        });
    }

    @Override
    public void recordFailure(UUID connectionId, String externalRoomId, int failures, Instant nextPollAt) {
        jdbc.update(
                """
                UPDATE integration_poll_rooms
                   SET failures = :failures, next_poll_at = :nextPollAt, claimed_until = NULL
                 WHERE connection_id = :connectionId AND external_room_id = :roomId
                """,
                room(connectionId, externalRoomId)
                        .addValue("failures", failures)
                        .addValue("nextPollAt", at(nextPollAt)));
    }

    @Override
    public void release(UUID connectionId, String externalRoomId) {
        jdbc.update(
                """
                UPDATE integration_poll_rooms SET claimed_until = NULL
                 WHERE connection_id = :connectionId AND external_room_id = :roomId
                """,
                room(connectionId, externalRoomId));
    }

    /** 지문과 보내지 않은 글은 외래 키가 함께 지운다. */
    @Override
    public void retainOnly(UUID connectionId, Collection<String> externalRoomIds) {
        MapSqlParameterSource params = new MapSqlParameterSource("connectionId", connectionId);
        if (externalRoomIds.isEmpty()) {
            jdbc.update("DELETE FROM integration_poll_rooms WHERE connection_id = :connectionId", params);
            return;
        }
        jdbc.update(
                """
                DELETE FROM integration_poll_rooms
                 WHERE connection_id = :connectionId AND external_room_id NOT IN (:roomIds)
                """,
                params.addValue("roomIds", externalRoomIds));
    }

    @Override
    public int forgetSeenBefore(Instant cutoff) {
        return jdbc.update(
                "DELETE FROM integration_poll_seen_posts WHERE seen_at < :cutoff",
                new MapSqlParameterSource("cutoff", at(cutoff)));
    }

    @Override
    public List<PolledMessage> pending(int limit) {
        return jdbc.query(
                """
                SELECT id, connection_id, external_room_id, external_message_id, body_enc, occurred_at, fetched_at
                  FROM integration_poll_outbox
                 ORDER BY fetched_at, id
                 LIMIT :limit
                """,
                new MapSqlParameterSource("limit", limit),
                (rs, rowNum) -> new PolledMessage(
                        rs.getObject("id", UUID.class),
                        rs.getObject("connection_id", UUID.class),
                        rs.getString("external_room_id"),
                        rs.getString("external_message_id"),
                        cipher.open(rs.getBytes("body_enc")),
                        instant(rs, "occurred_at"),
                        instant(rs, "fetched_at")));
    }

    @Override
    public void delete(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        jdbc.update("DELETE FROM integration_poll_outbox WHERE id IN (:ids)", new MapSqlParameterSource("ids", ids));
    }

    private static PollTarget target(ResultSet rs, int rowNum) throws SQLException {
        return new PollTarget(
                rs.getObject("connection_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("provider_key"),
                rs.getString("external_room_id"),
                instant(rs, "last_polled_at"),
                rs.getInt("failures"));
    }

    private static MapSqlParameterSource room(UUID connectionId, String externalRoomId) {
        return new MapSqlParameterSource()
                .addValue("connectionId", connectionId)
                .addValue("roomId", externalRoomId);
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.domain.moderation.block.UserBlocks;
import com.jaeychoi.omnime.domain.notification.PushSenderBlocks;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 차단 표. 차단을 묻는 모듈이 여럿이라(일정의 보이기·대상, 모임의 초대, 푸시의 거르기) 이 어댑터의 판정을 설정이 포트마다 잘라 내보낸다 — 같은
 * 표의 같은 판정이 모듈마다 갈리지 않게. 이 클래스가 그 포트들을 직접 구현하지 않는 것은 한 빈이 여러 포트 타입에 걸리면 주입이 모호해지기
 * 때문이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcUserBlocks implements UserBlocks {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public UserBlock add(UserBlock block) {
        jdbc.update(
                """
                INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (:blocker, :blocked, :at)
                ON CONFLICT (blocker_id, blocked_id) DO NOTHING
                """,
                new MapSqlParameterSource("blocker", block.blockerId())
                        .addValue("blocked", block.blockedId())
                        .addValue("at", block.blockedAt().atOffset(ZoneOffset.UTC)));
        return find(block.blockerId(), block.blockedId()).orElse(block);
    }

    @Override
    public boolean remove(UUID blockerId, UUID blockedId) {
        return jdbc.update(
                        "DELETE FROM user_blocks WHERE blocker_id = :blocker AND blocked_id = :blocked",
                        pair(blockerId, blockedId))
                > 0;
    }

    @Override
    public Optional<UserBlock> find(UUID blockerId, UUID blockedId) {
        return jdbc
                .query(
                        "SELECT * FROM user_blocks WHERE blocker_id = :blocker AND blocked_id = :blocked",
                        pair(blockerId, blockedId),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<UserBlock> blockedBy(UUID blockerId) {
        return jdbc.query(
                "SELECT * FROM user_blocks WHERE blocker_id = :blocker ORDER BY created_at DESC, blocked_id",
                new MapSqlParameterSource("blocker", blockerId),
                (rs, i) -> row(rs));
    }

    /** 어느 쪽으로든 차단 관계인 사람 — 차단한 사람과 나를 차단한 사람({@link BlockedPeople}). */
    Set<UUID> relatedTo(UUID userId) {
        return new HashSet<>(jdbc.queryForList(
                """
                SELECT blocked_id FROM user_blocks WHERE blocker_id = :user
                UNION
                SELECT blocker_id FROM user_blocks WHERE blocked_id = :user
                """,
                new MapSqlParameterSource("user", userId),
                UUID.class));
    }

    /** 어느 쪽으로든 차단 관계인가({@link PushSenderBlocks}). */
    boolean eitherWay(UUID a, UUID b) {
        return !a.equals(b)
                && Boolean.TRUE.equals(jdbc.queryForObject(
                        """
                        SELECT EXISTS (SELECT 1 FROM user_blocks
                                        WHERE (blocker_id = :a AND blocked_id = :b)
                                           OR (blocker_id = :b AND blocked_id = :a))
                        """,
                        new MapSqlParameterSource("a", a).addValue("b", b),
                        Boolean.class));
    }

    /** {@code blocker}가 {@code blocked}를 차단했나({@link InviteBlocks}). */
    boolean blocked(UUID blocker, UUID blocked) {
        return find(blocker, blocked).isPresent();
    }

    private static MapSqlParameterSource pair(UUID blockerId, UUID blockedId) {
        return new MapSqlParameterSource("blocker", blockerId).addValue("blocked", blockedId);
    }

    private static UserBlock row(ResultSet rs) throws SQLException {
        return new UserBlock(
                rs.getObject("blocker_id", UUID.class),
                rs.getObject("blocked_id", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}

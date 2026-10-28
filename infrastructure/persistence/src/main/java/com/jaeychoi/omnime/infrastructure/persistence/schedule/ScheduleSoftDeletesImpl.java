package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;

/**
 * {@link ScheduleSoftDeletes}. JDBC 문장이라 먼저 영속성 컨텍스트를 내보내고, 지운 뒤에는 비운다(되살리기는 지운 일정을 엔티티로
 * 들고 있을 수 없어 비울 것이 없다) — 같은 트랜잭션에서 읽어 둔 엔티티가
 * 지운 일정을 다시 내주지 않게(옛 한 건 삭제의 {@code clearAutomatically}와 같다).
 */
class ScheduleSoftDeletesImpl implements ScheduleSoftDeletes {

    private final ScheduleDeletionSql sql;

    @PersistenceContext
    private EntityManager entityManager;

    ScheduleSoftDeletesImpl(NamedParameterJdbcTemplate jdbc) {
        this.sql = new ScheduleDeletionSql(jdbc);
    }

    @Override
    public int softDelete(UUID ownerId, Collection<UUID> ids, ScheduleDeletion deletion) {
        if (ids.isEmpty()) {
            return 0;
        }
        entityManager.flush();
        int deleted = sql.softDelete(ownerId, ids, deletion);
        entityManager.clear();
        return deleted;
    }

    @Override
    public List<UUID> reviveDevicePaired(UUID ownerId, String provider, Collection<String> eventIds) {
        entityManager.flush();
        return sql.reviveDevicePaired(ownerId, provider, eventIds);
    }

    @Override
    public Optional<UUID> reviveImported(UUID ownerId, String platform, String externalId) {
        entityManager.flush();
        return sql.reviveImported(ownerId, platform, externalId);
    }
}

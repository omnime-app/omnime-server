package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 서명 비밀값은 그 사람의 아이폰 캘린더 연결({@code calendar_connections}) 행의 {@code mark_secret}에 있다. 값은 계정에 붙지
 * 제공자에 붙지 않지만, 표시를 남기는(내보내는) 연동이 아이폰뿐이라 그 행에 둔다. 연결 행이 없으면 처음 발급할 때 만든다.
 *
 * <p>넣기와 되읽기가 한 트랜잭션이어야 겹친 첫 요청 중 진 쪽이 이긴 값을 그대로 읽어 간다. 포트 구현은 {@code final}이라
 * {@link TransactionTemplate}으로 명시한다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_sync_identities는 트리거가 맞춘다(V20261026_0727). B에서 그 트리거와 함께 지운다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcCalendarSyncIdentityRepository implements CalendarSyncIdentityRepository {

    /** 서명 비밀값을 드는 연결의 제공자. 바깥 캘린더에 표시를 남기는 연동이 이것뿐이다. */
    static final String MARKING_PROVIDER = "apple_local";

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public Optional<CalendarSyncIdentity> findByUserId(UUID userId) {
        return jdbc
                .queryForList(
                        """
                        SELECT mark_secret FROM calendar_connections
                         WHERE user_id = :userId AND provider_key = :provider AND mark_secret IS NOT NULL
                        """,
                        new MapSqlParameterSource().addValue("userId", userId).addValue("provider", MARKING_PROVIDER),
                        String.class)
                .stream()
                .findFirst()
                .map(secret -> new CalendarSyncIdentity(userId, secret));
    }

    /**
     * 이미 비밀값이 있으면 아무것도 바꾸지 않는다 — 덮어쓰면 그 값으로 서명해 기기 캘린더에 남긴 표시가 전부 남의 것으로 보인다.
     * 연결 행이 이미 있어도(짝이나 끄기가 먼저 만든 것) 비밀값이 비어 있을 때만 채운다. 판정은 연결 행의 유일 제약이 하고,
     * 겹친 요청은 상대의 결말을 기다렸다가 판정한다. 넣은 값이 아니라 되읽은 값을 돌려준다.
     */
    @Override
    public CalendarSyncIdentity insertIfAbsent(CalendarSyncIdentity identity) {
        return transactions.execute(status -> {
            jdbc.update(
                    """
                    INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at,
                                                      mark_secret)
                    VALUES (:id, :userId, :provider, 'DEVICE', 'TWO_WAY', NOW(), :secret)
                    ON CONFLICT (user_id, provider_key) DO UPDATE
                       SET mark_secret = EXCLUDED.mark_secret, updated_at = NOW()
                     WHERE calendar_connections.mark_secret IS NULL
                    """,
                    new MapSqlParameterSource()
                            .addValue("id", UUID.randomUUID())
                            .addValue("userId", identity.userId())
                            .addValue("provider", MARKING_PROVIDER)
                            .addValue("secret", identity.secret()));
            return findByUserId(identity.userId())
                    // 비밀값은 메시지에 넣지 않는다. 계정만으로 어느 행인지 특정된다.
                    .orElseThrow(() -> new IllegalStateException(
                            "Calendar sync identity is missing right after insert for user " + identity.userId()));
        });
    }

    /** 탈퇴 정리. 연결 행은 남기고 비밀값만 버린다. 없으면 조용히 아무 일도 하지 않는다. */
    @Override
    public void deleteByUserId(UUID userId) {
        jdbc.update(
                """
                UPDATE calendar_connections SET mark_secret = NULL, updated_at = NOW()
                 WHERE user_id = :userId AND provider_key = :provider AND mark_secret IS NOT NULL
                """,
                new MapSqlParameterSource().addValue("userId", userId).addValue("provider", MARKING_PROVIDER));
    }
}

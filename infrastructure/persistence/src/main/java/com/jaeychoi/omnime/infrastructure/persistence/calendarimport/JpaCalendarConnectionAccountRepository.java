package com.jaeychoi.omnime.infrastructure.persistence.calendarimport;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccount;
import com.jaeychoi.omnime.domain.integration.calendarimport.CalendarAccountRepository;

import lombok.RequiredArgsConstructor;

/**
 * {@link CalendarAccountRepository}의 어댑터. 계정은 서버가 읽는 캘린더 연결({@code calendar_connections}), 가져오는 캘린더는
 * {@code calendar_connection_calendars}, 가져오지 않기로 한 예약은 {@code calendar_event_links}의 SKIPPED 행이다. 쓰기는
 * {@link TransactionTemplate}으로 감싼다 — 이 어댑터는 스프링 프록시 뒤가 아니라 도메인 포트로 노출된다.
 *
 * <p>CALENDAR-TABLES-LEGACY: 옛 calendar_import_accounts·calendar_import_skipped_events는 트리거가 맞춘다
 * (V20261026_0727). B에서 그 트리거와 함께 지운다.
 */
@RequiredArgsConstructor
final class JpaCalendarConnectionAccountRepository implements CalendarAccountRepository {

    private final CalendarConnectionAccountJpaRepository accounts;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    @Override
    public Optional<CalendarAccount> findByUserIdAndProviderKey(UUID userId, String providerKey) {
        return accounts.findServer(userId, providerKey).map(this::toDomain);
    }

    @Override
    public List<CalendarAccount> findDue(Instant syncedBefore, int limit) {
        return accounts.findDue(syncedBefore, Pageable.ofSize(limit)).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public boolean tryClaim(UUID id, Instant now, Instant until) {
        Integer claimed = transactions.execute(status -> accounts.claim(id, now, until));
        return claimed != null && claimed > 0;
    }

    @Override
    public void release(UUID id) {
        transactions.executeWithoutResult(status -> accounts.release(id));
    }

    /**
     * 연결과 캘린더를 함께 쓴다. 다시 연결해 캘린더가 바뀌었으면 옛 캘린더 행은 지운다(계정당 캘린더 하나).
     *
     * <p>끄기 API는 캘린더 제공자면 무엇이든 받아서, 이 제공자로 끈 적이 있으면 같은 사람·제공자의 기기 연동 행이 먼저 있을 수
     * 있다. 그 행을 이 연결로 갈아 끼우고 끄기 세대는 옮긴다 — 사람·제공자마다 연결은 하나다.
     */
    @Override
    public CalendarAccount save(CalendarAccount account) {
        return transactions.execute(status -> {
            MapSqlParameterSource owner = new MapSqlParameterSource()
                    .addValue("id", account.id())
                    .addValue("userId", account.userId())
                    .addValue("providerKey", account.providerKey());
            List<Map<String, Object>> device = jdbc.queryForList(
                    """
                    SELECT generation, disconnected_at FROM calendar_connections
                     WHERE user_id = :userId AND provider_key = :providerKey AND reader = 'DEVICE' AND id <> :id
                       FOR UPDATE
                    """,
                    owner);
            if (!device.isEmpty()) {
                // 기기 연동 행에 이음이 있으면 갈아 끼우지 않는다 — 지우면 외래 키가 그 이음을 말없이 함께 지운다.
                Integer linked = jdbc.queryForObject(
                        """
                        SELECT count(*) FROM calendar_event_links l
                          JOIN calendar_connections c ON c.id = l.connection_id
                         WHERE c.user_id = :userId AND c.provider_key = :providerKey AND c.reader = 'DEVICE'
                        """,
                        owner,
                        Integer.class);
                if (linked != null && linked > 0) {
                    throw new IllegalStateException("Device connection with links blocks the server connection for "
                            + account.providerKey() + " of user " + account.userId());
                }
                jdbc.update(
                        """
                        DELETE FROM calendar_connections
                         WHERE user_id = :userId AND provider_key = :providerKey AND reader = 'DEVICE' AND id <> :id
                        """,
                        owner);
            }
            accounts.saveAndFlush(new CalendarConnectionAccountEntity(
                    account.id(),
                    account.userId(),
                    account.providerKey(),
                    account.username(),
                    account.password(),
                    account.status(),
                    account.connectedAt(),
                    account.lastSyncedAt(),
                    account.otherCalendarEventCount()));
            MapSqlParameterSource calendar = new MapSqlParameterSource()
                    .addValue("id", account.id())
                    .addValue("url", account.calendarUrl())
                    .addValue("name", account.calendarName());
            jdbc.update(
                    "DELETE FROM calendar_connection_calendars WHERE connection_id = :id AND external_calendar_id <> :url",
                    calendar);
            jdbc.update(
                    """
                    INSERT INTO calendar_connection_calendars (connection_id, external_calendar_id, name)
                    VALUES (:id, :url, :name)
                    ON CONFLICT (connection_id, external_calendar_id) DO UPDATE SET name = EXCLUDED.name
                    """,
                    calendar);
            if (!device.isEmpty()) {
                Map<String, Object> carried = device.getFirst();
                jdbc.update(
                        """
                        UPDATE calendar_connections SET generation = :generation, disconnected_at = :disconnectedAt
                         WHERE id = :id
                        """,
                        new MapSqlParameterSource()
                                .addValue("id", account.id())
                                .addValue("generation", carried.get("generation"))
                                .addValue("disconnectedAt", carried.get("disconnected_at")));
            }
            return accounts.findServerById(account.id())
                    .map(this::toDomain)
                    .orElseThrow(() ->
                            new IllegalStateException("Calendar account is missing right after save: " + account.id()));
        });
    }

    @Override
    public Map<String, String> findSkippedEvents(UUID accountId) {
        Map<String, String> skipped = new LinkedHashMap<>();
        jdbc.query(
                """
                SELECT external_event_id, remote_version FROM calendar_event_links
                 WHERE connection_id = :id AND state = 'SKIPPED'
                """,
                new MapSqlParameterSource("id", accountId),
                rs -> {
                    skipped.put(rs.getString("external_event_id"), rs.getString("remote_version"));
                });
        return skipped;
    }

    /**
     * 지우고 다시 넣는다. 한 계정의 목록은 많아야 수백 줄이고 계정 하나를 둘이 동시에 맞추지 않으므로(동기화 집기) 서로의
     * 쓰기와 부딪힐 일이 없다. 이어진(LINKED) 예약과 겹치면 넣지 않는다 — 한 예약은 이어졌거나 건너뛰었거나 둘 중 하나다.
     */
    @Override
    public void replaceSkippedEvents(UUID accountId, Map<String, String> skipped) {
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    "DELETE FROM calendar_event_links WHERE connection_id = :id AND state = 'SKIPPED'",
                    new MapSqlParameterSource("id", accountId));
            skipped.forEach((eventId, version) -> jdbc.update(
                    """
                    INSERT INTO calendar_event_links (id, connection_id, external_event_id, origin, state, remote_version,
                                                      last_synced_at)
                    VALUES (:linkId, :id, :eventId, 'IMPORTED', 'SKIPPED', :version, NOW())
                    ON CONFLICT (connection_id, external_event_id) DO NOTHING
                    """,
                    new MapSqlParameterSource()
                            .addValue("linkId", UUID.randomUUID())
                            .addValue("id", accountId)
                            .addValue("eventId", eventId)
                            .addValue("version", version)));
        });
    }

    @Override
    public Optional<CalendarAccount> markSynced(UUID id, Instant syncedAt) {
        return transactions.execute(status -> accounts.markSynced(id, syncedAt) == 0
                ? Optional.<CalendarAccount>empty()
                : accounts.findServerById(id).map(this::toDomain));
    }

    @Override
    public Optional<CalendarAccount> markNeedsReconnect(UUID id) {
        return transactions.execute(status -> accounts.markNeedsReconnect(id) == 0
                ? Optional.<CalendarAccount>empty()
                : accounts.findServerById(id).map(this::toDomain));
    }

    @Override
    public void deleteById(UUID id) {
        transactions.executeWithoutResult(status -> accounts.deleteServer(id));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        transactions.executeWithoutResult(status -> accounts.deleteAllServerByUserId(userId));
    }

    private CalendarAccount toDomain(CalendarConnectionAccountEntity entity) {
        Map<String, Object> calendar = jdbc
                .queryForList(
                        """
                        SELECT external_calendar_id, name FROM calendar_connection_calendars
                         WHERE connection_id = :id ORDER BY external_calendar_id LIMIT 1
                        """,
                        new MapSqlParameterSource("id", entity.id()))
                .stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Calendar account has no calendar: " + entity.id()));
        return new CalendarAccount(
                entity.id(),
                entity.userId(),
                entity.providerKey(),
                entity.username(),
                entity.password(),
                (String) calendar.get("external_calendar_id"),
                (String) calendar.get("name"),
                entity.status(),
                entity.connectedAt(),
                entity.lastSyncedAt(),
                entity.otherCalendarEventCount());
    }
}

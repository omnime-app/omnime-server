package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.directory.AdminUserCounts;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDetail;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDirectoryRepository;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIdentity;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserIntegration;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserSummary;
import com.jaeychoi.omnime.domain.admin.directory.MaskedEmail;
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 회원 훑기. 운영 지표와 같은 이유로 JPA가 아니라 {@link JdbcTemplate}이다 — 돌아오는 것이 애그리거트가
 * 아니라 여러 표를 가로지른 요약이고, 그것을 엔티티로 실어 나르려면 화면 모양의 엔티티를 만들어야
 * 한다.
 *
 * <p><b>목록은 질의 하나다.</b> 사람마다 세면 페이지를 넘길 때마다 집계가 스무 번씩 돈다. 곁줄
 * ({@code LATERAL})로 사람 하나에 붙는 값을 한 번에 끌어온다.
 *
 * <p><b>이메일은 여기서 가린다.</b> 원문이 이 클래스 밖으로 나가지 않으므로, 위에서 실수로 흘릴
 * 자리가 없다 — 가리는 일을 화면에 맡기면 네트워크 탭에 원문이 그대로 남는다.
 *
 * <p>커서는 {@code (created_at, id)}다. 가입 시각만으로는 같은 순간에 만들어진 두 사람이 서로를
 * 건너뛰게 하고, id만으로는 화면의 정렬(최근 가입순)과 어긋난다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminUserDirectoryRepository implements AdminUserDirectoryRepository {

    private static final String CURSOR_SEPARATOR = "|";

    /**
     * 사람 하나에 붙는 값들. {@code LATERAL}로 묶는 이유는 <b>집계가 곱해지지 않게</b> 하기 위해서다 —
     * 신원 표와 일정 표를 함께 조인해 세면 신원 수만큼 일정이 부풀려진다.
     *
     * <p>{@code last_active_at}은 <b>앱이 보낸 계측 이벤트를 서버가 마지막으로 받은 시각</b>이다. 앱을 열고
     * 무언가를 누르면 잡히고, 사용자가 아무것도 하지 않은 채 일어난 일(캘린더 동기화가 일정을 가져오거나
     * 자동 모드가 제안을 일정으로 만든 것)은 잡히지 않는다. 예전에는 일정의 {@code updated_at}을 썼는데
     * 그 둘까지 활동으로 잡혀, 조용한 사용자가 최근에 쓴 사람처럼 보였다.
     *
     * <p>기기 시각({@code occurred_at})이 아니라 받은 시각을 쓴다 — 시계가 틀린 기기 하나가 목록 맨 위의
     * "방금 활동"을 차지하지 않게 한다. 계측이 없는 옛 빌드만 쓰는 사람은 비어 있다.
     */
    private static final String SUMMARY_SOURCE =
            """
            FROM users u
            LEFT JOIN LATERAL (
                SELECT si.email
                FROM social_identities si
                WHERE si.user_id = u.id
                ORDER BY si.created_at, si.id
                LIMIT 1
            ) first_identity ON TRUE
            LEFT JOIN LATERAL (
                SELECT array_agg(DISTINCT si.provider) AS providers
                FROM social_identities si
                WHERE si.user_id = u.id
            ) identities ON TRUE
            LEFT JOIN LATERAL (
                SELECT count(*) AS schedule_count
                FROM schedules s
                WHERE s.user_id = u.id
            ) activity ON TRUE
            LEFT JOIN LATERAL (
                SELECT max(e.received_at) AS last_active_at
                FROM analytics_events e
                WHERE e.user_id = u.id
            ) seen ON TRUE
            LEFT JOIN LATERAL (
                SELECT count(*) AS integration_count
                FROM integration_connections c
                WHERE c.user_id = u.id
            ) integrations ON TRUE
            """;

    private final JdbcTemplate jdbc;

    /**
     * 닉네임으로만 좁힌다. 이메일로 찾지 않는 이유는 <b>검색어 자체가 원문 유출 경로</b>가 되기
     * 때문이다 — 가려서 내려보내 놓고 원문으로 찾을 수 있으면 가린 뜻이 없다.
     *
     * <p>한 건 더 읽어서 다음 페이지가 있는지 본다. 따로 세면 목록과 별개의 조회가 한 번 더 든다.
     */
    @Override
    public CursorPage<AdminUserSummary> findPage(String query, String cursor, int limit) {
        List<Object> arguments = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE TRUE");

        if (query != null) {
            where.append(" AND u.nickname ILIKE ?");
            arguments.add("%" + escapeLike(query) + "%");
        }
        Cursor after = Cursor.decode(cursor);
        if (after != null) {
            where.append(" AND (u.created_at, u.id) < (?, ?)");
            arguments.add(Timestamp.from(after.createdAt()));
            arguments.add(after.id());
        }
        arguments.add(limit + 1);

        String sql = "SELECT u.id, u.nickname, u.created_at, first_identity.email,"
                + " identities.providers, seen.last_active_at,"
                + " COALESCE(activity.schedule_count, 0) AS schedule_count,"
                + " COALESCE(integrations.integration_count, 0) AS integration_count "
                + SUMMARY_SOURCE
                + where
                + " ORDER BY u.created_at DESC, u.id DESC LIMIT ?";

        List<AdminUserSummary> rows = jdbc.query(sql, (rs, rowNumber) -> summary(rs), arguments.toArray());

        boolean hasNext = rows.size() > limit;
        List<AdminUserSummary> content = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? Cursor.encode(content.getLast()) : null;
        return new CursorPage<>(content, nextCursor, hasNext);
    }

    @Override
    public Optional<AdminUserDetail> findDetail(UUID userId) {
        List<AdminUserSummary> found = jdbc.query(
                "SELECT u.id, u.nickname, u.created_at, first_identity.email,"
                        + " identities.providers, seen.last_active_at,"
                        + " COALESCE(activity.schedule_count, 0) AS schedule_count,"
                        + " COALESCE(integrations.integration_count, 0) AS integration_count "
                        + SUMMARY_SOURCE
                        + " WHERE u.id = ?",
                (rs, rowNumber) -> summary(rs),
                userId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AdminUserSummary summary = found.getFirst();
        return Optional.of(new AdminUserDetail(
                summary.id(),
                summary.nickname(),
                timezoneOf(userId),
                summary.createdAt(),
                summary.maskedEmail(),
                summary.providers(),
                identitiesOf(userId),
                automationModeOf(userId),
                minimumConfidenceOf(userId),
                pushEnabledOf(userId),
                integrationsOf(userId),
                calendarSyncProvidersOf(userId),
                countsOf(userId)));
    }

    private String timezoneOf(UUID userId) {
        return jdbc.queryForObject("SELECT timezone FROM users WHERE id = ?", String.class, userId);
    }

    private List<AdminUserIdentity> identitiesOf(UUID userId) {
        return jdbc.query(
                """
                SELECT provider, email, created_at
                FROM social_identities
                WHERE user_id = ?
                ORDER BY created_at, id
                """,
                (rs, rowNumber) -> new AdminUserIdentity(
                        rs.getString("provider"), MaskedEmail.of(rs.getString("email")), instant(rs, "created_at")),
                userId);
    }

    /** 설정을 만든 적이 없는 사용자가 있다. 그때는 값이 아니라 없음이고, 화면이 기본값을 안다. */
    private String automationModeOf(UUID userId) {
        return single("SELECT default_mode FROM automation_settings WHERE user_id = ?", String.class, userId);
    }

    private Double minimumConfidenceOf(UUID userId) {
        return single("SELECT minimum_confidence FROM automation_settings WHERE user_id = ?", Double.class, userId);
    }

    private boolean pushEnabledOf(UUID userId) {
        Boolean enabled =
                single("SELECT push_enabled FROM notification_settings WHERE user_id = ?", Boolean.class, userId);
        return Boolean.TRUE.equals(enabled);
    }

    /**
     * {@code needsReconsent}는 저장된 상태만 보지 않는다. 리프레시 토큰이 이미 만료됐으면 배치가 돌기
     * 전에도 재동의가 필요하고, 콘솔이 보는 것은 그 사실이어야 한다 — 앱이 목록을 그릴 때 쓰는 판단과
     * 같다.
     */
    private List<AdminUserIntegration> integrationsOf(UUID userId) {
        return jdbc.query(
                """
                SELECT c.provider_key,
                       c.connected_at,
                       (SELECT count(*) FROM integration_rooms r WHERE r.connection_id = c.id) AS room_count,
                       (c.status <> 'CONNECTED'
                        OR (c.refresh_token_expires_at IS NOT NULL AND c.refresh_token_expires_at <= now()))
                           AS needs_reconsent
                FROM integration_connections c
                WHERE c.user_id = ?
                ORDER BY c.connected_at
                """,
                (rs, rowNumber) -> new AdminUserIntegration(
                        rs.getString("provider_key"),
                        instant(rs, "connected_at"),
                        rs.getLong("room_count"),
                        rs.getBoolean("needs_reconsent")),
                userId);
    }

    private List<String> calendarSyncProvidersOf(UUID userId) {
        return jdbc.queryForList(
                "SELECT DISTINCT provider_key FROM calendar_sync_links WHERE user_id = ? ORDER BY provider_key",
                String.class,
                userId);
    }

    /**
     * 셈을 한 질의로 모은다. 넷을 따로 세면 상세 한 번에 조회가 넷 붙고, 그 넷이 서로 다른 순간의
     * 값이라 화면에서 합이 맞지 않는 순간이 생긴다.
     */
    private AdminUserCounts countsOf(UUID userId) {
        return jdbc.queryForObject(
                """
                SELECT (SELECT count(*) FROM schedules WHERE user_id = ?) AS schedules,
                       (SELECT count(*) FROM interpretations WHERE user_id = ? AND status = 'PENDING')
                           AS pending_proposals,
                       (SELECT count(*) FROM interpretation_jobs
                         WHERE user_id = ? AND created_at >= now() - INTERVAL '30 days') AS jobs_last_30d,
                       (SELECT count(*) FROM inquiries WHERE user_id = ?) AS inquiries
                """,
                (rs, rowNumber) -> new AdminUserCounts(
                        rs.getLong("schedules"),
                        rs.getLong("pending_proposals"),
                        rs.getLong("jobs_last_30d"),
                        rs.getLong("inquiries")),
                userId,
                userId,
                userId,
                userId);
    }

    private <T> T single(String sql, Class<T> type, UUID userId) {
        List<T> found = jdbc.queryForList(sql, type, userId);
        return found.isEmpty() ? null : found.getFirst();
    }

    private static AdminUserSummary summary(ResultSet rs) throws SQLException {
        return new AdminUserSummary(
                rs.getObject("id", UUID.class),
                rs.getString("nickname"),
                MaskedEmail.of(rs.getString("email")),
                providers(rs.getArray("providers")),
                instant(rs, "created_at"),
                instant(rs, "last_active_at"),
                rs.getLong("schedule_count"),
                rs.getLong("integration_count"));
    }

    private static List<String> providers(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return List.of((String[]) array.getArray());
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /**
     * {@code ILIKE}의 뜻을 가진 글자를 막는다. 그러지 않으면 {@code %}만 친 검색이 전체를 훑고,
     * {@code _} 하나가 아무 글자와 맞는다.
     */
    private static String escapeLike(String query) {
        return query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 가입 시각과 id를 함께 싣는다. 겉으로 읽히지 않게 감싸 두지만 비밀은 아니다 — 정렬 위치일 뿐이다. */
    private record Cursor(Instant createdAt, UUID id) {

        static String encode(AdminUserSummary last) {
            String raw = last.createdAt().toString() + CURSOR_SEPARATOR + last.id();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes());
        }

        /** 읽을 수 없는 커서는 <b>없는 것으로 본다.</b> 첫 페이지가 나갈 뿐이라 오류로 세울 이유가 없다. */
        static Cursor decode(String cursor) {
            if (cursor == null || cursor.isBlank()) {
                return null;
            }
            try {
                String raw = new String(Base64.getUrlDecoder().decode(cursor));
                int separator = raw.lastIndexOf(CURSOR_SEPARATOR);
                if (separator <= 0) {
                    return null;
                }
                return new Cursor(
                        Instant.parse(raw.substring(0, separator)), UUID.fromString(raw.substring(separator + 1)));
            } catch (RuntimeException unreadable) {
                return null;
            }
        }
    }
}

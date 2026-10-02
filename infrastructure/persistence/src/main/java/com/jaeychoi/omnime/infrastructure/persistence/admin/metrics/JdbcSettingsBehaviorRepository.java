package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static com.jaeychoi.omnime.infrastructure.persistence.admin.metrics.JdbcFunnelRepository.ts;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.settings.ChangedSetting;
import com.jaeychoi.omnime.domain.admin.settings.InquiryCount;
import com.jaeychoi.omnime.domain.admin.settings.NotificationPreference;
import com.jaeychoi.omnime.domain.admin.settings.OpenedSettingsItem;
import com.jaeychoi.omnime.domain.admin.settings.SettingsBehaviorRepository;
import com.jaeychoi.omnime.domain.admin.settings.ValueUsers;

/** 설정 선택. 뜻은 {@code GetBehaviorSettings}에 있다. */
final class JdbcSettingsBehaviorRepository implements SettingsBehaviorRepository {

    private static final String IN_WINDOW = " WHERE e.occurred_at >= :from AND e.occurred_at < :to";

    /** 알림 종류의 키와 열. 순서가 응답 순서다. */
    private static final List<Toggle> NOTIFICATIONS = List.of(
            new Toggle("push", "push_enabled"),
            new Toggle("connected_source", "connected_source_enabled"),
            new Toggle("requested_analysis", "requested_analysis_enabled"),
            new Toggle("event_reminder", "event_reminder_enabled"),
            new Toggle("held_request", "held_request_enabled"),
            new Toggle("marketing_push", "marketing_push_enabled"),
            new Toggle("shared_challenge", "shared_challenge_enabled"));

    private final NamedParameterJdbcTemplate jdbc;

    JdbcSettingsBehaviorRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    @Override
    public long settingsVisitors(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        Long users = jdbc.queryForObject(
                "SELECT count(DISTINCT e.user_id) FROM analytics_events e"
                        + IN_WINDOW
                        + " AND ((e.name = 'tab_viewed' AND e.props->>'tab' = 'settings')"
                        + " OR e.name = 'settings_item_opened')"
                        + clause.sql(),
                parameters(window, clause),
                Long.class);
        return users == null ? 0 : users;
    }

    @Override
    public long changers(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        Long users = jdbc.queryForObject(
                changes(clause) + " SELECT count(DISTINCT user_id) FROM changes",
                parameters(window, clause),
                Long.class);
        return users == null ? 0 : users;
    }

    @Override
    public List<OpenedSettingsItem> opened(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                "SELECT e.props->>'item' AS item, count(DISTINCT e.user_id) AS users, count(*) AS n"
                        + " FROM analytics_events e"
                        + IN_WINDOW
                        + " AND e.name = 'settings_item_opened' AND e.props->>'item' IS NOT NULL"
                        + clause.sql()
                        + " GROUP BY item ORDER BY n DESC, item",
                parameters(window, clause),
                (rs, i) -> new OpenedSettingsItem(rs.getString("item"), rs.getLong("users"), rs.getLong("n")));
    }

    @Override
    public List<ChangedSetting> changed(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                changes(clause)
                        + " SELECT key, count(DISTINCT user_id) AS users, count(*) AS n FROM changes"
                        + " GROUP BY key ORDER BY n DESC, key",
                parameters(window, clause),
                (rs, i) -> new ChangedSetting(rs.getString("key"), rs.getLong("users"), rs.getLong("n")));
    }

    /** 사람마다 기간 안 마지막 {@code app_foregrounded}의 테마. */
    @Override
    public List<ValueUsers> themes(MetricWindow window, EventFilter filter) {
        EventFilterClause clause = EventFilterClause.of(filter, "e");
        return jdbc.query(
                "SELECT theme, count(*) AS users FROM ("
                        + "SELECT DISTINCT ON (e.user_id) e.props->>'theme' AS theme FROM analytics_events e"
                        + IN_WINDOW
                        + " AND e.name = 'app_foregrounded' AND e.props->>'theme' IS NOT NULL"
                        + clause.sql()
                        + " ORDER BY e.user_id, e.occurred_at DESC) t"
                        + " GROUP BY theme ORDER BY users DESC, theme",
                parameters(window, clause),
                (rs, i) -> new ValueUsers(rs.getString("theme"), rs.getLong("users")));
    }

    @Override
    public List<ValueUsers> automationModes(boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT a.default_mode AS mode, count(*) AS users FROM automation_settings a WHERE TRUE"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "a.user_id")
                        + " GROUP BY mode ORDER BY users DESC, mode",
                new MapSqlParameterSource(),
                (rs, i) -> new ValueUsers(rs.getString("mode"), rs.getLong("users")));
    }

    @Override
    public List<NotificationPreference> notifications(boolean excludeTestUsers) {
        StringBuilder sql = new StringBuilder("SELECT count(*) AS users");
        NOTIFICATIONS.forEach(column -> sql.append(", count(*) FILTER (WHERE n.")
                .append(column.column())
                .append(") AS ")
                .append(column.column()));
        sql.append(" FROM notification_settings n WHERE TRUE")
                .append(EventFilterClause.excludingTestUsers(excludeTestUsers, "n.user_id"));
        return jdbc.queryForObject(sql.toString(), new MapSqlParameterSource(), (rs, i) -> {
            long users = rs.getLong("users");
            List<NotificationPreference> preferences = new ArrayList<>(NOTIFICATIONS.size());
            for (Toggle toggle : NOTIFICATIONS) {
                preferences.add(new NotificationPreference(toggle.key(), rs.getLong(toggle.column()), users));
            }
            return List.copyOf(preferences);
        });
    }

    @Override
    public List<InquiryCount> inquiries(MetricWindow window, boolean excludeTestUsers) {
        return jdbc.query(
                "SELECT q.category, count(*) AS n FROM inquiries q"
                        + " WHERE q.created_at >= :from AND q.created_at < :to"
                        + EventFilterClause.excludingTestUsers(excludeTestUsers, "q.user_id")
                        + " GROUP BY q.category ORDER BY n DESC, q.category",
                new MapSqlParameterSource().addValue("from", ts(window.from())).addValue("to", ts(window.to())),
                (rs, i) -> new InquiryCount(rs.getString("category"), rs.getLong("n")));
    }

    /**
     * 바꾼 설정 한 건에 한 줄({@code user_id, key}). 외관은 한 번 나갈 때 바뀐 항목을 쉼표로 이어 싣으므로 항목마다 한 줄로 편다. 바깥
     * 캘린더는 연결에 성공한 것과 끊은 것이다.
     */
    private static String changes(EventFilterClause clause) {
        return "WITH changes AS ("
                + "SELECT e.user_id, btrim(k.key) AS key FROM analytics_events e"
                + " CROSS JOIN LATERAL regexp_split_to_table(e.props->>'changed', ',') AS k(key)"
                + IN_WINDOW
                + " AND e.name = 'appearance_changed' AND btrim(k.key) <> ''"
                + clause.sql()
                + " UNION ALL SELECT e.user_id, 'timezone' FROM analytics_events e"
                + IN_WINDOW
                + " AND e.name = 'timezone_changed'"
                + clause.sql()
                + " UNION ALL SELECT e.user_id, 'calendar_sync' FROM analytics_events e"
                + IN_WINDOW
                + " AND ((e.name = 'calendar_import_connected' AND e.props->>'result' = 'ok')"
                + " OR e.name = 'calendar_import_disconnected')"
                + clause.sql()
                + ")";
    }

    private static MapSqlParameterSource parameters(MetricWindow window, EventFilterClause clause) {
        return new MapSqlParameterSource()
                .addValue("from", ts(window.from()))
                .addValue("to", ts(window.to()))
                .addValues(clause.parameters());
    }

    /** 알림 종류의 응답 키와 {@code notification_settings}의 열. */
    private record Toggle(String key, String column) {}
}

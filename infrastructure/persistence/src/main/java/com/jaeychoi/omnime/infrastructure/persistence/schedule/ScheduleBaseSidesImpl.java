package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;

/**
 * {@link ScheduleBaseSides}. JDBC 문장이라 쓰기 전에 영속성 컨텍스트를 내보낸다 — 곁 줄은 일정 행을 외래 키로 가리키고, 기념일 규칙은 방금 적은 종류를
 * 읽는다.
 */
class ScheduleBaseSidesImpl implements ScheduleBaseSides {

    private static final String KIND_OF =
            """
            SELECT s.id, COALESCE(t.kind, c.type) AS kind FROM schedules s
              LEFT JOIN team_schedules t ON t.schedule_id = s.id
              LEFT JOIN schedule_categories c ON c.id = s.category_id
             WHERE s.id IN (:ids) AND s.deleted_at IS NULL
            """;

    private final NamedParameterJdbcTemplate jdbc;

    @PersistenceContext
    private EntityManager entityManager;

    ScheduleBaseSidesImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, Base> basesOf(Collection<UUID> scheduleIds) {
        Map<UUID, Base> bases = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return bases;
        }
        MapSqlParameterSource ids = new MapSqlParameterSource("ids", Set.copyOf(scheduleIds));
        jdbc.query(
                """
                SELECT schedule_id, kind, interpretation_id, platform, room_id, channel_name, external_message_id
                  FROM schedule_origins WHERE schedule_id IN (:ids)
                """,
                ids,
                rs -> {
                    bases.put(
                            rs.getObject("schedule_id", UUID.class),
                            new Base(
                                    OriginKind.valueOf(rs.getString("kind")),
                                    rs.getObject("interpretation_id", UUID.class),
                                    new ScheduleOrigin(
                                            rs.getString("platform"),
                                            rs.getString("room_id"),
                                            rs.getString("channel_name"),
                                            rs.getString("external_message_id")),
                                    null,
                                    List.of(),
                                    ExternalCalendarLink.none(),
                                    ScheduleOrigin.none(),
                                    null));
                });
        jdbc.query(
                "SELECT schedule_id, since_year, milestone_days FROM schedule_anniversaries WHERE schedule_id IN (:ids)",
                ids,
                rs -> {
                    UUID id = rs.getObject("schedule_id", UUID.class);
                    Integer year = rs.getObject("since_year", Integer.class);
                    List<Integer> days = split(rs.getString("milestone_days"));
                    bases.merge(
                            id,
                            Base.NONE.withAnniversary(year, days),
                            (base, none) -> base.withAnniversary(year, days));
                });
        jdbc.query(
                "SELECT schedule_id, calendar, lunar_month, lunar_day, leap FROM schedule_lunar_dates WHERE schedule_id IN (:ids)",
                ids,
                rs -> {
                    ScheduleLunar lunar = new ScheduleLunar(
                            LunarCalendarKind.require(rs.getString("calendar")),
                            rs.getInt("lunar_month"),
                            rs.getInt("lunar_day"),
                            rs.getBoolean("leap"));
                    bases.merge(
                            rs.getObject("schedule_id", UUID.class),
                            Base.NONE.withLunar(lunar),
                            (base, none) -> base.withLunar(lunar));
                });
        // 기기 연결의 이어진 이음 하나 — 연결이 여럿이어도 같은 하나(가장 먼저 만든 것)를 고른다.
        jdbc.query(
                """
                SELECT DISTINCT ON (l.schedule_id) l.schedule_id, c.provider_key, l.external_event_id, l.origin = 'IMPORTED' AS imported
                  FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
                 WHERE l.schedule_id IN (:ids) AND c.reader = 'DEVICE' AND l.state = 'LINKED'
                 ORDER BY l.schedule_id, l.created_at, l.id
                """,
                ids,
                rs -> {
                    ExternalCalendarLink pair = new ExternalCalendarLink(
                            rs.getString("provider_key"), rs.getString("external_event_id"), rs.getBoolean("imported"));
                    bases.merge(
                            rs.getObject("schedule_id", UUID.class),
                            Base.NONE.withPair(pair),
                            (base, none) -> base.withPair(pair));
                });
        // 서버가 가져온 원본은 캘린더 출처의 일정만 읽는다(예전 하위 조회의 source = 'CALENDAR' 가드와 같다).
        Set<UUID> calendar = bases.entrySet().stream()
                .filter(entry -> entry.getValue().kind() == OriginKind.CALENDAR_DEVICE
                        || entry.getValue().kind() == OriginKind.CALENDAR_SERVER)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
        if (!calendar.isEmpty()) {
            jdbc.query(
                    """
                    SELECT DISTINCT ON (l.schedule_id) l.schedule_id, c.provider_key, l.external_calendar_id,
                           (SELECT k.name FROM calendar_connection_calendars k
                             WHERE k.connection_id = l.connection_id AND k.external_calendar_id = l.external_calendar_id)
                               AS calendar_name,
                           l.external_event_id
                      FROM calendar_event_links l JOIN calendar_connections c ON c.id = l.connection_id
                     WHERE l.schedule_id IN (:ids) AND c.reader = 'SERVER' AND l.state = 'LINKED'
                     ORDER BY l.schedule_id, l.created_at, l.id
                    """,
                    new MapSqlParameterSource("ids", calendar),
                    rs -> {
                        ScheduleOrigin origin = new ScheduleOrigin(
                                rs.getString("provider_key"),
                                rs.getString("external_calendar_id"),
                                rs.getString("calendar_name"),
                                rs.getString("external_event_id"));
                        bases.computeIfPresent(
                                rs.getObject("schedule_id", UUID.class), (id, base) -> base.withImported(origin));
                    });
        }
        return bases;
    }

    @Override
    public void insertOrigins(Collection<Schedule> schedules) {
        List<MapSqlParameterSource> rows = schedules.stream()
                .filter(schedule -> OriginKind.of(schedule) != null)
                .map(schedule -> {
                    OriginKind kind = OriginKind.of(schedule);
                    // 메신저 출처는 AI만 든다 — 캘린더 일정의 원본은 캘린더 이음에 있다(출처 줄의 CHECK).
                    ScheduleOrigin messenger = kind == OriginKind.AI ? schedule.origin() : ScheduleOrigin.none();
                    return new MapSqlParameterSource("id", schedule.id())
                            .addValue("kind", kind.name())
                            .addValue("interpretationId", kind == OriginKind.AI ? schedule.interpretationId() : null)
                            .addValue("platform", messenger.platform())
                            .addValue("roomId", messenger.roomId())
                            .addValue("channelName", messenger.channelName())
                            .addValue("messageId", messenger.externalMessageId());
                })
                .toList();
        if (rows.isEmpty()) {
            return;
        }
        entityManager.flush();
        jdbc.batchUpdate(
                """
                INSERT INTO schedule_origins (schedule_id, kind, interpretation_id, platform, room_id, channel_name,
                                              external_message_id)
                VALUES (:id, :kind, :interpretationId, :platform, :roomId, :channelName, :messageId)
                """,
                rows.toArray(MapSqlParameterSource[]::new));
    }

    @Override
    public Anniversary syncAnniversary(UUID scheduleId, Integer sinceYear, List<Integer> milestoneDays) {
        entityManager.flush();
        boolean present = sinceYear != null || (milestoneDays != null && !milestoneDays.isEmpty());
        if (!present || !shapeAllows(List.of(scheduleId)).contains(scheduleId)) {
            jdbc.update(
                    "DELETE FROM schedule_anniversaries WHERE schedule_id = :id",
                    new MapSqlParameterSource("id", scheduleId));
            return Anniversary.NONE;
        }
        jdbc.update(
                """
                INSERT INTO schedule_anniversaries (schedule_id, since_year, milestone_days)
                VALUES (:id, :year, :days)
                ON CONFLICT (schedule_id) DO UPDATE SET since_year = EXCLUDED.since_year, milestone_days = EXCLUDED.milestone_days
                """,
                new MapSqlParameterSource("id", scheduleId)
                        .addValue("year", sinceYear)
                        .addValue("days", join(milestoneDays)));
        return new Anniversary(sinceYear, milestoneDays == null ? List.of() : List.copyOf(milestoneDays));
    }

    @Override
    public Set<UUID> insertAnniversaries(Collection<Schedule> schedules) {
        List<Schedule> present = schedules.stream()
                .filter(schedule -> schedule.anniversarySinceYear() != null
                        || !schedule.milestoneDays().isEmpty())
                .toList();
        if (present.isEmpty()) {
            return Set.of();
        }
        entityManager.flush();
        Set<UUID> allowed = shapeAllows(present.stream().map(Schedule::id).toList());
        Set<UUID> dropped = new HashSet<>();
        List<MapSqlParameterSource> rows = new java.util.ArrayList<>();
        for (Schedule schedule : present) {
            if (!allowed.contains(schedule.id())) {
                dropped.add(schedule.id());
                continue;
            }
            rows.add(new MapSqlParameterSource("id", schedule.id())
                    .addValue("year", schedule.anniversarySinceYear())
                    .addValue("days", join(schedule.milestoneDays())));
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO schedule_anniversaries (schedule_id, since_year, milestone_days) VALUES (:id, :year, :days)",
                    rows.toArray(MapSqlParameterSource[]::new));
        }
        return dropped;
    }

    @Override
    public void syncLunar(UUID scheduleId, ScheduleLunar lunar) {
        entityManager.flush();
        if (lunar == null) {
            jdbc.update(
                    "DELETE FROM schedule_lunar_dates WHERE schedule_id = :id",
                    new MapSqlParameterSource("id", scheduleId));
            return;
        }
        jdbc.update(
                """
                INSERT INTO schedule_lunar_dates (schedule_id, calendar, lunar_month, lunar_day, leap)
                VALUES (:id, :calendar, :month, :day, :leap)
                ON CONFLICT (schedule_id) DO UPDATE SET calendar = EXCLUDED.calendar, lunar_month = EXCLUDED.lunar_month,
                    lunar_day = EXCLUDED.lunar_day, leap = EXCLUDED.leap
                """,
                lunarRow(scheduleId, lunar));
    }

    @Override
    public void insertLunars(Collection<Schedule> schedules) {
        List<MapSqlParameterSource> rows = schedules.stream()
                .filter(Schedule::isLunar)
                .map(schedule -> lunarRow(schedule.id(), schedule.lunar()))
                .toList();
        if (rows.isEmpty()) {
            return;
        }
        entityManager.flush();
        jdbc.batchUpdate(
                """
                INSERT INTO schedule_lunar_dates (schedule_id, calendar, lunar_month, lunar_day, leap)
                VALUES (:id, :calendar, :month, :day, :leap)
                """,
                rows.toArray(MapSqlParameterSource[]::new));
    }

    private static MapSqlParameterSource lunarRow(UUID scheduleId, ScheduleLunar lunar) {
        return new MapSqlParameterSource("id", scheduleId)
                .addValue("calendar", lunar.calendar().name())
                .addValue("month", lunar.month())
                .addValue("day", lunar.day())
                .addValue("leap", lunar.leap());
    }

    /** 기념일 곁 줄을 둘 수 있는 일정 — 성격이 기념일이거나 아직 정해지지 않았다(모임 곁 줄도 종류도 없다). */
    private Set<UUID> shapeAllows(Collection<UUID> scheduleIds) {
        Set<UUID> allowed = new HashSet<>();
        jdbc.query(KIND_OF, new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)), rs -> {
            String kind = rs.getString("kind");
            if (kind == null || "ANNIVERSARY".equals(kind)) {
                allowed.add(rs.getObject("id", UUID.class));
            }
        });
        return allowed;
    }

    private static String join(List<Integer> days) {
        return days == null || days.isEmpty()
                ? null
                : days.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static List<Integer> split(String stored) {
        return stored == null || stored.isBlank()
                ? List.of()
                : Arrays.stream(stored.split(",")).map(Integer::valueOf).toList();
    }
}

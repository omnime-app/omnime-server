package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.LeftReason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.PublishedNeighbours;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.RosterSummary;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.UuidV7;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무표 저장소. 바꾸는 일은 근무표 행을 {@code SELECT … FOR UPDATE}로 잠근 한 트랜잭션 안에서 한다 — 멤버 상한을 세는 것과 넣는
 * 것이 같은 잠금 아래 있어야 한다. 지운 근무표({@code deleted_at})는 찾기·목록·잠금 어디에서도 보이지 않는다.
 *
 * <p>다듬기 revision의 칸은 바로 지우고 다시 넣는다 — 칠할 때마다 바뀌는 작업물이다. 게시된 revision은 건드리지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosters implements Rosters {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    @Override
    public void insert(Roster roster, List<RosterMember> members, List<DayDemand> dayDemands) {
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    INSERT INTO rosters
                        (id, team_id, title_enc, start_date, end_date, mode, status, request_deadline, rules,
                         rules_version, template_id, published_revision, created_by, created_at, updated_at,
                         location_enc, notes_enc, reminder_minutes, timezone)
                    VALUES (:id, :team, :title, :start, :end, :mode, :status, :deadline, CAST(:rules AS jsonb),
                            :rulesVersion, :template, :published, :by, :created, :updated,
                            :location, :notes, CAST(:reminders AS int[]), :timezone)
                    """,
                    new MapSqlParameterSource("id", roster.id())
                            .addValue("team", roster.teamId())
                            .addValue("title", cipher.seal(roster.title()))
                            .addValue("start", roster.startDate())
                            .addValue("end", roster.endDate())
                            .addValue("mode", roster.mode().name())
                            .addValue("status", roster.status().name())
                            .addValue(
                                    "deadline",
                                    roster.requestDeadline() == null
                                            ? null
                                            : roster.requestDeadline().atOffset(ZoneOffset.UTC))
                            .addValue("rules", RuleBookJson.write(roster.rules()))
                            .addValue("rulesVersion", roster.rules().version())
                            .addValue("template", roster.templateId())
                            .addValue("published", roster.publishedRevision())
                            .addValue("by", roster.createdBy())
                            .addValue("created", roster.createdAt().atOffset(ZoneOffset.UTC))
                            .addValue("updated", roster.updatedAt().atOffset(ZoneOffset.UTC))
                            .addValue("location", sealed(roster.details().location()))
                            .addValue("notes", sealed(roster.details().notes()))
                            .addValue("reminders", intArray(roster.details().reminderMinutesBefore()))
                            .addValue(
                                    "timezone",
                                    roster.timezone() == null
                                            ? null
                                            : roster.timezone().getId()));
            for (RosterMember member : members) {
                upsertMember(roster.id(), member, roster.createdAt());
            }
            insertDayDemands(roster.id(), dayDemands);
        });
    }

    @Override
    public Optional<Roster> find(UUID rosterId) {
        return jdbc
                .query(
                        "SELECT * FROM rosters WHERE id = :id AND deleted_at IS NULL",
                        new MapSqlParameterSource("id", rosterId),
                        (rs, i) -> roster(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<RosterSummary> listByTeam(UUID teamId) {
        return jdbc.query(
                """
                SELECT r.*, (SELECT COUNT(*) FROM roster_members m WHERE m.roster_id = r.id AND m.left_at IS NULL) AS member_count
                  FROM rosters r
                 WHERE r.team_id = :team AND r.deleted_at IS NULL
                 ORDER BY r.start_date DESC, r.id DESC
                """,
                new MapSqlParameterSource("team", teamId),
                (rs, i) -> new RosterSummary(roster(rs), rs.getInt("member_count")));
    }

    @Override
    public Optional<RosterSnapshot> snapshot(UUID rosterId) {
        return find(rosterId).map(this::snapshotOf);
    }

    @Override
    public Optional<RosterSnapshot> publishedSnapshot(UUID rosterId) {
        return find(rosterId).map(roster -> snapshotOf(roster, roster.publishedRevision()));
    }

    /**
     * 일정마다 그것을 이은 가장 최근 게시 revision의 칸. 게시된 revision보다 뒤(다듬기)의 줄은 일정을 잇지 않는다 — 다듬기 줄은
     * {@code schedule_id}가 비어 있다.
     */
    @Override
    public Map<UUID, ScheduledShift> shiftsOfSchedules(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduledShift> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        Map<UUID, RuleBook> rules = new HashMap<>();
        jdbc.query(
                """
                SELECT DISTINCT ON (a.schedule_id) a.schedule_id, a.roster_id, a.shift_id, a.position_id, a.user_id,
                       a.work_date, r.team_id, r.rules, r.title_enc
                  FROM roster_assignments a
                  JOIN rosters r ON r.id = a.roster_id
                 WHERE a.schedule_id IN (:ids) AND r.deleted_at IS NULL AND a.revision <= r.published_revision
                 ORDER BY a.schedule_id, a.revision DESC
                """,
                new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)),
                rs -> {
                    UUID rosterId = rs.getObject("roster_id", UUID.class);
                    RuleBook book = rules.get(rosterId);
                    if (book == null) {
                        book = RuleBookJson.read(rs.getString("rules"));
                        rules.put(rosterId, book);
                    }
                    String shiftId = rs.getString("shift_id");
                    Optional<ShiftType> shift = book.shifts().stream()
                            .filter(type -> type.id().equals(shiftId))
                            .findFirst();
                    if (shift.isEmpty()) {
                        return;
                    }
                    UUID scheduleId = rs.getObject("schedule_id", UUID.class);
                    found.put(
                            scheduleId,
                            new ScheduledShift(
                                    scheduleId,
                                    rosterId,
                                    rs.getObject("team_id", UUID.class),
                                    cipher.open(rs.getBytes("title_enc")),
                                    shift.get(),
                                    book.position(rs.getString("position_id")).orElse(null),
                                    rs.getObject("user_id", UUID.class),
                                    rs.getObject("work_date", LocalDate.class)));
                });
        return found;
    }

    /**
     * 같은 모임의 게시된 다른 근무표 — 게시 revision의 칸 중 지금 근무할 멤버(떠나지 않은)의 것과, 사람마다 그 근무표 기간이 덮는 날.
     * 근무 시간대는 그 근무표의 규칙으로 읽는다.
     */
    @Override
    public PublishedNeighbours neighbours(UUID teamId, UUID rosterId, LocalDate from, LocalDate to) {
        MapSqlParameterSource params = new MapSqlParameterSource("team", teamId)
                .addValue("self", rosterId)
                .addValue("from", from)
                .addValue("to", to);
        Map<UUID, RuleBook> rules = new HashMap<>();
        Map<UUID, Set<LocalDate>> covered = new HashMap<>();
        jdbc.query(
                """
                SELECT r.id, r.rules, r.start_date, r.end_date, m.user_id
                  FROM rosters r JOIN roster_members m ON m.roster_id = r.id AND m.left_at IS NULL
                 WHERE r.team_id = :team AND r.id <> :self AND r.deleted_at IS NULL AND r.published_revision > 0
                   AND r.start_date <= :to AND r.end_date >= :from
                """,
                params,
                rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    rules.computeIfAbsent(id, any -> readRules(rs));
                    LocalDate start = rs.getObject("start_date", LocalDate.class);
                    LocalDate end = rs.getObject("end_date", LocalDate.class);
                    Set<LocalDate> dates =
                            covered.computeIfAbsent(rs.getObject("user_id", UUID.class), any -> new HashSet<>());
                    for (LocalDate date = start.isBefore(from) ? from : start;
                            !date.isAfter(end) && !date.isAfter(to);
                            date = date.plusDays(1)) {
                        dates.add(date);
                    }
                });
        if (rules.isEmpty()) {
            return PublishedNeighbours.NONE;
        }
        List<PublishedNeighbours.Shift> shifts = new ArrayList<>();
        jdbc.query(
                """
                SELECT a.roster_id, a.user_id, a.work_date, a.shift_id
                  FROM roster_assignments a
                  JOIN rosters r ON r.id = a.roster_id AND a.revision = r.published_revision
                  JOIN roster_members m ON m.roster_id = r.id AND m.user_id = a.user_id AND m.left_at IS NULL
                 WHERE r.team_id = :team AND r.id <> :self AND r.deleted_at IS NULL AND r.published_revision > 0
                   AND a.work_date BETWEEN :from AND :to
                """,
                params,
                rs -> {
                    UUID id = rs.getObject("roster_id", UUID.class);
                    String shiftId = rs.getString("shift_id");
                    UUID userId = rs.getObject("user_id", UUID.class);
                    LocalDate date = rs.getObject("work_date", LocalDate.class);
                    rules.get(id).shifts().stream()
                            .filter(shift -> shift.id().equals(shiftId))
                            .findFirst()
                            .ifPresent(shift -> shifts.add(new PublishedNeighbours.Shift(id, userId, date, shift)));
                });
        return new PublishedNeighbours(shifts, covered);
    }

    private static RuleBook readRules(ResultSet rs) {
        try {
            return RuleBookJson.read(rs.getString("rules"));
        } catch (SQLException e) {
            throw new IllegalStateException("roster rules are not readable", e);
        }
    }

    @Override
    public Set<UUID> rostersWithMember(UUID teamId, UUID userId) {
        return Set.copyOf(jdbc.queryForList(
                """
                SELECT r.id FROM rosters r JOIN roster_members m ON m.roster_id = r.id
                 WHERE r.team_id = :team AND r.deleted_at IS NULL AND m.user_id = :user AND m.left_at IS NULL
                """,
                new MapSqlParameterSource("team", teamId).addValue("user", userId),
                UUID.class));
    }

    @Override
    public <T> Optional<T> locked(UUID rosterId, Function<LockedRoster, T> work) {
        return transactions.execute(status -> {
            boolean found = !jdbc.queryForList(
                            "SELECT id FROM rosters WHERE id = :id AND deleted_at IS NULL FOR UPDATE",
                            new MapSqlParameterSource("id", rosterId),
                            UUID.class)
                    .isEmpty();
            if (!found) {
                return Optional.<T>empty();
            }
            return Optional.ofNullable(work.apply(new Locked(rosterId)));
        });
    }

    @Override
    public <T> Optional<T> lockedIfFree(UUID rosterId, Function<LockedRoster, T> work) {
        return transactions.execute(status -> {
            boolean found = !jdbc.queryForList(
                            "SELECT id FROM rosters WHERE id = :id AND deleted_at IS NULL FOR UPDATE SKIP LOCKED",
                            new MapSqlParameterSource("id", rosterId),
                            UUID.class)
                    .isEmpty();
            if (!found) {
                return Optional.<T>empty();
            }
            return Optional.ofNullable(work.apply(new Locked(rosterId)));
        });
    }

    /** 닫으면 같은 트랜잭션에 대안 고르기(CHOOSING)로 가므로 받는 중(REQUESTING)인 근무표만 보면 된다 — 닫힌 근무표는 다시 나오지 않는다. */
    @Override
    public List<UUID> requestsClosingBy(Instant now, UUID after, int limit) {
        return requesting("request_deadline <= :at", now, after, limit);
    }

    @Override
    public List<UUID> requestsDueBy(Instant dueAt, UUID after, int limit) {
        return requesting("request_deadline <= :at AND requests_due_notified_at IS NULL", dueAt, after, limit);
    }

    private List<UUID> requesting(String condition, Instant at, UUID after, int limit) {
        return jdbc.queryForList(
                "SELECT id FROM rosters WHERE status = 'REQUESTING' AND deleted_at IS NULL AND " + condition
                        + " AND (CAST(:after AS UUID) IS NULL OR id > :after) ORDER BY id LIMIT :limit",
                new MapSqlParameterSource("at", at.atOffset(ZoneOffset.UTC))
                        .addValue("after", after)
                        .addValue("limit", limit),
                UUID.class);
    }

    private RosterSnapshot snapshotOf(Roster roster) {
        return snapshotOf(roster, roster.draftRevision());
    }

    /** 그 revision의 칸으로. 0이면(게시 전의 게시 revision) 칸이 없다. */
    private RosterSnapshot snapshotOf(Roster roster, int revision) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", roster.id());
        List<RosterMember> members = jdbc.query(
                "SELECT * FROM roster_members WHERE roster_id = :id ORDER BY added_at, user_id",
                params,
                (rs, i) -> RosterRows.member(rs));
        List<DayDemand> dayDemands = jdbc.query(
                "SELECT * FROM roster_day_demands WHERE roster_id = :id ORDER BY work_date, shift_id, position_id",
                params,
                (rs, i) -> RosterRows.dayDemand(rs));
        List<RosterAssignment> assignments = jdbc.query(
                """
                SELECT * FROM roster_assignments WHERE roster_id = :id AND revision = :revision
                 ORDER BY work_date, user_id, shift_id
                """,
                new MapSqlParameterSource("id", roster.id()).addValue("revision", revision),
                (rs, i) -> RosterRows.assignment(rs));
        return new RosterSnapshot(roster, members, dayDemands, assignments);
    }

    private Roster roster(ResultSet rs) throws SQLException {
        return new Roster(
                rs.getObject("id", UUID.class),
                rs.getObject("team_id", UUID.class),
                cipher.open(rs.getBytes("title_enc")),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                RosterMode.valueOf(rs.getString("mode")),
                RosterStatus.valueOf(rs.getString("status")),
                RosterRows.instant(rs, "request_deadline"),
                RuleBookJson.read(rs.getString("rules")),
                rs.getObject("template_id", UUID.class),
                rs.getInt("published_revision"),
                rs.getObject("created_by", UUID.class),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "updated_at"),
                rs.getString("timezone") == null ? null : ZoneId.of(rs.getString("timezone")),
                new RosterDetails(
                        opened(rs.getBytes("location_enc")),
                        opened(rs.getBytes("notes_enc")),
                        ints(rs.getArray("reminder_minutes"))),
                rs.getArray("applied_reminder_minutes") == null ? null : ints(rs.getArray("applied_reminder_minutes")));
    }

    private byte[] sealed(String value) {
        return value == null ? null : cipher.seal(value);
    }

    private String opened(byte[] value) {
        return value == null ? null : cipher.open(value);
    }

    private static List<Integer> ints(java.sql.Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Integer[] values = (Integer[]) array.getArray();
        return List.of(values);
    }

    private static String intArray(List<Integer> values) {
        return "{" + values.stream().map(String::valueOf).collect(Collectors.joining(",")) + "}";
    }

    private void upsertMember(UUID rosterId, RosterMember member, Instant now) {
        jdbc.update(
                """
                INSERT INTO roster_members (roster_id, user_id, position_ids, weekly_max_days, joined, added_at)
                VALUES (:roster, :user, CAST(:positions AS text[]), :weeklyMax, :joined, :now)
                ON CONFLICT (roster_id, user_id) DO UPDATE
                   SET position_ids = EXCLUDED.position_ids, weekly_max_days = EXCLUDED.weekly_max_days,
                       first_published_revision = CASE WHEN roster_members.left_at IS NULL
                                                       THEN roster_members.first_published_revision END,
                       left_at = NULL, left_reason = NULL
                """,
                new MapSqlParameterSource("roster", rosterId)
                        .addValue("user", member.userId())
                        .addValue("positions", RosterRows.textArray(member.positionIds()))
                        .addValue("weeklyMax", member.weeklyMaxDays())
                        .addValue("joined", member.joined().name())
                        .addValue("now", now.atOffset(ZoneOffset.UTC)));
    }

    private void insertDayDemands(UUID rosterId, List<DayDemand> entries) {
        for (DayDemand entry : entries) {
            jdbc.update(
                    """
                    INSERT INTO roster_day_demands (roster_id, work_date, shift_id, position_id, count)
                    VALUES (:roster, :date, :shift, :position, :count)
                    """,
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("date", entry.date())
                            .addValue("shift", entry.shiftId())
                            .addValue("position", entry.positionId())
                            .addValue("count", entry.count()));
        }
    }

    private final class Locked implements LockedRoster {

        private final UUID rosterId;

        private Locked(UUID rosterId) {
            this.rosterId = rosterId;
        }

        @Override
        public RosterSnapshot snapshot() {
            Roster roster = jdbc.queryForObject(
                    "SELECT * FROM rosters WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId),
                    (rs, i) -> roster(rs));
            return snapshotOf(roster);
        }

        @Override
        public void saveMember(RosterMember member, Instant now) {
            upsertMember(rosterId, member, now);
            touch(now);
        }

        @Override
        public void removeMember(UUID userId, int draftRevision, Instant now) {
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                    .addValue("user", userId)
                    .addValue("revision", draftRevision);
            jdbc.update(
                    "DELETE FROM roster_assignments WHERE roster_id = :roster AND user_id = :user AND revision = :revision",
                    params);
            jdbc.update("DELETE FROM roster_members WHERE roster_id = :roster AND user_id = :user", params);
            touch(now);
        }

        @Override
        public void replaceDayDemand(LocalDate date, List<DayDemand> entries, Instant now) {
            jdbc.update(
                    "DELETE FROM roster_day_demands WHERE roster_id = :roster AND work_date = :date",
                    new MapSqlParameterSource("roster", rosterId).addValue("date", date));
            insertDayDemands(rosterId, entries);
            touch(now);
        }

        @Override
        public void replaceDays(int revision, Collection<MemberDay> days, List<RosterAssignment> cells, Instant now) {
            MapSqlParameterSource[] deletes = days.stream()
                    .map(day -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("revision", revision)
                            .addValue("user", day.userId())
                            .addValue("date", day.date()))
                    .toArray(MapSqlParameterSource[]::new);
            jdbc.batchUpdate(
                    """
                    DELETE FROM roster_assignments
                     WHERE roster_id = :roster AND revision = :revision AND user_id = :user AND work_date = :date
                    """,
                    deletes);
            insertCells(revision, cells, Map.of(), Map.of(), now);
            touch(now);
        }

        @Override
        public int setWaived(int revision, Collection<CellKey> cells, boolean waived, Instant now) {
            MapSqlParameterSource[] updates = cells.stream()
                    .map(cell -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("revision", revision)
                            .addValue("user", cell.userId())
                            .addValue("date", cell.date())
                            .addValue("shift", cell.shiftId())
                            .addValue("waived", waived)
                            .addValue("now", now.atOffset(ZoneOffset.UTC)))
                    .toArray(MapSqlParameterSource[]::new);
            int[] counts = jdbc.batchUpdate(
                    """
                    UPDATE roster_assignments SET waived = :waived, updated_at = :now
                     WHERE roster_id = :roster AND revision = :revision AND user_id = :user AND work_date = :date
                       AND shift_id = :shift
                    """,
                    updates);
            touch(now);
            int changed = 0;
            for (int count : counts) {
                changed += Math.max(count, 0);
            }
            return changed;
        }

        @Override
        public void updateStatus(RosterStatus status, Instant now) {
            jdbc.update(
                    "UPDATE rosters SET status = :status, updated_at = :now WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId)
                            .addValue("status", status.name())
                            .addValue("now", now.atOffset(ZoneOffset.UTC)));
        }

        @Override
        public List<LinkedCell> linkedCells(int revision) {
            return jdbc.query(
                    """
                    SELECT * FROM roster_assignments WHERE roster_id = :roster AND revision = :revision
                     ORDER BY work_date, user_id, shift_id
                    """,
                    new MapSqlParameterSource("roster", rosterId).addValue("revision", revision),
                    (rs, i) -> new LinkedCell(
                            RosterRows.assignment(rs),
                            rs.getObject("schedule_id", UUID.class),
                            rs.getObject("swap_id", UUID.class)));
        }

        @Override
        public void republish(
                int revision,
                List<RosterAssignment> cells,
                Map<CellKey, UUID> scheduleIds,
                Map<CellKey, UUID> swapIds,
                Collection<MemberDay> draftDays,
                List<RosterAssignment> draftCells,
                Instant now) {
            OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                    .addValue("revision", revision)
                    .addValue("next", revision + 1)
                    .addValue("now", at);
            // 다듬기(이 revision)를 다음 revision으로 옮긴다. 혹시 남은 다음 revision의 줄은 비운다 — 다듬기 revision은 작업물이다.
            jdbc.update("DELETE FROM roster_assignments WHERE roster_id = :roster AND revision = :next", params);
            jdbc.update(
                    """
                    UPDATE roster_assignments SET revision = :next, updated_at = :now
                     WHERE roster_id = :roster AND revision = :revision
                    """,
                    params);
            if (!draftDays.isEmpty()) {
                MapSqlParameterSource[] deletes = draftDays.stream()
                        .map(day -> new MapSqlParameterSource("roster", rosterId)
                                .addValue("revision", revision + 1)
                                .addValue("user", day.userId())
                                .addValue("date", day.date()))
                        .toArray(MapSqlParameterSource[]::new);
                jdbc.batchUpdate(
                        """
                        DELETE FROM roster_assignments
                         WHERE roster_id = :roster AND revision = :revision AND user_id = :user AND work_date = :date
                        """,
                        deletes);
                insertCells(revision + 1, draftCells, Map.of(), swapIds, now);
            }
            insertCells(revision, cells, scheduleIds, swapIds, now);
            jdbc.update(
                    "UPDATE rosters SET published_revision = :revision, updated_at = :now WHERE id = :roster", params);
        }

        @Override
        public void publish(
                int revision,
                ZoneId timezone,
                Map<CellKey, UUID> scheduleIds,
                List<Integer> appliedReminders,
                Instant now) {
            OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
            MapSqlParameterSource[] links = scheduleIds.entrySet().stream()
                    .map(entry -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("revision", revision)
                            .addValue("user", entry.getKey().userId())
                            .addValue("date", entry.getKey().date())
                            .addValue("shift", entry.getKey().shiftId())
                            .addValue("schedule", entry.getValue())
                            .addValue("now", at))
                    .toArray(MapSqlParameterSource[]::new);
            jdbc.batchUpdate(
                    """
                    UPDATE roster_assignments SET schedule_id = :schedule, updated_at = :now
                     WHERE roster_id = :roster AND revision = :revision AND user_id = :user AND work_date = :date
                       AND shift_id = :shift
                    """,
                    links);
            jdbc.update(
                    """
                    UPDATE rosters
                       SET published_revision = :revision, status = 'PUBLISHED',
                           timezone = COALESCE(timezone, :timezone), updated_at = :now,
                       applied_reminder_minutes = CAST(:applied AS int[])
                     WHERE id = :id
                    """,
                    new MapSqlParameterSource("id", rosterId)
                            .addValue("revision", revision)
                            .addValue("timezone", timezone.getId())
                            .addValue("applied", intArray(appliedReminders))
                            .addValue("now", at));
            // 다음 다듬기는 게시한 칸에서 시작한다. 혹시 남은 다음 revision의 줄은 비운다 — 다듬기 revision은 작업물이다.
            MapSqlParameterSource next = new MapSqlParameterSource("roster", rosterId)
                    .addValue("revision", revision)
                    .addValue("next", revision + 1)
                    .addValue("now", at);
            jdbc.update("DELETE FROM roster_assignments WHERE roster_id = :roster AND revision = :next", next);
            List<RosterAssignment> cells = new ArrayList<>();
            Map<CellKey, UUID> swapped = new HashMap<>();
            jdbc.query(
                    "SELECT * FROM roster_assignments WHERE roster_id = :roster AND revision = :revision", next, rs -> {
                        RosterAssignment cell = RosterRows.assignment(rs);
                        cells.add(cell);
                        UUID swapId = rs.getObject("swap_id", UUID.class);
                        if (swapId != null) {
                            swapped.put(cell.key(), swapId);
                        }
                    });
            // 근무 바꾸기로 바뀐 칸 표시는 다음 다듬기로 옮긴다 — 그대로 게시하면 "바뀐 칸"이 남는다.
            insertCells(revision + 1, cells, Map.of(), swapped, now);
            // 고르지 않은 대안은 계산 중간물이다 — 게시하면 지운다(S6). 고른 대안은 무엇으로 시작했는지의 기록으로 남는다. 대안을 잃은
            // 계산은 지문을 비워 다시 쓰지 않는다 — 같은 입력의 "처음부터 다시 짜기"가 남은 대안 하나(또는 0개)를 옮겨 오지 않고 다시 푼다.
            MapSqlParameterSource byRoster = new MapSqlParameterSource("roster", rosterId);
            jdbc.update(
                    """
                    UPDATE roster_solve_runs SET input_hash = NULL
                     WHERE id IN (SELECT run_id FROM roster_candidates WHERE roster_id = :roster AND chosen_at IS NULL)
                    """,
                    byRoster);
            jdbc.update("DELETE FROM roster_candidates WHERE roster_id = :roster AND chosen_at IS NULL", byRoster);
        }

        @Override
        public void updateTitleAndDetails(String title, RosterDetails details, Instant now) {
            jdbc.update(
                    """
                    UPDATE rosters
                       SET title_enc = :title, location_enc = :location, notes_enc = :notes,
                           reminder_minutes = CAST(:reminders AS int[]), updated_at = :now
                     WHERE id = :id
                    """,
                    new MapSqlParameterSource("id", rosterId)
                            .addValue("title", cipher.seal(title))
                            .addValue("location", sealed(details.location()))
                            .addValue("notes", sealed(details.notes()))
                            .addValue("reminders", intArray(details.reminderMinutesBefore()))
                            .addValue("now", now.atOffset(ZoneOffset.UTC)));
        }

        @Override
        public int markLeft(UUID userId, int draftRevision, LocalDate from, LeftReason reason, Instant now) {
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                    .addValue("user", userId)
                    .addValue("reason", reason.name())
                    .addValue("revision", draftRevision)
                    .addValue("from", from)
                    .addValue("now", now.atOffset(ZoneOffset.UTC));
            jdbc.update(
                    """
                    UPDATE roster_members SET left_at = :now, left_reason = :reason
                     WHERE roster_id = :roster AND user_id = :user
                    """,
                    params);
            int emptied = jdbc.update(
                    """
                    DELETE FROM roster_assignments
                     WHERE roster_id = :roster AND revision = :revision AND user_id = :user AND work_date >= :from
                    """,
                    params);
            touch(now);
            return emptied;
        }

        @Override
        public void markRemovedRowTeamLeft(UUID userId) {
            jdbc.update(
                    """
                    UPDATE roster_members SET left_reason = 'TEAM_LEFT'
                     WHERE roster_id = :roster AND user_id = :user AND left_reason = 'REMOVED'
                    """,
                    new MapSqlParameterSource("roster", rosterId).addValue("user", userId));
        }

        @Override
        public Set<UUID> markMembersPublished(int revision) {
            return Set.copyOf(jdbc.queryForList(
                    """
                    UPDATE roster_members SET first_published_revision = :revision
                     WHERE roster_id = :roster AND first_published_revision IS NULL AND left_at IS NULL
                    RETURNING user_id
                    """,
                    new MapSqlParameterSource("roster", rosterId).addValue("revision", revision),
                    UUID.class));
        }

        @Override
        public void updateRequestDeadline(Instant deadline, Instant now) {
            jdbc.update(
                    """
                    UPDATE rosters SET request_deadline = :deadline, requests_due_notified_at = NULL, updated_at = :now
                     WHERE id = :id
                    """,
                    new MapSqlParameterSource("id", rosterId)
                            .addValue("deadline", deadline.atOffset(ZoneOffset.UTC))
                            .addValue("now", now.atOffset(ZoneOffset.UTC)));
        }

        @Override
        public boolean markRequestsDueNotified(Instant now) {
            return jdbc.update(
                            """
                            UPDATE rosters SET requests_due_notified_at = :now
                             WHERE id = :id AND requests_due_notified_at IS NULL
                            """,
                            new MapSqlParameterSource("id", rosterId).addValue("now", now.atOffset(ZoneOffset.UTC)))
                    == 1;
        }

        @Override
        public void softDelete(Instant now) {
            jdbc.update(
                    "UPDATE rosters SET deleted_at = :now, updated_at = :now WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId).addValue("now", now.atOffset(ZoneOffset.UTC)));
        }

        /** 칸을 넣는다 — 이어진 일정과 바뀐 칸 표시는 칸의 열쇠로 찾아 함께 적는다(없으면 비운다). */
        private void insertCells(
                int revision,
                List<RosterAssignment> cells,
                Map<CellKey, UUID> scheduleIds,
                Map<CellKey, UUID> swapIds,
                Instant now) {
            MapSqlParameterSource[] inserts = cells.stream()
                    .map(cell -> new MapSqlParameterSource("id", UuidV7.generate())
                            .addValue("roster", rosterId)
                            .addValue("revision", revision)
                            .addValue("user", cell.userId())
                            .addValue("date", cell.date())
                            .addValue("shift", cell.shiftId())
                            .addValue("position", cell.positionId())
                            .addValue("origin", cell.origin().name())
                            .addValue("waived", cell.waived())
                            .addValue("forced", cell.forced())
                            .addValue("schedule", scheduleIds.get(cell.key()))
                            .addValue("swap", swapIds.get(cell.key()))
                            .addValue("now", now.atOffset(ZoneOffset.UTC)))
                    .toArray(MapSqlParameterSource[]::new);
            jdbc.batchUpdate(
                    """
                    INSERT INTO roster_assignments
                        (id, roster_id, revision, user_id, work_date, shift_id, position_id, origin, waived, forced,
                         schedule_id, swap_id, created_at, updated_at)
                    VALUES (:id, :roster, :revision, :user, :date, :shift, :position, :origin, :waived, :forced,
                            :schedule, :swap, :now, :now)
                    """,
                    inserts);
        }

        private void touch(Instant now) {
            jdbc.update(
                    "UPDATE rosters SET updated_at = :now WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId).addValue("now", now.atOffset(ZoneOffset.UTC)));
        }
    }
}

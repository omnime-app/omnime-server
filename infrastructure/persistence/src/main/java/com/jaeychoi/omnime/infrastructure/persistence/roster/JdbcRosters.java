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
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.support.common.UuidV7;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무표 저장소. 바꾸는 일은 근무표 행을 {@code SELECT … FOR UPDATE}로 잠근 한 트랜잭션 안에서 한다 — 멤버 상한을 세는 것과 넣는
 * 것이 같은 잠금 아래 있어야 한다. 지운 근무표({@code deleted_at})는 찾기·목록·잠금 어디에서도 보이지 않는다.
 *
 * <p><b>칸은 두 표다</b>(재설계 5-2). 다듬기({@code roster_draft_cells})는 칠할 때마다 바로 지우고 다시 넣는 작업물이고, 바뀔 때마다
 * {@code rosters.draft_version}을 올린다. 게시본({@code roster_cells})은 게시할 때 다듬기에 맞춘다 — 그대로인 칸은 줄을 고치고(칸 id·일정
 * 유지), 이을 일정이 바뀐 칸과 빠진 칸은 일정을 이었으면 빠진 칸({@code retired_at})으로 남긴다. 일정 하나는 끝까지 칸 하나가 가리킨다. 도메인이
 * 넘기는 차수 번호는 판을 고르는 열쇠다 — 지금 게시 번호면 게시본, 그 다음이면 다듬기({@link Locked#draft}).
 */
final class JdbcRosters implements Rosters {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;
    private final RosterRuleTables rules;

    JdbcRosters(NamedParameterJdbcTemplate jdbc, TransactionTemplate transactions, DataCipher cipher) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.cipher = cipher;
        this.rules = new RosterRuleTables(jdbc);
    }

    @Override
    public void insert(Roster roster, List<RosterMember> members, List<DayDemand> dayDemands) {
        transactions.executeWithoutResult(status -> {
            jdbc.update(
                    """
                    INSERT INTO rosters
                        (id, team_id, title_enc, start_date, end_date, mode, status, request_deadline, holiday_mode,
                         swap_enabled, swap_owner_approval, swap_lock_hours, template_id, published_revision, created_by,
                         created_at, updated_at, location_enc, notes_enc, reminder_minutes, timezone, draft_version)
                    VALUES (:id, :team, :title, :start, :end, :mode, :status, :deadline, :holidayMode,
                            :swapEnabled, :swapApproval, :swapLock, :template, :published, :by,
                            :created, :updated, :location, :notes, CAST(:reminders AS int[]), :timezone, :draftVersion)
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
                            .addValue(
                                    "holidayMode", roster.rules().holidayMode().name())
                            .addValue("swapEnabled", roster.rules().swap().enabled())
                            .addValue("swapApproval", roster.rules().swap().ownerApproval())
                            .addValue("swapLock", roster.rules().swap().lockHours())
                            .addValue("template", roster.templateId())
                            .addValue("published", roster.publishedRevision())
                            .addValue("draftVersion", roster.draftVersion())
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
            RosterRuleIds ids = rules.insert(roster.id(), roster.rules(), roster.createdAt());
            for (RosterMember member : members) {
                upsertMember(roster.id(), ids, member, roster.createdAt());
            }
            rules.insertPairs(roster.id(), roster.rules().pairs());
            insertDayDemands(roster.id(), ids, dayDemands);
        });
    }

    @Override
    public Optional<Roster> find(UUID rosterId) {
        return rostersOf(jdbc.query(
                        "SELECT * FROM rosters WHERE id = :id AND deleted_at IS NULL",
                        new MapSqlParameterSource("id", rosterId),
                        (rs, i) -> row(rs)))
                .stream()
                .findFirst();
    }

    @Override
    public List<RosterSummary> listByTeam(UUID teamId) {
        List<Integer> counts = new ArrayList<>();
        List<Row> rows = jdbc.query(
                """
                SELECT r.*, (SELECT COUNT(*) FROM roster_members m WHERE m.roster_id = r.id AND m.removed_at IS NULL) AS member_count
                  FROM rosters r
                 WHERE r.team_id = :team AND r.deleted_at IS NULL
                 ORDER BY r.start_date DESC, r.id DESC
                """,
                new MapSqlParameterSource("team", teamId),
                (rs, i) -> {
                    counts.add(rs.getInt("member_count"));
                    return row(rs);
                });
        List<Roster> rosters = rostersOf(rows);
        List<RosterSummary> summaries = new ArrayList<>(rosters.size());
        for (int i = 0; i < rosters.size(); i++) {
            summaries.add(new RosterSummary(rosters.get(i), counts.get(i)));
        }
        return summaries;
    }

    @Override
    public Optional<RosterSnapshot> snapshot(UUID rosterId) {
        return find(rosterId).map(this::snapshotOf);
    }

    @Override
    public Optional<RosterSnapshot> publishedSnapshot(UUID rosterId) {
        return find(rosterId).map(roster -> snapshotOf(roster, true));
    }

    /** 일정마다 그것을 가리키는 게시본 칸 하나(빠진 칸 포함 — 일정 하나는 칸 하나다). 다듬기 칸은 일정을 잇지 않는다. */
    @Override
    public Map<UUID, ScheduledShift> shiftsOfSchedules(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduledShift> found = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return found;
        }
        record Linked(
                UUID scheduleId,
                UUID rosterId,
                UUID teamId,
                String title,
                String shiftKey,
                String positionKey,
                UUID memberId,
                UUID userId,
                LocalDate date) {}
        List<Linked> linked = new ArrayList<>();
        Map<UUID, RosterRuleTables.Head> heads = new HashMap<>();
        jdbc.query(
                """
                SELECT c.schedule_id, c.roster_id, c.member_id, ma.user_id, c.work_date, r.team_id, r.title_enc,
                       r.holiday_mode, r.swap_enabled, r.swap_owner_approval, r.swap_lock_hours,
                       sk.rule_id AS shift_key, pk.rule_id AS position_key
                  FROM roster_cells c
                  JOIN rosters r ON r.id = c.roster_id
                  JOIN roster_member_accounts ma ON ma.roster_id = c.roster_id AND ma.member_id = c.member_id
                  JOIN schedule_shifts f ON f.schedule_id = c.schedule_id
                  JOIN shift_types sk ON sk.id = f.shift_type_id
                  LEFT JOIN roster_positions pk ON pk.id = c.position_id
                 WHERE c.schedule_id IN (:ids) AND r.deleted_at IS NULL
                """,
                new MapSqlParameterSource("ids", Set.copyOf(scheduleIds)),
                rs -> {
                    UUID rosterId = rs.getObject("roster_id", UUID.class);
                    if (!heads.containsKey(rosterId)) {
                        heads.put(rosterId, RosterRuleTables.Head.of(rs));
                    }
                    linked.add(new Linked(
                            rs.getObject("schedule_id", UUID.class),
                            rosterId,
                            rs.getObject("team_id", UUID.class),
                            cipher.open(rs.getBytes("title_enc")),
                            rs.getString("shift_key"),
                            rs.getString("position_key"),
                            rs.getObject("member_id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            rs.getObject("work_date", LocalDate.class)));
                });
        Map<UUID, RuleBook> books = rules.readAll(heads);
        for (Linked cell : linked) {
            RuleBook book = books.get(cell.rosterId());
            ShiftType shift = book.shift(cell.shiftKey());
            found.put(
                    cell.scheduleId(),
                    new ScheduledShift(
                            cell.scheduleId(),
                            cell.rosterId(),
                            cell.teamId(),
                            cell.title(),
                            shift,
                            book.position(cell.positionKey()).orElse(null),
                            cell.memberId(),
                            cell.userId(),
                            cell.date()));
        }
        return found;
    }

    /**
     * 같은 모임의 게시된 다른 근무표 — 게시본 칸 중 지금 근무할 멤버(떠나지 않은)의 것과, 사람마다 그 근무표 기간이 덮는 날.
     * 근무 시간대는 그 근무표의 규칙으로 읽는다. 사람은 회원 줄로 옮긴 회원 번호다 — 근무 멤버 번호는 근무표마다 다르다.
     */
    @Override
    public PublishedNeighbours.Accounts neighbours(UUID teamId, UUID rosterId, LocalDate from, LocalDate to) {
        MapSqlParameterSource params = new MapSqlParameterSource("team", teamId)
                .addValue("self", rosterId)
                .addValue("from", from)
                .addValue("to", to);
        Map<UUID, RosterRuleTables.Head> heads = new HashMap<>();
        Map<UUID, Set<LocalDate>> covered = new HashMap<>();
        jdbc.query(
                """
                SELECT r.id, r.holiday_mode, r.swap_enabled, r.swap_owner_approval, r.swap_lock_hours, r.start_date,
                       r.end_date, ma.user_id
                  FROM rosters r JOIN roster_members m ON m.roster_id = r.id AND m.removed_at IS NULL
                  JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                 WHERE r.team_id = :team AND r.id <> :self AND r.deleted_at IS NULL AND r.published_revision > 0
                   AND r.start_date <= :to AND r.end_date >= :from
                """,
                params,
                rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    if (!heads.containsKey(id)) {
                        heads.put(id, RosterRuleTables.Head.of(rs));
                    }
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
        if (heads.isEmpty()) {
            return PublishedNeighbours.Accounts.NONE;
        }
        Map<UUID, RuleBook> rules = this.rules.readAll(heads);
        List<PublishedNeighbours.AccountShift> shifts = new ArrayList<>();
        jdbc.query(
                """
                SELECT c.roster_id, ma.user_id, c.work_date, sk.rule_id AS shift_key
                  FROM roster_cells c
                  JOIN rosters r ON r.id = c.roster_id
                  JOIN shift_types sk ON sk.id = c.shift_type_id
                  JOIN roster_members m ON m.roster_id = r.id AND m.member_id = c.member_id AND m.removed_at IS NULL
                  JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                 WHERE r.team_id = :team AND r.id <> :self AND r.deleted_at IS NULL AND r.published_revision > 0
                   AND c.retired_at IS NULL AND c.work_date BETWEEN :from AND :to
                """,
                params,
                rs -> {
                    UUID id = rs.getObject("roster_id", UUID.class);
                    String shiftId = rs.getString("shift_key");
                    UUID userId = rs.getObject("user_id", UUID.class);
                    LocalDate date = rs.getObject("work_date", LocalDate.class);
                    rules.get(id).shifts().stream()
                            .filter(shift -> shift.id().equals(shiftId))
                            .findFirst()
                            .ifPresent(
                                    shift -> shifts.add(new PublishedNeighbours.AccountShift(id, userId, date, shift)));
                });
        return new PublishedNeighbours.Accounts(shifts, covered);
    }

    @Override
    public Set<UUID> rostersWithMember(UUID teamId, UUID userId) {
        return Set.copyOf(jdbc.queryForList(
                """
                SELECT r.id FROM rosters r JOIN roster_members m ON m.roster_id = r.id
                  JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id
                 WHERE r.team_id = :team AND r.deleted_at IS NULL AND ma.user_id = :user AND m.removed_at IS NULL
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
        return snapshotOf(roster, false);
    }

    /** 게시본(빠진 칸 빼고) 또는 다듬기의 칸으로. 게시 전 근무표의 게시본은 칸이 없다. */
    private RosterSnapshot snapshotOf(Roster roster, boolean published) {
        MapSqlParameterSource params = new MapSqlParameterSource("id", roster.id());
        List<RosterMember> members = jdbc.query(
                "SELECT m.*, ma.user_id AS account_id, mg.name AS guest_name, " + RosterRows.MEMBER_POSITION_KEYS
                        + ", " + RosterRows.MEMBER_LEFT_REASON
                        + " FROM roster_members m JOIN rosters r ON r.id = m.roster_id" + RosterRows.MEMBER_KIND_JOIN
                        + " WHERE m.roster_id = :id ORDER BY m.added_at, ma.user_id, m.member_id",
                params,
                (rs, i) -> RosterRows.member(rs));
        List<DayDemand> dayDemands = jdbc.query(
                "SELECT d.*, " + RosterRows.CELL_KEYS + " FROM roster_day_demands d" + RosterRows.cellKeysJoin("d")
                        + " WHERE d.roster_id = :id ORDER BY d.work_date, shift_key, position_key",
                params,
                (rs, i) -> RosterRows.dayDemand(rs));
        List<RosterAssignment> assignments = published && !roster.isPublished()
                ? List.of()
                : jdbc.query(
                        "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM " + cellsOf(published)
                                + RosterRows.cellKeysJoin("c") + RosterRows.cellAccountJoin("c")
                                + " WHERE c.roster_id = :id ORDER BY c.work_date, ca.user_id, c.member_id, shift_key",
                        params,
                        (rs, i) -> RosterRows.assignment(rs));
        return new RosterSnapshot(roster, members, dayDemands, assignments);
    }

    /** 칸 표(별칭 {@code c}) — 게시본은 지금 칸만(빠진 칸 빼고). 조건이 이어 붙도록 WHERE 앞까지 낸다. */
    private static String cellsOf(boolean published) {
        return published ? "(SELECT * FROM roster_cells WHERE retired_at IS NULL) c" : "roster_draft_cells c";
    }

    /** 규칙을 붙이기 전의 근무표 줄 — 규칙은 근무표 여럿을 묶어 읽는다({@link #rostersOf}). */
    private record Row(UUID id, RosterRuleTables.Head head, Function<RuleBook, Roster> build) {}

    private List<Roster> rostersOf(List<Row> rows) {
        Map<UUID, RosterRuleTables.Head> heads = new HashMap<>();
        rows.forEach(row -> heads.put(row.id(), row.head()));
        Map<UUID, RuleBook> books = rules.readAll(heads);
        return rows.stream().map(row -> row.build().apply(books.get(row.id()))).toList();
    }

    private Row row(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        UUID teamId = rs.getObject("team_id", UUID.class);
        String title = cipher.open(rs.getBytes("title_enc"));
        LocalDate start = rs.getObject("start_date", LocalDate.class);
        LocalDate end = rs.getObject("end_date", LocalDate.class);
        RosterMode mode = RosterMode.valueOf(rs.getString("mode"));
        RosterStatus status = RosterStatus.valueOf(rs.getString("status"));
        Instant deadline = RosterRows.instant(rs, "request_deadline");
        UUID templateId = rs.getObject("template_id", UUID.class);
        int published = rs.getInt("published_revision");
        UUID createdBy = rs.getObject("created_by", UUID.class);
        Instant createdAt = RosterRows.instant(rs, "created_at");
        Instant updatedAt = RosterRows.instant(rs, "updated_at");
        ZoneId timezone = rs.getString("timezone") == null ? null : ZoneId.of(rs.getString("timezone"));
        RosterDetails details = new RosterDetails(
                opened(rs.getBytes("location_enc")),
                opened(rs.getBytes("notes_enc")),
                ints(rs.getArray("reminder_minutes")));
        List<Integer> applied =
                rs.getArray("applied_reminder_minutes") == null ? null : ints(rs.getArray("applied_reminder_minutes"));
        int draftVersion = rs.getInt("draft_version");
        return new Row(
                id,
                RosterRuleTables.Head.of(rs),
                book -> new Roster(
                        id,
                        teamId,
                        title,
                        start,
                        end,
                        mode,
                        status,
                        deadline,
                        book,
                        templateId,
                        published,
                        createdBy,
                        createdAt,
                        updatedAt,
                        timezone,
                        details,
                        applied,
                        draftVersion));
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

    /** 멤버 줄과 할 수 있는 포지션(차례대로)을 함께 바꾼다. */
    private void upsertMember(UUID rosterId, RosterRuleIds ids, RosterMember member, Instant now) {
        jdbc.update(
                """
                INSERT INTO roster_members (roster_id, member_id, weekly_max_days, joined, added_at)
                VALUES (:roster, :member, :weeklyMax, :joined, :now)
                ON CONFLICT (roster_id, member_id) DO UPDATE
                   SET weekly_max_days = EXCLUDED.weekly_max_days,
                       first_published_revision = CASE WHEN roster_members.removed_at IS NULL
                                                       THEN roster_members.first_published_revision END,
                       removed_at = NULL
                """,
                new MapSqlParameterSource("roster", rosterId)
                        .addValue("member", member.memberId())
                        .addValue("weeklyMax", member.weeklyMaxDays())
                        .addValue("joined", member.joined().name())
                        .addValue("now", now.atOffset(ZoneOffset.UTC)));
        if (member.guest()) {
            // 임시 멤버 이름은 고칠 수 있다. 같은 근무표의 같은 이름은 (roster_id, name) 유일이 막는다(도메인이 잠근 채 먼저 본다).
            jdbc.update(
                    """
                    INSERT INTO roster_member_guests (roster_id, member_id, name)
                    VALUES (:roster, :member, :name)
                    ON CONFLICT (roster_id, member_id) DO UPDATE SET name = EXCLUDED.name
                    """,
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", member.memberId())
                            .addValue("name", member.guestName()));
        } else {
            // 회원 줄은 처음 넣을 때 한 번 — 근무 멤버 번호와 회원 번호의 짝은 바뀌지 않는다. 같은 회원이 다른 번호로 오면 (roster_id, user_id)
            // 유일이 막는다(다시 넣는 사람은 도메인이 옛 번호를 쓴다).
            jdbc.update(
                    """
                    INSERT INTO roster_member_accounts (roster_id, member_id, user_id)
                    VALUES (:roster, :member, :user)
                    ON CONFLICT (roster_id, member_id) DO NOTHING
                    """,
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", member.memberId())
                            .addValue("user", member.accountId()));
        }
        MapSqlParameterSource who = new MapSqlParameterSource("roster", rosterId).addValue("member", member.memberId());
        jdbc.update("DELETE FROM roster_member_positions WHERE roster_id = :roster AND member_id = :member", who);
        List<String> positions = member.positionIds();
        MapSqlParameterSource[] rows = new MapSqlParameterSource[positions.size()];
        for (int order = 0; order < positions.size(); order++) {
            rows[order] = new MapSqlParameterSource("roster", rosterId)
                    .addValue("member", member.memberId())
                    .addValue("position", ids.position(positions.get(order)))
                    .addValue("sortOrder", order);
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_member_positions (roster_id, member_id, position_id, sort_order)
                VALUES (:roster, :member, :position, :sortOrder)
                """,
                rows);
    }

    private void insertDayDemands(UUID rosterId, RosterRuleIds ids, List<DayDemand> entries) {
        for (DayDemand entry : entries) {
            jdbc.update(
                    """
                    INSERT INTO roster_day_demands (roster_id, work_date, shift_type_id, position_id, count)
                    VALUES (:roster, :date, :shift, :position, :count)
                    """,
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("date", entry.date())
                            .addValue("shift", ids.shift(entry.shiftId()))
                            .addValue("position", ids.position(entry.positionId()))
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
            Roster roster = rostersOf(jdbc.query(
                            "SELECT * FROM rosters WHERE id = :id",
                            new MapSqlParameterSource("id", rosterId),
                            (rs, i) -> row(rs)))
                    .get(0);
            return snapshotOf(roster);
        }

        @Override
        public void saveMember(RosterMember member, Instant now) {
            upsertMember(rosterId, rules.ids(rosterId), member, now);
            touch(now);
        }

        @Override
        public void removeMember(UUID memberId, int draftRevision, Instant now) {
            draft(draftRevision);
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId).addValue("member", memberId);
            int emptied = jdbc.update(
                    "DELETE FROM roster_draft_cells WHERE roster_id = :roster AND member_id = :member", params);
            // 회원 줄·포지션·신청은 근무 멤버 외래 키(CASCADE)로 함께 사라진다.
            jdbc.update("DELETE FROM roster_members WHERE roster_id = :roster AND member_id = :member", params);
            draftChanged(emptied);
            touch(now);
        }

        @Override
        public void replacePairs(List<Pair> pairs, Instant now) {
            rules.insertPairs(rosterId, pairs);
            touch(now);
        }

        @Override
        public void replaceDayDemand(LocalDate date, List<DayDemand> entries, Instant now) {
            jdbc.update(
                    "DELETE FROM roster_day_demands WHERE roster_id = :roster AND work_date = :date",
                    new MapSqlParameterSource("roster", rosterId).addValue("date", date));
            insertDayDemands(rosterId, rules.ids(rosterId), entries);
            touch(now);
        }

        @Override
        public void replaceDays(int revision, Collection<MemberDay> days, List<RosterAssignment> cells, Instant now) {
            draft(revision);
            int changed = deleteDraftDays(days);
            changed += insertDraft(cells, Map.of(), now);
            draftChanged(changed);
            touch(now);
        }

        @Override
        public int setWaived(int revision, Collection<CellKey> cells, boolean waived, Instant now) {
            boolean draft = isDraft(revision);
            RosterRuleIds ids = rules.ids(rosterId);
            MapSqlParameterSource[] updates = cells.stream()
                    .map(cell -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", cell.memberId())
                            .addValue("date", cell.date())
                            .addValue("shift", ids.shiftOrNull(cell.shiftId()))
                            .addValue("waived", waived)
                            .addValue("now", now.atOffset(ZoneOffset.UTC)))
                    .toArray(MapSqlParameterSource[]::new);
            int[] counts = jdbc.batchUpdate(
                    "UPDATE " + (draft ? "roster_draft_cells" : "roster_cells")
                            + " SET waived = :waived, updated_at = :now"
                            + " WHERE roster_id = :roster AND member_id = :member AND work_date = :date"
                            + " AND shift_type_id = :shift"
                            + (draft ? "" : " AND retired_at IS NULL"),
                    updates);
            int changed = 0;
            for (int count : counts) {
                changed += Math.max(count, 0);
            }
            if (draft) {
                draftChanged(changed);
            }
            touch(now);
            return changed;
        }

        @Override
        public void convertGuest(UUID memberId, UUID accountId, Instant now) {
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                    .addValue("member", memberId)
                    .addValue("user", accountId);
            // 곁 표 줄만 바꾼다 — 근무 멤버 줄과 그것을 가리키는 칸·신청·짝·포지션은 그대로다. 같은 회원이 이 근무표에 이미 있으면
            // (roster_id, user_id) 유일이 막는다(도메인이 잠근 채 먼저 본다).
            jdbc.update("DELETE FROM roster_member_guests WHERE roster_id = :roster AND member_id = :member", params);
            jdbc.update(
                    """
                    INSERT INTO roster_member_accounts (roster_id, member_id, user_id)
                    VALUES (:roster, :member, :user)
                    """,
                    params);
            touch(now);
        }

        @Override
        public int markForced(int revision, Collection<CellKey> cells, Instant now) {
            boolean draft = isDraft(revision);
            RosterRuleIds ids = rules.ids(rosterId);
            MapSqlParameterSource[] updates = cells.stream()
                    .map(cell -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", cell.memberId())
                            .addValue("date", cell.date())
                            .addValue("shift", ids.shiftOrNull(cell.shiftId()))
                            .addValue("now", now.atOffset(ZoneOffset.UTC)))
                    .toArray(MapSqlParameterSource[]::new);
            int[] counts = jdbc.batchUpdate(
                    "UPDATE " + (draft ? "roster_draft_cells" : "roster_cells")
                            + " SET forced = TRUE, updated_at = :now"
                            + " WHERE roster_id = :roster AND member_id = :member AND work_date = :date"
                            + " AND shift_type_id = :shift"
                            + (draft ? "" : " AND retired_at IS NULL"),
                    updates);
            int changed = 0;
            for (int count : counts) {
                changed += Math.max(count, 0);
            }
            if (draft) {
                draftChanged(changed);
            }
            touch(now);
            return changed;
        }

        @Override
        public void linkSchedules(Map<CellKey, UUID> scheduleIds, Instant now) {
            RosterRuleIds ids = rules.ids(rosterId);
            MapSqlParameterSource[] updates = scheduleIds.entrySet().stream()
                    .map(entry -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", entry.getKey().memberId())
                            .addValue("date", entry.getKey().date())
                            .addValue("shift", ids.shiftOrNull(entry.getKey().shiftId()))
                            .addValue("schedule", entry.getValue())
                            .addValue("now", now.atOffset(ZoneOffset.UTC)))
                    .toArray(MapSqlParameterSource[]::new);
            jdbc.batchUpdate(
                    """
                    UPDATE roster_cells SET schedule_id = :schedule, updated_at = :now
                     WHERE roster_id = :roster AND member_id = :member AND work_date = :date
                       AND shift_type_id = :shift AND retired_at IS NULL AND schedule_id IS NULL
                    """,
                    updates);
            touch(now);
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
            if (isDraft(revision)) {
                return jdbc.query(
                        "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM roster_draft_cells c"
                                + RosterRows.cellKeysJoin("c") + RosterRows.cellAccountJoin("c")
                                + " WHERE c.roster_id = :roster ORDER BY c.work_date, ca.user_id, c.member_id, shift_key",
                        new MapSqlParameterSource("roster", rosterId),
                        (rs, i) ->
                                new LinkedCell(RosterRows.assignment(rs), null, rs.getObject("swap_id", UUID.class)));
            }
            return jdbc.query(
                    "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM roster_cells c" + RosterRows.cellKeysJoin("c")
                            + RosterRows.cellAccountJoin("c")
                            + " WHERE c.roster_id = :roster AND c.retired_at IS NULL"
                            + " ORDER BY c.work_date, ca.user_id, c.member_id, shift_key",
                    new MapSqlParameterSource("roster", rosterId),
                    (rs, i) -> new LinkedCell(
                            RosterRows.assignment(rs),
                            rs.getObject("schedule_id", UUID.class),
                            rs.getObject("swap_id", UUID.class)));
        }

        @Override
        public Map<CellKey, UUID> retiredSchedules() {
            Map<CellKey, UUID> found = new HashMap<>();
            jdbc.query(
                    "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM roster_cells c" + RosterRows.cellKeysJoin("c")
                            + " WHERE c.roster_id = :roster AND c.retired_at IS NOT NULL AND c.schedule_id IS NOT NULL"
                            + " ORDER BY c.retired_at, c.id",
                    new MapSqlParameterSource("roster", rosterId),
                    rs -> {
                        found.put(RosterRows.assignment(rs).key(), rs.getObject("schedule_id", UUID.class));
                    });
            return found;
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
            draft(revision);
            syncPublished(cells, scheduleIds, swapIds, now);
            if (!draftDays.isEmpty()) {
                int changed = deleteDraftDays(draftDays);
                changed += insertDraft(draftCells, swapIds, now);
                draftChanged(changed);
            }
            jdbc.update(
                    "UPDATE rosters SET published_revision = :revision, updated_at = :now WHERE id = :roster",
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("revision", revision)
                            .addValue("now", now.atOffset(ZoneOffset.UTC)));
        }

        @Override
        public void publish(
                int revision,
                ZoneId timezone,
                Map<CellKey, UUID> scheduleIds,
                List<Integer> appliedReminders,
                Instant now) {
            draft(revision);
            OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
            // 게시본을 다듬기와 같게 — 바뀐 칸 표시도 다듬기 것 그대로(근무 바꾸기로 바뀐 칸은 그대로 게시해도 "바뀐 칸"이 남는다).
            List<RosterAssignment> cells = new ArrayList<>();
            Map<CellKey, UUID> swapped = new HashMap<>();
            for (LinkedCell cell : linkedCells(revision)) {
                cells.add(cell.cell());
                if (cell.swapId() != null) {
                    swapped.put(cell.cell().key(), cell.swapId());
                }
            }
            syncPublished(cells, scheduleIds, swapped, now);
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
            // 다듬기는 그대로 다음 다듬기다(게시본과 같다).
            // 고르지 않은 대안은 계산 중간물이다 — 게시하면 지운다(S6). 고른 대안은 무엇으로 시작했는지의 기록으로 남는다. 대안을 잃은
            // 계산은 지문을 비워 다시 쓰지 않는다 — 같은 입력의 "처음부터 다시 짜기"가 남은 대안 하나(또는 0개)를 옮겨 오지 않고 다시 푼다.
            MapSqlParameterSource byRoster = new MapSqlParameterSource("roster", rosterId);
            jdbc.update(
                    """
                    UPDATE roster_solve_runs SET input_hash = NULL
                     WHERE roster_id = :roster
                       AND id IN (SELECT d.run_id FROM roster_candidates d WHERE d.chosen_at IS NULL)
                    """,
                    byRoster);
            jdbc.update(
                    """
                    DELETE FROM roster_candidates d
                     USING roster_solve_runs s
                     WHERE s.id = d.run_id AND s.roster_id = :roster AND d.chosen_at IS NULL
                    """,
                    byRoster);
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
        public int markLeft(UUID memberId, int draftRevision, LocalDate from, LeftReason reason, Instant now) {
            draft(draftRevision);
            MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                    .addValue("member", memberId)
                    .addValue("reason", reason.name())
                    .addValue("from", from)
                    .addValue("now", now.atOffset(ZoneOffset.UTC));
            // 빠진 때만 적는다 — 까닭(모임장이 뺐나·모임을 떠났나)은 모임 멤버 줄에서 읽는다(RosterRows.MEMBER_LEFT_REASON, 재설계 PR-D).
            jdbc.update(
                    """
                    UPDATE roster_members SET removed_at = :now
                     WHERE roster_id = :roster AND member_id = :member AND removed_at IS NULL
                    """,
                    params);
            int emptied = jdbc.update(
                    """
                    DELETE FROM roster_draft_cells
                     WHERE roster_id = :roster AND member_id = :member AND work_date >= :from
                    """,
                    params);
            draftChanged(emptied);
            touch(now);
            return emptied;
        }

        /**
         * 적을 것이 없다 — 까닭은 모임 멤버 줄에서 읽는다(재설계 PR-D). 모임을 떠나면 그 줄이 빠진 줄이 되어, 빠진 때보다 앞서 들어와 남은 멤버
         * 줄이 없으니 TEAM_LEFT로 읽힌다. 빠진 때는 그대로다(지금과 같다).
         */
        @Override
        public void markRemovedRowTeamLeft(UUID memberId) {}

        @Override
        public Set<UUID> markMembersPublished(int revision) {
            return Set.copyOf(jdbc.queryForList(
                    """
                    UPDATE roster_members SET first_published_revision = :revision
                     WHERE roster_id = :roster AND first_published_revision IS NULL AND removed_at IS NULL
                    RETURNING member_id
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

        /** 지금 게시 번호 — 잠근 트랜잭션 안에서 다시 읽는다. */
        private int publishedRevision() {
            Integer revision = jdbc.queryForObject(
                    "SELECT published_revision FROM rosters WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId),
                    Integer.class);
            return revision == null ? 0 : revision;
        }

        /** 차수 번호가 다듬기(게시 번호 + 1)인지 게시본(게시 번호, 게시 전이면 0)인지. 둘 다 아니면 부르는 쪽이 잘못 센 것이다. */
        private boolean isDraft(int revision) {
            int published = publishedRevision();
            if (revision == published + 1) {
                return true;
            }
            if (revision == published) {
                // 게시 전(0)이면 게시본은 비어 있다 — 읽는 쪽은 빈 판을 받는다(옛 차수 0과 같다).
                return false;
            }
            throw new IllegalArgumentException(
                    "roster " + rosterId + " has published revision " + published + ", not " + revision);
        }

        /** 다듬기에만 쓰는 일이다. */
        private void draft(int revision) {
            if (!isDraft(revision)) {
                throw new IllegalArgumentException(
                        "roster " + rosterId + " writes the draft at revision " + (revision + 1) + ", not " + revision);
            }
        }

        /** 다듬기 칸을 하나라도 바꿨으면 다듬기 번호를 올린다 — 빈 칸만 채우기가 "그사이 바뀌었나"를 이것으로 본다. */
        private void draftChanged(int rows) {
            if (rows > 0) {
                jdbc.update(
                        "UPDATE rosters SET draft_version = draft_version + 1 WHERE id = :id",
                        new MapSqlParameterSource("id", rosterId));
            }
        }

        /** 다듬기에서 그 사람 × 날의 칸을 지운다. @return 지운 줄 수 */
        private int deleteDraftDays(Collection<MemberDay> days) {
            if (days.isEmpty()) {
                return 0;
            }
            MapSqlParameterSource[] deletes = days.stream()
                    .map(day -> new MapSqlParameterSource("roster", rosterId)
                            .addValue("member", day.memberId())
                            .addValue("date", day.date()))
                    .toArray(MapSqlParameterSource[]::new);
            int deleted = 0;
            for (int count : jdbc.batchUpdate(
                    "DELETE FROM roster_draft_cells WHERE roster_id = :roster AND member_id = :member AND work_date = :date",
                    deletes)) {
                deleted += Math.max(count, 0);
            }
            return deleted;
        }

        /** 다듬기에 칸을 넣는다 — 바뀐 칸 표시는 칸의 열쇠로 찾아 함께 적는다(없으면 비운다). @return 넣은 줄 수 */
        private int insertDraft(List<RosterAssignment> cells, Map<CellKey, UUID> swapIds, Instant now) {
            if (cells.isEmpty()) {
                return 0;
            }
            RosterRuleIds ids = rules.ids(rosterId);
            MapSqlParameterSource[] inserts = cells.stream()
                    .map(cell ->
                            cellParams(ids, UuidV7.generate(), cell, now).addValue("swap", swapIds.get(cell.key())))
                    .toArray(MapSqlParameterSource[]::new);
            jdbc.batchUpdate(
                    """
                    INSERT INTO roster_draft_cells
                        (id, roster_id, member_id, work_date, shift_type_id, position_id, origin, waived, forced, swap_id,
                         created_at, updated_at)
                    VALUES (:id, :roster, :member, :date, :shift, :position, :origin, :waived, :forced, :swap, :now, :now)
                    """,
                    inserts);
            return cells.size();
        }

        /** 게시본에 지금 있는 칸 한 줄. */
        private record Live(UUID id, RosterAssignment cell, UUID scheduleId, UUID swapId) {}

        /**
         * 게시본을 {@code next}로 맞춘다(재설계 5-2). 칸은 사람 × 날 × 근무로 맞댄다.
         *
         * <ul>
         *   <li>있던 칸이고 이을 일정이 같거나(그대로) 있던 칸에 일정이 없었으면 — 줄을 고친다(칸 id 유지).
         *   <li>있던 칸인데 이을 일정이 다르면 — 옛 줄을 빠진 칸으로 남기고(옛 일정이 계속 가리킨다: 지난날의 바뀐 칸, 다시 만든 일정) 새 줄을 넣는다.
         *   <li>없던 칸 — 넣는다.
         *   <li>{@code next}에 없는 칸 — 일정을 이었으면 빠진 칸으로 남기고(떠난 멤버의 이미 시작한 근무·지운 근무 일정), 아니면 지운다.
         * </ul>
         *
         * 빠진 칸을 먼저 적고 새 줄을 넣는다 — 지금 칸 유일 색인(빠진 칸 빼고)이 같은 열쇠의 두 줄을 막는다.
         */
        private void syncPublished(
                List<RosterAssignment> next, Map<CellKey, UUID> scheduleIds, Map<CellKey, UUID> swapIds, Instant now) {
            OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
            Map<CellKey, Live> live = new HashMap<>();
            jdbc.query(
                    "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM roster_cells c" + RosterRows.cellKeysJoin("c")
                            + " WHERE c.roster_id = :roster AND c.retired_at IS NULL",
                    new MapSqlParameterSource("roster", rosterId),
                    rs -> {
                        RosterAssignment cell = RosterRows.assignment(rs);
                        live.put(
                                cell.key(),
                                new Live(
                                        rs.getObject("id", UUID.class),
                                        cell,
                                        rs.getObject("schedule_id", UUID.class),
                                        rs.getObject("swap_id", UUID.class)));
                    });
            Map<CellKey, RosterAssignment> wanted = new java.util.LinkedHashMap<>();
            next.forEach(cell -> wanted.putIfAbsent(cell.key(), cell));

            List<UUID> retire = new ArrayList<>();
            List<UUID> drop = new ArrayList<>();
            List<MapSqlParameterSource> updates = new ArrayList<>();
            List<RosterAssignment> inserts = new ArrayList<>();
            RosterRuleIds ids = rules.ids(rosterId);
            live.forEach((key, row) -> {
                if (!wanted.containsKey(key)) {
                    (row.scheduleId() != null ? retire : drop).add(row.id());
                }
            });
            wanted.forEach((key, cell) -> {
                Live row = live.get(key);
                UUID schedule = scheduleIds.get(key);
                UUID swap = swapIds.get(key);
                if (row == null) {
                    inserts.add(cell);
                } else if (row.scheduleId() != null && !row.scheduleId().equals(schedule)) {
                    retire.add(row.id());
                    inserts.add(cell);
                } else if (!row.cell().equals(cell)
                        || !java.util.Objects.equals(row.scheduleId(), schedule)
                        || !java.util.Objects.equals(row.swapId(), swap)) {
                    updates.add(cellParams(ids, row.id(), cell, now)
                            .addValue("schedule", schedule)
                            .addValue("swap", swap));
                }
            });
            if (!retire.isEmpty()) {
                jdbc.update(
                        "UPDATE roster_cells SET retired_at = :now, updated_at = :now WHERE id IN (:ids)",
                        new MapSqlParameterSource("ids", retire).addValue("now", at));
            }
            if (!drop.isEmpty()) {
                jdbc.update("DELETE FROM roster_cells WHERE id IN (:ids)", new MapSqlParameterSource("ids", drop));
            }
            if (!updates.isEmpty()) {
                jdbc.batchUpdate(
                        """
                        UPDATE roster_cells
                           SET position_id = :position, origin = :origin, waived = :waived, forced = :forced,
                               schedule_id = :schedule, swap_id = :swap, updated_at = :now
                         WHERE id = :id
                        """,
                        updates.toArray(MapSqlParameterSource[]::new));
            }
            reviveRetired(inserts, scheduleIds, swapIds, ids, now);
            if (!inserts.isEmpty()) {
                jdbc.batchUpdate(
                        """
                        INSERT INTO roster_cells
                            (id, roster_id, member_id, work_date, shift_type_id, position_id, origin, waived, forced,
                             schedule_id, swap_id, created_at, updated_at)
                        VALUES (:id, :roster, :member, :date, :shift, :position, :origin, :waived, :forced,
                                :schedule, :swap, :now, :now)
                        """,
                        inserts.stream()
                                .map(cell -> cellParams(ids, UuidV7.generate(), cell, now)
                                        .addValue("schedule", scheduleIds.get(cell.key()))
                                        .addValue("swap", swapIds.get(cell.key())))
                                .toArray(MapSqlParameterSource[]::new));
            }
            syncShiftRows();
        }

        /**
         * 다시 이은 일정(빠진 칸이 가리키던 일정 — {@link #retiredSchedules})의 칸은 넣지 않고 그 빠진 칸 줄을 되살린다. 일정 하나는 칸 하나다
         * ({@code uq_roster_cells_schedule}). 같은 열쇠의 지금 칸은 위에서 이미 빠진 칸으로 적었다. 되살린 칸은 {@code inserts}에서 뺀다.
         */
        private void reviveRetired(
                List<RosterAssignment> inserts,
                Map<CellKey, UUID> scheduleIds,
                Map<CellKey, UUID> swapIds,
                RosterRuleIds ids,
                Instant now) {
            List<UUID> wantedSchedules = inserts.stream()
                    .map(cell -> scheduleIds.get(cell.key()))
                    .filter(java.util.Objects::nonNull)
                    .toList();
            if (wantedSchedules.isEmpty()) {
                return;
            }
            Map<UUID, UUID> retiredRowOf = new HashMap<>();
            jdbc.query(
                    "SELECT id, schedule_id FROM roster_cells"
                            + " WHERE roster_id = :roster AND retired_at IS NOT NULL AND schedule_id IN (:schedules)",
                    new MapSqlParameterSource("roster", rosterId).addValue("schedules", wantedSchedules),
                    rs -> {
                        retiredRowOf.put(rs.getObject("schedule_id", UUID.class), rs.getObject("id", UUID.class));
                    });
            if (retiredRowOf.isEmpty()) {
                return;
            }
            List<MapSqlParameterSource> revived = new ArrayList<>();
            inserts.removeIf(cell -> {
                UUID row = retiredRowOf.get(scheduleIds.get(cell.key()));
                if (row == null) {
                    return false;
                }
                revived.add(cellParams(ids, row, cell, now)
                        .addValue("schedule", scheduleIds.get(cell.key()))
                        .addValue("swap", swapIds.get(cell.key())));
                return true;
            });
            jdbc.batchUpdate(
                    """
                    UPDATE roster_cells
                       SET position_id = :position, origin = :origin, waived = :waived, forced = :forced,
                           schedule_id = :schedule, swap_id = :swap, retired_at = NULL, updated_at = :now
                     WHERE id = :id
                    """,
                    revived.toArray(MapSqlParameterSource[]::new));
        }

        /**
         * 게시본 칸(빠진 칸 포함)이 가리키는 일정마다 근무 곁 줄 = 그 칸의 시간대·날(재설계 PR-C). 근무표 시간대는 고정이라 revision을 적지 않는다.
         * 일정의 성격은 만들 때 근무(SHIFT)로 적었다. 같은 날 같은 시간대 규칙은 제약 트리거가 커밋에서 본다 — 게시는 근무표를 잠근 채다.
         */
        private void syncShiftRows() {
            jdbc.update(
                    """
                    INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
                    SELECT c.schedule_id, c.shift_type_id, NULL, c.work_date
                      FROM roster_cells c
                     WHERE c.roster_id = :roster AND c.schedule_id IS NOT NULL
                    ON CONFLICT (schedule_id) DO UPDATE
                       SET shift_type_id = EXCLUDED.shift_type_id, shift_type_revision = NULL, shift_date = EXCLUDED.shift_date
                     WHERE schedule_shifts.shift_type_id IS DISTINCT FROM EXCLUDED.shift_type_id
                        OR schedule_shifts.shift_date IS DISTINCT FROM EXCLUDED.shift_date
                        OR schedule_shifts.shift_type_revision IS NOT NULL
                    """,
                    new MapSqlParameterSource("roster", rosterId));
        }

        private MapSqlParameterSource cellParams(RosterRuleIds ids, UUID id, RosterAssignment cell, Instant now) {
            return new MapSqlParameterSource("id", id)
                    .addValue("roster", rosterId)
                    .addValue("member", cell.memberId())
                    .addValue("date", cell.date())
                    .addValue("shift", ids.shift(cell.shiftId()))
                    .addValue("position", ids.position(cell.positionId()))
                    .addValue("origin", cell.origin().name())
                    .addValue("waived", cell.waived())
                    .addValue("forced", cell.forced())
                    .addValue("now", now.atOffset(ZoneOffset.UTC));
        }

        private void touch(Instant now) {
            jdbc.update(
                    "UPDATE rosters SET updated_at = :now WHERE id = :id",
                    new MapSqlParameterSource("id", rosterId).addValue("now", now.atOffset(ZoneOffset.UTC)));
        }
    }
}

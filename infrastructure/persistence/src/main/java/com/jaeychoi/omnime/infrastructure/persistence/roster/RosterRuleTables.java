package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.roster.rules.Condition;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.HolidayMode;
import com.jaeychoi.omnime.domain.roster.rules.InvalidRuleBookException;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.rules.SwapRules;
import com.jaeychoi.omnime.infrastructure.persistence.shift.ShiftTypeValues;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 근무표의 근무 규칙 ↔ 표(재설계 5-1). 근무 시간대는 {@code shift_types}(근무표 소속), 포지션·필요 인원·근무 조건·짝은 제 표, 공휴일
 * 방식과 근무 바꾸기는 {@code rosters} 칸이다. 계산기·검사·Omni는 지금처럼 메모리의 {@link RuleBook}을 쓰고, 여기서 표를 읽어 조립한다.
 *
 * <p>근무 규칙 안의 id(시간대 {@code rule_id}·포지션 {@code rule_id})가 도메인과 앱의 열쇠 그대로다. 목록 차례는 {@code sort_order}가
 * 지킨다. 조립하며 도메인 검사를 다시 지난다 — 여기서 틀리면 요청이 아니라 저장된 값이 틀린 것이라 500이다.
 *
 * <p>짝의 사람은 그 근무표의 근무 멤버 번호다(임시 멤버 서버 2) — 근무 멤버 줄을 지우면(게시 전 멤버 빼기, 탈퇴 파기) 외래 키가 그 짝을
 * 함께 지운다. 그래서 짝은 멤버를 넣은 뒤에 넣는다({@link #insertPairs}).
 */
final class RosterRuleTables {

    private final NamedParameterJdbcTemplate jdbc;
    private final ShiftTypeValues shiftValues;

    RosterRuleTables(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.shiftValues = new ShiftTypeValues(jdbc);
    }

    /** {@code rosters} 줄에 있는 규칙 칸 — 공휴일 방식과 근무 바꾸기. */
    record Head(HolidayMode holidayMode, SwapRules swap) {

        static Head of(ResultSet rs) throws SQLException {
            return new Head(
                    HolidayMode.valueOf(rs.getString("holiday_mode")),
                    new SwapRules(
                            rs.getBoolean("swap_enabled"),
                            rs.getBoolean("swap_owner_approval"),
                            rs.getInt("swap_lock_hours")));
        }
    }

    RuleBook read(UUID rosterId, Head head) {
        return readAll(Map.of(rosterId, head)).get(rosterId);
    }

    /** 근무표마다의 규칙 — 표마다 한 번씩 묶어 읽는다. */
    Map<UUID, RuleBook> readAll(Map<UUID, Head> heads) {
        Map<UUID, RuleBook> books = new LinkedHashMap<>();
        if (heads.isEmpty()) {
            return books;
        }
        Set<UUID> ids = heads.keySet();
        MapSqlParameterSource params = new MapSqlParameterSource("rosters", Set.copyOf(ids));
        Map<UUID, List<ShiftType>> shifts = new HashMap<>();
        Map<UUID, String> shiftKeys = new HashMap<>();
        shiftValues
                .ofRosters(ids)
                .forEach((rosterId, rows) -> rows.forEach(row -> {
                    ShiftTypeValues.Value value = row.value();
                    shiftKeys.put(value.id(), row.ruleId());
                    shifts.computeIfAbsent(rosterId, any -> new ArrayList<>())
                            .add(guarded(() -> new ShiftType(
                                    row.ruleId(),
                                    value.name(),
                                    value.code(),
                                    value.start(),
                                    value.end(),
                                    value.breakMinutes(),
                                    value.night(),
                                    value.color())));
                }));
        // 포지션·필요 인원·근무 조건·짝은 한 번에 — 근무표 읽기마다 왕복이 늘지 않게(근무 시간대는 값 읽기 한 곳 ShiftTypeValues가 읽는다).
        Map<UUID, List<Position>> positions = new HashMap<>();
        Map<UUID, String> positionKeys = new HashMap<>();
        Map<UUID, List<Condition>> conditions = new HashMap<>();
        Map<UUID, List<Pair>> pairs = new HashMap<>();
        record DemandRow(UUID rosterId, UUID shiftTypeId, UUID positionId, int weekday, int weekend) {}
        List<DemandRow> demandRows = new ArrayList<>();
        jdbc.query(
                """
                SELECT 'P' AS kind, roster_id, sort_order, id AS ref1, NULL::uuid AS ref2, rule_id AS t1, name AS t2,
                       short_name AS t3, NULL::int AS n1, NULL::int AS n2, NULL::boolean AS b1, NULL::date AS d1, NULL::date AS d2
                  FROM roster_positions WHERE roster_id IN (:rosters)
                UNION ALL
                SELECT 'D', roster_id, sort_order, shift_type_id, position_id, NULL, NULL, NULL, weekday, weekend, NULL, NULL, NULL
                  FROM roster_base_demands WHERE roster_id IN (:rosters)
                UNION ALL
                SELECT 'C', roster_id, sort_order, NULL, NULL, type, NULL, NULL, value, NULL, hard, NULL, NULL
                  FROM roster_conditions WHERE roster_id IN (:rosters)
                UNION ALL
                SELECT 'R', roster_id, sort_order, first_member_id, second_member_id, kind, NULL, NULL, NULL, NULL, hard, from_date,
                       to_date
                  FROM roster_pairs WHERE roster_id IN (:rosters)
                ORDER BY roster_id, kind, sort_order
                """,
                params,
                rs -> {
                    UUID rosterId = rs.getObject("roster_id", UUID.class);
                    UUID ref1 = rs.getObject("ref1", UUID.class);
                    UUID ref2 = rs.getObject("ref2", UUID.class);
                    String t1 = rs.getString("t1");
                    switch (rs.getString("kind")) {
                        case "P" -> {
                            String name = rs.getString("t2");
                            String shortName = rs.getString("t3");
                            positionKeys.put(ref1, t1);
                            positions
                                    .computeIfAbsent(rosterId, any -> new ArrayList<>())
                                    .add(guarded(() -> new Position(t1, name, shortName)));
                        }
                        case "D" -> demandRows.add(
                                new DemandRow(rosterId, ref1, ref2, rs.getInt("n1"), rs.getInt("n2")));
                        case "C" -> {
                            Integer value = rs.getObject("n1", Integer.class);
                            boolean hard = rs.getBoolean("b1");
                            conditions
                                    .computeIfAbsent(rosterId, any -> new ArrayList<>())
                                    .add(guarded(() -> new Condition(ConditionType.parse(t1), value, hard)));
                        }
                        default -> {
                            boolean hard = rs.getBoolean("b1");
                            LocalDate from = rs.getObject("d1", LocalDate.class);
                            LocalDate to = rs.getObject("d2", LocalDate.class);
                            pairs.computeIfAbsent(rosterId, any -> new ArrayList<>())
                                    .add(guarded(() -> new Pair(PairKind.valueOf(t1), ref1, ref2, from, to, hard)));
                        }
                    }
                });
        Map<UUID, List<Demand>> demand = new HashMap<>();
        for (DemandRow row : demandRows) {
            String shiftKey = shiftKeys.get(row.shiftTypeId());
            String positionKey = row.positionId() == null ? null : positionKeys.get(row.positionId());
            demand.computeIfAbsent(row.rosterId(), any -> new ArrayList<>())
                    .add(guarded(() -> new Demand(shiftKey, positionKey, row.weekday(), row.weekend())));
        }
        for (Map.Entry<UUID, Head> entry : heads.entrySet()) {
            UUID id = entry.getKey();
            Head head = entry.getValue();
            books.put(
                    id,
                    guarded(() -> new RuleBook(
                            RuleBook.CURRENT_VERSION,
                            positions.getOrDefault(id, List.of()),
                            shifts.getOrDefault(id, List.of()),
                            demand.getOrDefault(id, List.of()),
                            head.holidayMode(),
                            conditions.getOrDefault(id, List.of()),
                            pairs.getOrDefault(id, List.of()),
                            head.swap())));
        }
        return books;
    }

    /**
     * 새 근무표의 규칙을 표로 펼친다({@code rosters} 줄을 넣은 뒤, 같은 트랜잭션). 시간대·포지션은 새 UUID를 받는다. 짝은 멤버를 넣은 뒤
     * {@link #insertPairs}로 따로 넣는다(짝이 근무 멤버를 가리킨다).
     *
     * @return 이 근무표의 열쇠 대응 — 이어서 넣는 멤버·특정 날 인원이 쓴다
     */
    RosterRuleIds insert(UUID rosterId, RuleBook book, Instant now) {
        Map<String, UUID> shiftIds = new LinkedHashMap<>();
        Map<String, UUID> positionIds = new LinkedHashMap<>();
        List<ShiftType> shifts = book.shifts();
        MapSqlParameterSource[] shiftRows = new MapSqlParameterSource[shifts.size()];
        for (int order = 0; order < shifts.size(); order++) {
            ShiftType shift = shifts.get(order);
            UUID id = UuidV7.generate();
            shiftIds.put(shift.id(), id);
            shiftRows[order] = new MapSqlParameterSource("id", id)
                    .addValue("roster", rosterId)
                    .addValue("rule", shift.id())
                    .addValue("name", shift.name())
                    .addValue("code", shift.code())
                    .addValue("start", shift.start())
                    .addValue("end", shift.end())
                    .addValue("breakMinutes", shift.breakMinutes())
                    .addValue("night", shift.night())
                    .addValue("color", shift.color())
                    .addValue("sortOrder", order)
                    .addValue("now", now.atOffset(ZoneOffset.UTC));
        }
        jdbc.batchUpdate(
                """
                INSERT INTO shift_types (id, roster_id, rule_id, name, code, start_time, end_time, break_minutes, night, color,
                                         sort_order, revision, created_at, updated_at)
                VALUES (:id, :roster, :rule, :name, :code, :start, :end, :breakMinutes, :night, :color, :sortOrder, 1, :now, :now)
                """,
                shiftRows);
        List<Position> positions = book.positions();
        MapSqlParameterSource[] positionRows = new MapSqlParameterSource[positions.size()];
        for (int order = 0; order < positions.size(); order++) {
            Position position = positions.get(order);
            UUID id = UuidV7.generate();
            positionIds.put(position.id(), id);
            positionRows[order] = new MapSqlParameterSource("id", id)
                    .addValue("roster", rosterId)
                    .addValue("rule", position.id())
                    .addValue("name", position.name())
                    .addValue("shortName", position.shortName())
                    .addValue("sortOrder", order);
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_positions (id, roster_id, rule_id, name, short_name, sort_order)
                VALUES (:id, :roster, :rule, :name, :shortName, :sortOrder)
                """,
                positionRows);
        RosterRuleIds ids = RosterRuleIds.fresh(rosterId, shiftIds, positionIds);
        List<Demand> demand = book.demand();
        MapSqlParameterSource[] demandRows = new MapSqlParameterSource[demand.size()];
        for (int order = 0; order < demand.size(); order++) {
            Demand cell = demand.get(order);
            demandRows[order] = new MapSqlParameterSource("roster", rosterId)
                    .addValue("shift", ids.shift(cell.shiftId()))
                    .addValue("position", ids.position(cell.positionId()))
                    .addValue("weekday", cell.weekday())
                    .addValue("weekend", cell.weekend())
                    .addValue("sortOrder", order);
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_base_demands (roster_id, shift_type_id, position_id, weekday, weekend, sort_order)
                VALUES (:roster, :shift, :position, :weekday, :weekend, :sortOrder)
                """,
                demandRows);
        List<Condition> conditions = book.conditions();
        MapSqlParameterSource[] conditionRows = new MapSqlParameterSource[conditions.size()];
        for (int order = 0; order < conditions.size(); order++) {
            Condition condition = conditions.get(order);
            conditionRows[order] = new MapSqlParameterSource("roster", rosterId)
                    .addValue("type", condition.type().name())
                    .addValue("value", condition.value())
                    .addValue("hard", condition.hard())
                    .addValue("sortOrder", order);
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_conditions (roster_id, type, value, hard, sort_order)
                VALUES (:roster, :type, :value, :hard, :sortOrder)
                """,
                conditionRows);
        return ids;
    }

    /**
     * 근무표의 짝을 통째로 바꾼다(같은 트랜잭션). 사람은 근무 멤버 번호라 그 멤버 줄이 먼저 있어야 한다 — 새 근무표는 멤버를 넣은 뒤에 부른다.
     * 차례는 목록 차례 그대로 0부터다.
     */
    void insertPairs(UUID rosterId, List<Pair> pairs) {
        jdbc.update(
                "DELETE FROM roster_pairs WHERE roster_id = :roster", new MapSqlParameterSource("roster", rosterId));
        MapSqlParameterSource[] pairRows = new MapSqlParameterSource[pairs.size()];
        for (int order = 0; order < pairs.size(); order++) {
            Pair pair = pairs.get(order);
            pairRows[order] = new MapSqlParameterSource("roster", rosterId)
                    .addValue("sortOrder", order)
                    .addValue("kind", pair.kind().name())
                    .addValue("first", pair.first())
                    .addValue("second", pair.second())
                    .addValue("from", pair.from())
                    .addValue("to", pair.to())
                    .addValue("hard", pair.hard());
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_pairs (roster_id, sort_order, kind, first_member_id, second_member_id, from_date, to_date, hard)
                VALUES (:roster, :sortOrder, :kind, :first, :second, :from, :to, :hard)
                """,
                pairRows);
    }

    /** 근무표들의 열쇠 대응. */
    Map<UUID, RosterRuleIds> ids(Collection<UUID> rosterIds) {
        return RosterRuleIds.ofAll(jdbc, rosterIds);
    }

    RosterRuleIds ids(UUID rosterId) {
        return RosterRuleIds.of(jdbc, rosterId);
    }

    private static <T> T guarded(java.util.function.Supplier<T> build) {
        try {
            return build.get();
        } catch (InvalidRuleBookException | IllegalArgumentException | DateTimeException e) {
            throw new IllegalStateException("stored roster rules are invalid", e);
        }
    }
}

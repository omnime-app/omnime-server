package com.jaeychoi.omnime.infrastructure.persistence.shift;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * 근무 시간대의 값(이름·약칭·시각·휴게·야간·색)을 읽는 한 곳({@code shift_types} + {@code shift_type_history}, 재설계 4-1).
 *
 * <p>근무가 가리키는 (시간대, revision)이 지금 줄의 revision과 같으면 지금 값, 아니면 이력의 값이다. 어느 쪽에도 없으면 조용히 빈 값을 주지
 * 않고 오류로 드러낸다 — 점검 조회문 ⑥이 같은 것을 운영 데이터에서 본다.
 *
 * <p>근무표의 시간대는 근무표를 만들 때 정해지고 고치는 길이 없어 revision이 늘 1이다 — {@link #ofRosters}가 근무표째 묶어 읽는다.
 */
public final class ShiftTypeValues {

    private static final String COLUMNS = "id, revision, name, code, start_time, end_time, break_minutes, night, color";

    private final NamedParameterJdbcTemplate jdbc;

    public ShiftTypeValues(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 가리키는 값 하나 — 시간대 id와 그 근무를 넣을 때의 revision. */
    public record Ref(UUID id, int revision) {}

    /**
     * 그 revision의 값. 시각·휴게는 소속 없는 지운 줄 — 시간대를 지운 개인 근무의 복사값으로 만든 줄(V20261101_2100) — 에서만 비어 있다. 그 근무에는
     * 시각·휴게가 복사된 적이 없다(휴게가 없으면 응답에서 빠지고 합계는 휴게 없이 센다).
     */
    public record Value(
            UUID id,
            int revision,
            String name,
            String code,
            LocalTime start,
            LocalTime end,
            Integer breakMinutes,
            boolean night,
            String color) {}

    /** 근무표의 시간대 하나 — 근무 규칙 안의 id(앱이 보고 보내는 열쇠)와 차례. */
    public record RosterShift(UUID rosterId, String ruleId, Value value) {}

    /**
     * @throws IllegalStateException 그 시간대가 없거나, 그 revision이 지금에도 이력에도 없다
     */
    public Value at(UUID shiftTypeId, int revision) {
        Ref ref = new Ref(shiftTypeId, revision);
        return atAll(List.of(ref)).get(ref);
    }

    /**
     * 묶어 읽기 — 지금 줄 한 번, 이력 한 번.
     *
     * @throws IllegalStateException 하나라도 지금에도 이력에도 없다
     */
    public Map<Ref, Value> atAll(Collection<Ref> refs) {
        Map<Ref, Value> found = new HashMap<>();
        if (refs.isEmpty()) {
            return found;
        }
        Set<UUID> ids = refs.stream().map(Ref::id).collect(Collectors.toSet());
        Map<UUID, Value> current = new HashMap<>();
        jdbc.query(
                "SELECT " + COLUMNS + " FROM shift_types WHERE id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    Value value = value(rs);
                    current.put(value.id(), value);
                });
        List<Ref> older = new ArrayList<>();
        for (Ref ref : refs) {
            Value now = current.get(ref.id());
            if (now != null && now.revision() == ref.revision()) {
                found.put(ref, now);
            } else {
                older.add(ref);
            }
        }
        if (!older.isEmpty()) {
            jdbc.query(
                    "SELECT shift_type_id AS id, " + COLUMNS.substring("id, ".length())
                            + " FROM shift_type_history WHERE shift_type_id IN (:ids)",
                    new MapSqlParameterSource("ids", older.stream().map(Ref::id).collect(Collectors.toSet())),
                    rs -> {
                        Value value = value(rs);
                        Ref ref = new Ref(value.id(), value.revision());
                        if (older.contains(ref)) {
                            found.put(ref, value);
                        }
                    });
        }
        for (Ref ref : refs) {
            if (!found.containsKey(ref)) {
                throw new IllegalStateException(
                        "shift type " + ref.id() + " has no revision " + ref.revision() + " now or in its history");
            }
        }
        return found;
    }

    /** 근무표마다의 시간대(차례대로). 시간대가 없는 근무표는 빠진다. */
    public Map<UUID, List<RosterShift>> ofRosters(Collection<UUID> rosterIds) {
        Map<UUID, List<RosterShift>> byRoster = new LinkedHashMap<>();
        if (rosterIds.isEmpty()) {
            return byRoster;
        }
        jdbc.query(
                "SELECT roster_id, rule_id, " + COLUMNS
                        + " FROM shift_types WHERE roster_id IN (:rosters) ORDER BY roster_id, sort_order",
                new MapSqlParameterSource("rosters", Set.copyOf(rosterIds)),
                rs -> {
                    UUID rosterId = rs.getObject("roster_id", UUID.class);
                    byRoster.computeIfAbsent(rosterId, any -> new ArrayList<>())
                            .add(new RosterShift(rosterId, rs.getString("rule_id"), value(rs)));
                });
        return byRoster;
    }

    private static Value value(ResultSet rs) throws SQLException {
        return new Value(
                rs.getObject("id", UUID.class),
                rs.getInt("revision"),
                rs.getString("name"),
                rs.getString("code"),
                rs.getObject("start_time", LocalTime.class),
                rs.getObject("end_time", LocalTime.class),
                rs.getObject("break_minutes", Integer.class),
                rs.getBoolean("night"),
                rs.getString("color"));
    }
}

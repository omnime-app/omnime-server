package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * 근무표 한 개의 열쇠 대응 — 근무 규칙 안의 id(앱·도메인이 쓰는 {@code "open"}·{@code "barista"})와 표끼리 가리키는 UUID. 도메인은
 * 열쇠만 알고, 저장소가 쓸 때 UUID로 바꾸고 JSON(계산 결과)을 읽을 때 열쇠로 되돌린다.
 *
 * <p>쓸 때 모르는 열쇠는 오류다 — 예전처럼 아무 글이나 들어가 고아가 되지 않게. 찾을 때 모르는 열쇠는 "없음"이다.
 */
final class RosterRuleIds {

    private final UUID rosterId;
    private final Map<String, UUID> shifts = new HashMap<>();
    private final Map<String, UUID> positions = new HashMap<>();
    private final Map<UUID, String> shiftKeys = new HashMap<>();
    private final Map<UUID, String> positionKeys = new HashMap<>();

    private RosterRuleIds(UUID rosterId) {
        this.rosterId = rosterId;
    }

    static RosterRuleIds of(NamedParameterJdbcTemplate jdbc, UUID rosterId) {
        return ofAll(jdbc, Set.of(rosterId)).getOrDefault(rosterId, new RosterRuleIds(rosterId));
    }

    static Map<UUID, RosterRuleIds> ofAll(NamedParameterJdbcTemplate jdbc, Collection<UUID> rosterIds) {
        Map<UUID, RosterRuleIds> found = new HashMap<>();
        if (rosterIds.isEmpty()) {
            return found;
        }
        for (UUID rosterId : rosterIds) {
            found.put(rosterId, new RosterRuleIds(rosterId));
        }
        jdbc.query(
                """
                SELECT 'S' AS kind, roster_id, rule_id, id FROM shift_types WHERE roster_id IN (:rosters)
                UNION ALL
                SELECT 'P', roster_id, rule_id, id FROM roster_positions WHERE roster_id IN (:rosters)
                """,
                new MapSqlParameterSource("rosters", Set.copyOf(rosterIds)),
                rs -> {
                    RosterRuleIds ids = found.get(rs.getObject("roster_id", UUID.class));
                    String key = rs.getString("rule_id");
                    UUID id = rs.getObject("id", UUID.class);
                    if (rs.getString("kind").equals("S")) {
                        ids.shifts.put(key, id);
                        ids.shiftKeys.put(id, key);
                    } else {
                        ids.positions.put(key, id);
                        ids.positionKeys.put(id, key);
                    }
                });
        return found;
    }

    /** 이 근무표에 새로 펼친 규칙의 대응. */
    static RosterRuleIds fresh(UUID rosterId, Map<String, UUID> shifts, Map<String, UUID> positions) {
        RosterRuleIds ids = new RosterRuleIds(rosterId);
        shifts.forEach((key, id) -> {
            ids.shifts.put(key, id);
            ids.shiftKeys.put(id, key);
        });
        positions.forEach((key, id) -> {
            ids.positions.put(key, id);
            ids.positionKeys.put(id, key);
        });
        return ids;
    }

    /** @throws IllegalStateException 이 근무표의 근무가 아니다 */
    UUID shift(String key) {
        UUID id = shifts.get(key);
        if (id == null) {
            throw new IllegalStateException("roster " + rosterId + " has no shift " + key);
        }
        return id;
    }

    /** 찾기용 — 모르는 열쇠면 비어 있다(그런 줄은 없다). */
    UUID shiftOrNull(String key) {
        return key == null ? null : shifts.get(key);
    }

    /** 비어 있으면(포지션 없는 칸) 비어 있다. @throws IllegalStateException 이 근무표의 포지션이 아니다 */
    UUID position(String key) {
        if (key == null) {
            return null;
        }
        UUID id = positions.get(key);
        if (id == null) {
            throw new IllegalStateException("roster " + rosterId + " has no position " + key);
        }
        return id;
    }

    /** @throws IllegalStateException 이 근무표의 근무가 아니다 */
    String shiftKey(String id) {
        String key = id == null ? null : shiftKeys.get(UUID.fromString(id));
        if (key == null) {
            throw new IllegalStateException("roster " + rosterId + " has no shift id " + id);
        }
        return key;
    }

    /** @throws IllegalStateException 이 근무표의 포지션이 아니다 */
    String positionKey(String id) {
        if (id == null) {
            return null;
        }
        String key = positionKeys.get(UUID.fromString(id));
        if (key == null) {
            throw new IllegalStateException("roster " + rosterId + " has no position id " + id);
        }
        return key;
    }

    /** 쓸 때 — 열쇠를 JSON에 담을 UUID 글로. */
    String shiftRef(String key) {
        return shift(key).toString();
    }

    String positionRef(String key) {
        UUID id = position(key);
        return id == null ? null : id.toString();
    }
}

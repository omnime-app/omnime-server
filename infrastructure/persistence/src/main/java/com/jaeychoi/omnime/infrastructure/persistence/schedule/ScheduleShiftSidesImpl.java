package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.infrastructure.persistence.shift.ShiftTypeValues;

/**
 * {@link ScheduleShiftSides}. JDBC 문장이라 쓰기 전에 영속성 컨텍스트를 내보낸다 — 근무 줄은 일정 행을 가리키고(외래 키), 성격 확인은 방금 적은 종류를
 * 읽는다.
 */
class ScheduleShiftSidesImpl implements ScheduleShiftSides {

    private final NamedParameterJdbcTemplate jdbc;
    private final ShiftTypeValues values;
    private final ShiftDayLock lock;

    @PersistenceContext
    private EntityManager entityManager;

    ScheduleShiftSidesImpl(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.values = new ShiftTypeValues(jdbc);
        this.lock = new ShiftDayLock(jdbc);
    }

    /** 적힌 근무 줄 하나. */
    private record Stored(
            UUID scheduleId,
            UUID shiftTypeId,
            Integer revision,
            LocalDate date,
            UUID typeCategory,
            UUID typeRoster,
            int currentRevision) {

        boolean personal() {
            return typeRoster == null;
        }
    }

    @Override
    public Map<UUID, Side> shiftSides(Collection<UUID> scheduleIds) {
        Map<UUID, Side> sides = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return sides;
        }
        Set<UUID> ids = Set.copyOf(scheduleIds);
        Map<UUID, Stored> stored = stored(ids);
        Map<UUID, UUID> rosters = new HashMap<>();
        jdbc.query(
                "SELECT schedule_id, roster_id FROM roster_cells WHERE schedule_id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    rosters.put(rs.getObject("schedule_id", UUID.class), rs.getObject("roster_id", UUID.class));
                });
        List<ShiftTypeValues.Ref> refs = stored.values().stream()
                .filter(Stored::personal)
                .map(row -> new ShiftTypeValues.Ref(row.shiftTypeId(), revisionOf(row)))
                .distinct()
                .toList();
        Map<ShiftTypeValues.Ref, ShiftTypeValues.Value> read = values.atAll(refs);
        for (Stored row : stored.values()) {
            if (!row.personal()) {
                continue;
            }
            ShiftTypeValues.Value value = read.get(new ShiftTypeValues.Ref(row.shiftTypeId(), revisionOf(row)));
            sides.put(row.scheduleId(), new Side(personalOf(row, value), null));
        }
        rosters.forEach((scheduleId, rosterId) -> sides.merge(
                scheduleId, new Side(null, rosterId), (personal, roster) -> new Side(personal.personal(), rosterId)));
        return sides;
    }

    /**
     * 앱이 보는 시간대 id — 소속 없는 지운 시간대(복사값만 남았던 근무, 종류째 지운 시간대)는 비어 있다. 옮기기 전에도 시간대를 지우면 id가 비었다.
     */
    private static PersonalShift personalOf(Stored row, ShiftTypeValues.Value value) {
        UUID typeId = row.typeCategory() == null ? null : row.shiftTypeId();
        return new PersonalShift(typeId, value.code(), value.name(), value.color(), value.breakMinutes(), row.date());
    }

    private static int revisionOf(Stored row) {
        return row.revision() == null ? row.currentRevision() : row.revision();
    }

    private Map<UUID, Stored> stored(Collection<UUID> ids) {
        Map<UUID, Stored> stored = new HashMap<>();
        jdbc.query(
                """
                SELECT f.schedule_id, f.shift_type_id, f.shift_type_revision, f.shift_date,
                       st.category_id, st.roster_id, st.revision
                  FROM schedule_shifts f JOIN shift_types st ON st.id = f.shift_type_id
                 WHERE f.schedule_id IN (:ids)
                """,
                new MapSqlParameterSource("ids", ids),
                rs -> {
                    UUID scheduleId = rs.getObject("schedule_id", UUID.class);
                    stored.put(
                            scheduleId,
                            new Stored(
                                    scheduleId,
                                    rs.getObject("shift_type_id", UUID.class),
                                    rs.getObject("shift_type_revision", Integer.class),
                                    rs.getObject("shift_date", LocalDate.class),
                                    rs.getObject("category_id", UUID.class),
                                    rs.getObject("roster_id", UUID.class),
                                    rs.getInt("revision")));
                });
        return stored;
    }

    @Override
    public PersonalShift syncPersonalShift(UUID scheduleId, UUID ownerId, PersonalShift shift) {
        entityManager.flush();
        Stored stored = stored(List.of(scheduleId)).get(scheduleId);
        if (stored != null && !stored.personal()) {
            return null;
        }
        if (shift != null && !inShiftCategory(scheduleId)) {
            shift = null;
        }
        if (shift == null) {
            if (stored != null) {
                jdbc.update(
                        "DELETE FROM schedule_shifts WHERE schedule_id = :id",
                        new MapSqlParameterSource("id", scheduleId));
            }
            return null;
        }
        Planned planned = planned(stored, shift);
        boolean moved = stored == null
                || !stored.shiftTypeId().equals(planned.typeId())
                || !Objects.equals(stored.date(), shift.date());
        if (moved) {
            lock.lockAndRequireFree(List.of(new ShiftDayLock.Day(scheduleId, ownerId, planned.typeId(), shift.date())));
        }
        if (stored == null) {
            insert(scheduleId, planned, shift.date());
        } else if (moved || !Objects.equals(stored.revision(), planned.revision())) {
            jdbc.update(
                    """
                    UPDATE schedule_shifts SET shift_type_id = :type, shift_type_revision = :revision, shift_date = :date
                     WHERE schedule_id = :id
                    """,
                    params(scheduleId, planned, shift.date()));
        }
        return shift;
    }

    @Override
    public void insertPersonalShifts(List<NewShift> shifts) {
        if (shifts.isEmpty()) {
            return;
        }
        entityManager.flush();
        Set<UUID> inShift =
                inShiftCategory(shifts.stream().map(NewShift::scheduleId).toList());
        List<NewShift> kept = shifts.stream()
                .filter(row -> inShift.contains(row.scheduleId()))
                .toList();
        Map<UUID, Planned> planned = new HashMap<>();
        List<ShiftDayLock.Day> days = new ArrayList<>();
        for (NewShift row : kept) {
            Planned plan = planned(null, row.shift());
            planned.put(row.scheduleId(), plan);
            days.add(new ShiftDayLock.Day(
                    row.scheduleId(), row.ownerId(), plan.typeId(), row.shift().date()));
        }
        lock.lockAndRequireFree(days);
        jdbc.batchUpdate(
                """
                INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
                VALUES (:id, :type, :revision, :date)
                """,
                kept.stream()
                        .map(row -> params(
                                row.scheduleId(),
                                planned.get(row.scheduleId()),
                                row.shift().date()))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** 적을 시간대와 revision. */
    private record Planned(UUID typeId, int revision) {}

    private Planned planned(Stored stored, PersonalShift shift) {
        if (shift.typeId() == null) {
            if (stored == null) {
                throw new IllegalStateException("a personal shift without its shift type must already be stored");
            }
            return new Planned(stored.shiftTypeId(), revisionOf(stored));
        }
        if (stored != null && stored.shiftTypeId().equals(shift.typeId())) {
            return new Planned(stored.shiftTypeId(), revisionOf(stored));
        }
        return new Planned(shift.typeId(), revisionMatching(shift));
    }

    /**
     * 복사한 값과 같은 revision — 지금 값이면 지금 revision, 아니면 같은 값의 이력. 시간대를 읽은 뒤 누가 고쳤으면 이력에 있다. 어디에도 없으면 오류다
     * (조용히 다른 값을 가리키지 않는다).
     */
    private int revisionMatching(PersonalShift shift) {
        MapSqlParameterSource params = new MapSqlParameterSource("type", shift.typeId())
                .addValue("code", shift.code())
                .addValue("name", shift.name())
                .addValue("color", shift.color())
                .addValue("breakMinutes", shift.breakMinutes());
        List<Integer> found = jdbc.queryForList(
                """
                SELECT revision FROM (
                    SELECT revision, 0 AS pick FROM shift_types
                     WHERE id = :type AND code = :code AND name = :name
                       AND color IS NOT DISTINCT FROM CAST(:color AS VARCHAR)
                       AND break_minutes IS NOT DISTINCT FROM CAST(:breakMinutes AS INT)
                    UNION ALL
                    SELECT revision, 1 FROM shift_type_history
                     WHERE shift_type_id = :type AND code = :code AND name = :name
                       AND color IS NOT DISTINCT FROM CAST(:color AS VARCHAR)
                       AND break_minutes IS NOT DISTINCT FROM CAST(:breakMinutes AS INT)) x
                 ORDER BY pick, revision DESC LIMIT 1
                """,
                params,
                Integer.class);
        if (found.isEmpty()) {
            throw new IllegalStateException(
                    "shift type " + shift.typeId() + " has no revision with the values the shift copied");
        }
        return found.getFirst();
    }

    private boolean inShiftCategory(UUID scheduleId) {
        return !inShiftCategory(List.of(scheduleId)).isEmpty();
    }

    /**
     * 성격이 근무인 그 주인의 종류에 든 일정. 지움 표시는 보지 않는다 — 지운 일정도 종류는 그대로라, 지운 일정을 저장하는 길이 생겨도 "근무 아님"으로
     * 보고 근무 줄을 지우지 않는다(되살리면 근무가 그대로 돌아와야 한다).
     */
    private Set<UUID> inShiftCategory(Collection<UUID> scheduleIds) {
        return new HashSet<>(jdbc.queryForList(
                """
                SELECT s.id FROM schedules s JOIN schedule_categories c ON c.id = s.category_id
                 WHERE s.id IN (:ids) AND c.type = 'SHIFT' AND c.user_id = s.user_id
                   AND NOT EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = s.id)
                """,
                new MapSqlParameterSource("ids", scheduleIds),
                UUID.class));
    }

    private void insert(UUID scheduleId, Planned planned, LocalDate date) {
        jdbc.update(
                """
                INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)
                VALUES (:id, :type, :revision, :date)
                """,
                params(scheduleId, planned, date));
    }

    private static MapSqlParameterSource params(UUID scheduleId, Planned planned, LocalDate date) {
        return new MapSqlParameterSource("id", scheduleId)
                .addValue("type", planned.typeId())
                .addValue("revision", planned.revision())
                .addValue("date", date);
    }
}

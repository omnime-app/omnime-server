package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 시험의 개인 근무 바탕 — 그 사람의 근무 종류(성격 SHIFT)와 시간대. 재설계 PR-C부터 개인 근무 줄은 근무 종류의 일정에만 놓이고(설계 7절), 근무의 값은
 * 시간대의 그 revision 값이라 복사한 값과 시간대 값이 같아야 한다.
 */
final class PersonalShiftTypes {

    private PersonalShiftTypes() {}

    static UUID shiftCategory(JdbcTemplate jdbc, UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " SELECT ?, ?, ?, '#637387', COALESCE(MAX(sort_order) + 1, 0), 'SHIFT' FROM schedule_categories"
                        + " WHERE user_id = ?",
                id,
                owner,
                "근무" + id.toString().substring(0, 8),
                owner);
        return id;
    }

    static UUID shiftType(
            JdbcTemplate jdbc,
            UUID category,
            String name,
            String code,
            String start,
            String end,
            int breakMinutes,
            String color,
            int order) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shift_types (id, category_id, name, code, start_time, end_time, break_minutes, revision,"
                        + " night, color, sort_order) VALUES (?, ?, ?, ?, ?::time, ?::time, ?, 1, false, ?, ?)",
                id,
                category,
                name,
                code,
                start,
                end,
                breakMinutes,
                color,
                order);
        return id;
    }
}

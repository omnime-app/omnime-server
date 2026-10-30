package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.LeftReason;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;

/** 근무표 표들의 행 읽기. 두 어댑터가 같은 시각 읽기를 쓴다. */
final class RosterRows {

    private RosterRows() {}

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static RosterMember member(ResultSet rs) throws SQLException {
        String[] positions = (String[]) rs.getArray("position_ids").getArray();
        return new RosterMember(
                rs.getObject("user_id", UUID.class),
                List.of(positions),
                rs.getObject("weekly_max_days", Integer.class),
                MemberJoin.valueOf(rs.getString("joined")),
                instant(rs, "left_at"),
                rs.getString("left_reason") == null ? null : LeftReason.valueOf(rs.getString("left_reason")));
    }

    static DayDemand dayDemand(ResultSet rs) throws SQLException {
        return new DayDemand(
                rs.getObject("work_date", LocalDate.class),
                rs.getString("shift_id"),
                rs.getString("position_id"),
                rs.getInt("count"));
    }

    static RosterAssignment assignment(ResultSet rs) throws SQLException {
        return new RosterAssignment(
                rs.getObject("user_id", UUID.class),
                rs.getObject("work_date", LocalDate.class),
                rs.getString("shift_id"),
                rs.getString("position_id"),
                AssignmentOrigin.valueOf(rs.getString("origin")),
                rs.getBoolean("waived"),
                rs.getBoolean("forced"));
    }

    /** 포지션 id는 영문·숫자·{@code -}·{@code _}뿐이라(근무 규칙이 검사한다) 따옴표 없이 배열 글로 적는다. */
    static String textArray(List<String> values) {
        return "{" + String.join(",", values) + "}";
    }
}

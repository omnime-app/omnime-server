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

/**
 * 근무표 표들의 행 읽기. 두 어댑터가 같은 시각 읽기를 쓴다.
 *
 * <p>근무·포지션은 UUID로 서로 가리키지만 도메인은 근무 규칙 안의 열쇠({@code "open"})를 쓴다 — 칸을 읽는 조회문은 시간대·포지션을
 * 이어 붙여 열쇠를 {@code shift_key}·{@code position_key}로 내놓는다({@link #CELL_KEYS}).
 *
 * <p>사람은 근무 멤버 번호({@code member_id})다. 회원 번호는 곁 표 {@code roster_member_accounts}에, 임시 멤버 이름은 곁 표
 * {@code roster_member_guests}에 있다 — 근무표의 멤버 줄을 읽는 조회문은 둘을 별칭 {@code ma}·{@code mg}로 이어 붙여 {@code account_id}·
 * {@code guest_name}으로 내놓는다({@link #MEMBER_KIND_JOIN}). 회원에게만 하는 일(모임 카드·이웃 근무표·내 근무표)은 회원 줄만 잇는다
 * ({@link #MEMBER_ACCOUNT_JOIN}).
 */
final class RosterRows {

    /** 칸 줄(별칭 {@code %1$s})에 이어 붙여 근무·포지션 열쇠를 꺼낸다. 칸에는 시간대가 늘 있고 포지션은 없을 수 있다. */
    static final String CELL_KEYS_JOIN = " JOIN shift_types sk ON sk.id = %1$s.shift_type_id"
            + " LEFT JOIN roster_positions pk ON pk.id = %1$s.position_id";

    static final String CELL_KEYS = "sk.rule_id AS shift_key, pk.rule_id AS position_key";

    /** 멤버 줄(별칭 m)에 할 수 있는 포지션 열쇠를 차례대로 붙인다. */
    static final String MEMBER_POSITION_KEYS = "ARRAY(SELECT p.rule_id FROM roster_member_positions mp"
            + " JOIN roster_positions p ON p.id = mp.position_id"
            + " WHERE mp.roster_id = m.roster_id AND mp.member_id = m.member_id ORDER BY mp.sort_order) AS position_keys";

    /** 멤버 줄(별칭 m)에 회원 줄(별칭 ma)을 붙인다 — 회원 멤버만 남는다. */
    static final String MEMBER_ACCOUNT_JOIN =
            " JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id";

    /** 멤버 줄(별칭 m)에 회원 줄(별칭 ma)과 임시 멤버 줄(별칭 mg)을 붙인다 — 둘 중 정확히 하나가 있다(점검 roster_member_has_one_kind). */
    static final String MEMBER_KIND_JOIN =
            " LEFT JOIN roster_member_accounts ma ON ma.roster_id = m.roster_id AND ma.member_id = m.member_id"
                    + " LEFT JOIN roster_member_guests mg ON mg.roster_id = m.roster_id AND mg.member_id = m.member_id";

    /** 칸 줄(별칭 {@code %1$s})에 그 칸 주인의 회원 줄(별칭 ca)을 붙인다 — 칸을 지금처럼 회원 번호 차례로 읽는다. */
    static final String CELL_ACCOUNT_JOIN = " LEFT JOIN roster_member_accounts ca"
            + " ON ca.roster_id = %1$s.roster_id AND ca.member_id = %1$s.member_id";

    private RosterRows() {}

    static String cellKeysJoin(String alias) {
        return CELL_KEYS_JOIN.formatted(alias);
    }

    static String cellAccountJoin(String alias) {
        return CELL_ACCOUNT_JOIN.formatted(alias);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    /**
     * 근무표 멤버 줄의 빠진 까닭(별칭 {@code m} = roster_members, {@code ma} = roster_member_accounts, {@code r} = rosters). 줄에는 빠진 때({@code removed_at})만 있고 까닭은 모임 멤버
     * 줄에서 읽는다(재설계 PR-D): 빠진 때보다 앞서 들어와 지금 남은 모임 멤버 줄이 있으면 모임장이 뺀 것(REMOVED), 없으면 모임을 떠난 것
     * (TEAM_LEFT — 떠난 뒤 다시 들어와도 그 근무표에는 "탈퇴한 멤버"로 남는다, 지금과 같다). 임시 멤버(회원 줄 없음)는 모임 멤버가 아니라
     * 모임을 떠날 일이 없다 — 빠진 줄이면 늘 모임장이 뺀 것이다.
     */
    static final String MEMBER_LEFT_REASON =
            """
            CASE WHEN m.removed_at IS NULL THEN NULL
                 WHEN ma.user_id IS NULL THEN 'REMOVED'
                 WHEN EXISTS (SELECT 1 FROM team_members tm
                               WHERE tm.team_id = r.team_id AND tm.user_id = ma.user_id AND tm.left_at IS NULL
                                 AND tm.joined_at <= m.removed_at) THEN 'REMOVED'
                 ELSE 'TEAM_LEFT' END AS left_reason
            """;

    static RosterMember member(ResultSet rs) throws SQLException {
        String[] positions = (String[]) rs.getArray("position_keys").getArray();
        return new RosterMember(
                rs.getObject("member_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("guest_name"),
                List.of(positions),
                rs.getObject("weekly_max_days", Integer.class),
                MemberJoin.valueOf(rs.getString("joined")),
                instant(rs, "removed_at"),
                rs.getString("left_reason") == null ? null : LeftReason.valueOf(rs.getString("left_reason")));
    }

    static DayDemand dayDemand(ResultSet rs) throws SQLException {
        return new DayDemand(
                rs.getObject("work_date", LocalDate.class),
                rs.getString("shift_key"),
                rs.getString("position_key"),
                rs.getInt("count"));
    }

    static RosterAssignment assignment(ResultSet rs) throws SQLException {
        return new RosterAssignment(
                rs.getObject("member_id", UUID.class),
                rs.getObject("work_date", LocalDate.class),
                rs.getString("shift_key"),
                rs.getString("position_key"),
                AssignmentOrigin.valueOf(rs.getString("origin")),
                rs.getBoolean("waived"),
                rs.getBoolean("forced"));
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.decide.Operators;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영 채널의 사용자 → 관리자 계정. 운영 쓰기(OPERATOR·OWNER)이고 정지되지 않았을 때만 버튼을 누를 수 있다. 보이는 이름은 이메일의 앞부분이다
 * — 관리자 표에 이름 칸이 없고, 운영 채널은 바깥 서비스라 주소 전체를 싣지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcOperators implements Operators {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<Operator> findByChannelUser(String channelUserRef) {
        return jdbc
                .query(
                        """
                        SELECT a.id, a.email, a.role, a.status
                          FROM ops_operators o JOIN admins a ON a.id = o.admin_id
                         WHERE o.channel_user_ref = :ref
                        """,
                        new MapSqlParameterSource("ref", channelUserRef),
                        (rs, i) -> new Operator(
                                rs.getObject("id", UUID.class),
                                localPart(rs.getString("email")),
                                ("OPERATOR".equals(rs.getString("role")) || "OWNER".equals(rs.getString("role")))
                                        && "ACTIVE".equals(rs.getString("status"))))
                .stream()
                .findFirst();
    }

    private static String localPart(String email) {
        int at = email.indexOf('@');
        return at > 0 ? email.substring(0, at) : email;
    }
}

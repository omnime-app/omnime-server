package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 보관 기간이 끝난 탈퇴 계정의 행을 지운다. 일정·해석·자산·연동과, 연동에 매달린 받은 메시지·해석 잡은
 * 모두 사용자 행에 {@code ON DELETE CASCADE}로 이어져 있어 한 문장으로 함께 사라진다.
 *
 * <p>조건에 탈퇴 시각을 다시 건다. 그사이 복구된 계정은 {@code deleted_at}이 비어 0행이 된다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcWithdrawnUserPurger implements WithdrawnUserPurger {

    private final JdbcTemplate jdbc;

    @Override
    public boolean purge(UUID userId, Instant withdrawnBefore) {
        return jdbc.update(
                        "DELETE FROM users WHERE id = ? AND deleted_at < ?",
                        userId,
                        withdrawnBefore.atOffset(ZoneOffset.UTC))
                > 0;
    }
}

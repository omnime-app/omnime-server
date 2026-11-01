package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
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
 *
 * <p>근무 시간대({@code shift_types})는 종류에 매달린 줄이면 종류와 함께 사라진다. 사용자가 전에 종류를 지워 떼어 둔 시간대(지움 표시,
 * 소속 없음 — 그 사람의 지난 근무만 가리킨다)는 사용자 행에 매달려 있지 않아, 지우기 전에 고르고 지운 뒤에 지운다 — 가리키던 근무가
 * 함께 지워져 아무도 가리키지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcWithdrawnUserPurger implements WithdrawnUserPurger {

    private final JdbcTemplate jdbc;

    @Override
    public boolean purge(UUID userId, Instant withdrawnBefore) {
        List<UUID> detached = jdbc.queryForList(
                """
                SELECT DISTINCT t.id FROM schedules s JOIN shift_types t ON t.id = s.shift_type_id
                 WHERE s.user_id = ? AND t.category_id IS NULL AND t.roster_id IS NULL
                """,
                UUID.class,
                userId);
        boolean purged = jdbc.update(
                        "DELETE FROM users WHERE id = ? AND deleted_at < ?",
                        userId,
                        withdrawnBefore.atOffset(ZoneOffset.UTC))
                > 0;
        if (purged && !detached.isEmpty()) {
            jdbc.update(
                    "DELETE FROM shift_types t WHERE t.id = ANY (?) AND t.category_id IS NULL AND t.roster_id IS NULL"
                            + " AND NOT EXISTS (SELECT 1 FROM schedules s WHERE s.shift_type_id = t.id)",
                    (Object) detached.toArray(UUID[]::new));
        }
        return purged;
    }
}

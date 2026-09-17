package com.jaeychoi.omnime.infrastructure.persistence.analytics;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.analytics.UserActivityRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 조건부 INSERT 한 문장. 이미 있으면 기본키 충돌을 {@code ON CONFLICT DO NOTHING}이 접는다.
 *
 * <p>사용자 행이 있을 때만 쓴다. 탈퇴 후 영구 삭제된 사용자의 토큰이 아직 살아 있으면 외래키 위반이
 * 나는데, 그것은 기록할 활성이 없다는 뜻이지 장애가 아니다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcUserActivityRepository implements UserActivityRepository {

    private final JdbcTemplate jdbc;

    /** 활성 기록이 실패했다고 사용자의 요청을 실패시키지 않는다. 경고만 남기고 다음 요청이 다시 시도한다. */
    @Override
    public boolean recordDay(UUID userId, LocalDate day) {
        try {
            jdbc.update(
                    """
                    INSERT INTO user_daily_activity (user_id, day)
                    SELECT ?, ? WHERE EXISTS (SELECT 1 FROM users WHERE id = ?)
                    ON CONFLICT DO NOTHING
                    """,
                    userId,
                    Date.valueOf(day),
                    userId);
            return true;
        } catch (DataAccessException e) {
            log.warn("Failed to record daily user activity", e);
            return false;
        }
    }
}

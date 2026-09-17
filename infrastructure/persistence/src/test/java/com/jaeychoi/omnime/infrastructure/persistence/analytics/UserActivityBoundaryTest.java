package com.jaeychoi.omnime.infrastructure.persistence.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.analytics.UserActivityRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 하루 한 행이 <b>기본키 위에서</b> 지켜지는지. 인스턴스가 여럿이면 같은 날 같은 사용자를 여러 번 쓰는
 * 것이 정상 경로라, 그것이 예외가 아니라 조용한 무시로 끝나야 요청이 깨지지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class UserActivityBoundaryTest {

    private static final LocalDate DAY = LocalDate.parse("2026-09-17");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    private UserActivityRepository activity;

    @BeforeEach
    void setUp() {
        activity = new JdbcUserActivityRepository(jdbc);
    }

    @Test
    @DisplayName("같은 날 여러 번 적어도 한 행이다")
    void foldsRepeatedWritesForTheSameDay() {
        UUID userId = insertUser();

        assertThat(activity.recordDay(userId, DAY)).isTrue();
        assertThat(activity.recordDay(userId, DAY)).isTrue();
        activity.recordDay(userId, DAY.plusDays(1));

        assertThat(rowsOf(userId)).isEqualTo(2);
    }

    @Test
    @DisplayName("없는 사용자는 외래키 위반 없이 건너뛴다")
    void skipsUsersThatNoLongerExist() {
        UUID ghost = UUID.randomUUID();

        assertThat(activity.recordDay(ghost, DAY)).isTrue();

        assertThat(rowsOf(ghost)).isZero();
    }

    private int rowsOf(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM user_daily_activity WHERE user_id = ?", Integer.class, userId);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "활성-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}

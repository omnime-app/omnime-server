package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 체크를 켜고 끄는 길은 <b>제목이 잠긴 표에 거는 조건부 UPDATE</b>다. 도메인 시험은 가짜 저장소로
 * 돌아 이 자리를 지나지 않는다 — 잠긴 칸이 있는 표에 벌크 UPDATE가 실제로 먹는지는 진짜 DB에서만
 * 확인된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleStepDoneBoundaryTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleStepJpaRepository repository;

    @Autowired
    private ScheduleStepCheckJpaRepository checks;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    /**
     * <b>도메인이 부르는 그 길로 건다.</b> 리포지터리를 직접 부르면 어댑터가 타입을 맞춰 주는 자리를
     * 건너뛰어, 정작 운영에서 나던 실패를 시험이 보지 못한다.
     */
    private ScheduleSteps steps() {
        return new JpaScheduleSteps(
                repository,
                checks,
                new TransactionTemplate(transactions),
                new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(jdbc));
    }

    @Test
    void checksAStepOff() {
        UUID scheduleId = aSchedule();
        UUID stepId = saveStep(scheduleId, "자료 모으기");

        int changed = steps().setDone(scheduleId, stepId, Instant.parse("2026-09-22T06:00:00Z"));

        assertThat(changed).isEqualTo(1);
        assertThat(doneAtOf(stepId)).isNotNull();
    }

    @Test
    void undoesACheck() {
        UUID scheduleId = aSchedule();
        UUID stepId = saveStep(scheduleId, "자료 모으기");
        steps().setDone(scheduleId, stepId, Instant.parse("2026-09-22T06:00:00Z"));

        steps().setDone(scheduleId, stepId, null);

        assertThat(doneAtOf(stepId)).isNull();
    }

    /** 체크는 제목을 건드리지 않는다. 잠긴 칸이 벌크 UPDATE에 휩쓸리면 읽을 수 없게 된다. */
    @Test
    void leavesTheSealedTitleAlone() {
        UUID scheduleId = aSchedule();
        UUID stepId = saveStep(scheduleId, "자료 모으기");

        steps().setDone(scheduleId, stepId, Instant.parse("2026-09-22T06:00:00Z"));

        assertThat(repository.findAllByScheduleIdOrderBySortOrderAsc(scheduleId))
                .singleElement()
                .satisfies(entity -> assertThat(entity.toDomain(null).title()).isEqualTo("자료 모으기"));
    }

    /** 남의 일정 단계는 번호를 알아도 건드리지 못한다. 0을 돌려주면 부르는 쪽이 404로 읽는다. */
    @Test
    void refusesAStepThatBelongsToAnotherSchedule() {
        UUID mine = aSchedule();
        UUID stepId = saveStep(mine, "자료 모으기");

        assertThat(steps().setDone(aSchedule(), stepId, Instant.now())).isZero();
    }

    private UUID saveStep(UUID scheduleId, String title) {
        UUID stepId = UUID.randomUUID();
        repository.saveAndFlush(ScheduleStepEntity.from(scheduleId, new ScheduleStep(stepId, title, 0, null)));
        return stepId;
    }

    private Instant doneAtOf(UUID stepId) {
        // 체크는 단계 체크 표 한 곳이다(재설계 PR-E) — 반복 없는 일정은 시작 날 한 줄.
        return jdbc
                .queryForList("SELECT done_at FROM schedule_step_checks WHERE step_id = ?", Instant.class, stepId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    private UUID aSchedule() {
        UUID userId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone)
                VALUES (?, ?, '\\x01'::bytea, NOW(), 'Asia/Seoul')
                """,
                scheduleId,
                userId);
        return scheduleId;
    }
}

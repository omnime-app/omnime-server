package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * <b>컬럼에 실제로 무엇이 적히는지</b>가 확인하려는 것이라 실제 Postgres에 건다. 목으로는 "잠갔다"를
 * 증명할 수 없다 — 증명할 것이 바이트이기 때문이다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleStepTitleEncryptionTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleStepJpaRepository steps;

    @Autowired
    private JdbcTemplate jdbc;

    /** 잠근 칸에 평문이 남아 있으면 잠근 뜻이 없다. */
    @Test
    void theSealedColumnDoesNotHoldThePlainTitle() {
        UUID scheduleId = save("산부인과 예약하기");

        byte[] sealed = jdbc.queryForObject(
                "SELECT title_enc FROM schedule_steps WHERE schedule_id = ?", byte[].class, scheduleId);

        assertThat(sealed).isNotNull();
        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("산부인과");
    }

    @Test
    void readsBackWhatWasWritten() {
        UUID scheduleId = save("초안 쓰기");

        assertThat(titlesOf(scheduleId)).containsExactly("초안 쓰기");
    }

    /**
     * 열쇠 번호가 <b>두 번째 바이트</b>에 있다. 열쇠를 갈 때 "옛 열쇠로 잠긴 것이 몇 건 남았나"를
     * <b>복호화 없이</b> 세는 자리가 이것이고, 그 셈이 되지 않으면 옛 열쇠를 영영 지울 수 없다.
     */
    @Test
    void theKeyVersionIsCountableFromSqlAlone() {
        UUID scheduleId = save("무엇");

        Integer version = jdbc.queryForObject(
                "SELECT get_byte(title_enc, 1) FROM schedule_steps WHERE schedule_id = ?", Integer.class, scheduleId);

        assertThat(version).isEqualTo(1);
    }

    /** 같은 글도 잠글 때마다 달라야 한다. 같으면 되풀이되는 제목이 빈도만으로 드러난다. */
    @Test
    void theSameTitleLooksDifferentInTwoRows() {
        UUID first = save("회의");
        UUID second = save("회의");

        byte[] a = sealedOf(first);
        byte[] b = sealedOf(second);

        assertThat(a).isNotEqualTo(b);
    }

    /**
     * 백필이 닿기 전의 옛 행이다. <b>평문으로 떨어져 읽혀야 이 배포를 되돌릴 수 있다</b> —
     * 잠근 칸만 읽으면 옮기는 도중에 제목이 사라진 것처럼 보인다.
     */
    @Test
    void anOldRowWithoutTheSealedColumnStillReads() {
        UUID scheduleId = aSchedule();
        jdbc.update(
                "INSERT INTO schedule_steps (id, schedule_id, title, sort_order) VALUES (?, ?, ?, 0)",
                UUID.randomUUID(),
                scheduleId,
                "옛 행의 제목");

        assertThat(titlesOf(scheduleId)).containsExactly("옛 행의 제목");
    }

    /** 평문 칸을 지워도 되는지 판단하는 값이다. 0이 되기 전에 지우면 그 행의 제목이 사라진다. */
    @Test
    void countsWhatIsStillInPlainText() {
        long before = steps.countByTitleEncIsNull();
        jdbc.update(
                "INSERT INTO schedule_steps (id, schedule_id, title, sort_order) VALUES (?, ?, ?, 0)",
                UUID.randomUUID(),
                aSchedule(),
                "아직 안 잠긴 것");

        assertThat(steps.countByTitleEncIsNull()).isEqualTo(before + 1);
    }

    /** 옮기는 동안 평문도 함께 쓴다. 되돌릴 자리가 그것이다. */
    @Test
    void stillWritesThePlainColumnWhileMoving() {
        UUID scheduleId = save("둘 다 쓴다");

        String plain =
                jdbc.queryForObject("SELECT title FROM schedule_steps WHERE schedule_id = ?", String.class, scheduleId);

        assertThat(plain).isEqualTo("둘 다 쓴다");
    }

    private UUID save(String title) {
        UUID scheduleId = aSchedule();
        steps.saveAndFlush(ScheduleStepEntity.from(scheduleId, new ScheduleStep(UUID.randomUUID(), title, 0, null)));
        return scheduleId;
    }

    /** 하위 작업은 일정에, 일정은 사람에 매여 있다. 이 시험이 보는 것은 제목 한 칸이지만 부모는 있어야 한다. */
    private UUID aSchedule() {
        UUID userId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title, start_at, timezone, status)
                VALUES (?, ?, '부모 일정', NOW(), 'Asia/Seoul', 'CONFIRMED')
                """,
                scheduleId,
                userId);
        return scheduleId;
    }

    private byte[] sealedOf(UUID scheduleId) {
        return jdbc.queryForObject(
                "SELECT title_enc FROM schedule_steps WHERE schedule_id = ?", byte[].class, scheduleId);
    }

    private List<String> titlesOf(UUID scheduleId) {
        return steps.findAllByScheduleIdOrderBySortOrderAsc(scheduleId).stream()
                .map(entity -> entity.toDomain().title())
                .toList();
    }
}

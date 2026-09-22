package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 일정의 자유 입력 글이 <b>DB에 잠긴 채로</b> 들어가고, 그러고도 검색이 살아 있는지 본다. 목으로는
 * 어느 쪽도 증명할 수 없다 — 앞은 증명할 것이 바이트이고, 뒤는 커서와 덩어리 훑기가 실제 SQL 위에서만
 * 맞물리기 때문이다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class ScheduleTextEncryptionTest {

    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2020-01-01T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository schedules;

    @Autowired
    private ScheduleReminderJpaRepository reminders;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    /** <b>어댑터를 실제로 조립한다.</b> 덩어리 훑기와 커서가 맞물리는 곳이 여기라, 우회하면 아무것도 증명되지 않는다. */
    private ScheduleRepository adapter;

    private UUID userId;

    @BeforeEach
    void createUser() {
        adapter = new JpaScheduleRepository(schedules, reminders, new TransactionTemplate(transactionManager));
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "t" + userId);
    }

    /** 잠근 칸에 평문이 남아 있으면 잠근 뜻이 없다. 셋을 다 본다. */
    @Test
    void theSealedColumnsDoNotHoldThePlainText() {
        UUID id = insertPlain("산부인과 진료", "3층 접수처", "보험증 챙기기");

        assertThat(sealedTextOf(id, "title_enc")).doesNotContain("산부인과");
        assertThat(sealedTextOf(id, "location_enc")).doesNotContain("접수처");
        assertThat(sealedTextOf(id, "description_enc")).doesNotContain("보험증");
    }

    /**
     * 열쇠 번호가 <b>두 번째 바이트</b>에 있다. 열쇠를 갈 때 "옛 열쇠로 잠긴 것이 몇 건 남았나"를
     * 복호화 없이 세는 자리이고, 그 셈이 되지 않으면 옛 열쇠를 영영 지울 수 없다.
     */
    @Test
    void theKeyVersionIsCountableFromSqlAlone() {
        insertPlain("무엇", null, null);

        Integer version = jdbc.queryForObject(
                "SELECT get_byte(title_enc, 1) FROM schedules WHERE user_id = ?", Integer.class, userId);

        assertThat(version).isEqualTo(1);
    }

    /** 같은 제목 둘이 같은 암호문이면 되풀이되는 제목이 빈도만으로 드러난다. */
    @Test
    void theSameTitleLooksDifferentInTwoRows() {
        UUID first = insertPlain("회의", null, null);
        UUID second = insertPlain("회의", null, null);

        assertThat(sealedOf(first, "title_enc")).isNotEqualTo(sealedOf(second, "title_enc"));
    }

    /** 잠긴 뒤에도 검색이 그대로여야 한다 — 부분 일치, 대소문자 무시, 세 칸 모두. */
    @Test
    void searchStillMatchesTitleLocationAndDescriptionIgnoringCase() {
        insertPlain("Team Meeting", null, null);
        insertPlain("점심", "Gangnam Station", null);
        insertPlain("정리", null, "Send the REPORT");
        insertPlain("걸리지 않는 것", null, null);

        assertThat(titlesMatching("team")).containsExactly("Team Meeting");
        assertThat(titlesMatching("gangnam")).containsExactly("점심");
        assertThat(titlesMatching("report")).containsExactly("정리");
    }

    /**
     * <b>덩어리 훑기의 요점이다.</b> 걸리는 것이 아주 뒤에 하나만 있어도 찾아야 한다 — 한 덩어리(200)를
     * 넘겨 읽어야 닿는 자리에 두고 확인한다. 못 찾으면 커서를 이어 옮기지 못한 것이다.
     */
    @Test
    void findsAMatchThatLiesBeyondTheFirstChunk() {
        for (int i = 0; i < 250; i++) {
            insertPlain("걸리지 않는 일정 " + i, null, null);
        }
        insertPlain("아주 뒤에 있는 치과", null, null);

        assertThat(titlesMatching("치과")).containsExactly("아주 뒤에 있는 치과");
    }

    /** 페이지를 끝까지 걸어도 겹치거나 빠지는 것이 없어야 한다. 거르는 일이 앱으로 내려온 뒤의 유일한 보증이다. */
    @Test
    void pagingThroughAFilteredSearchLosesNothingAndRepeatsNothing() {
        for (int i = 0; i < 40; i++) {
            insertPlain(i % 2 == 0 ? "치과 " + i : "다른 일정 " + i, null, null);
        }

        List<String> walked = walkAllPages("치과", 3);

        assertThat(walked).hasSize(20).doesNotHaveDuplicates();
    }

    /** <b>어댑터를 탄다.</b> 덩어리 훑기와 커서가 맞물리는 곳이 거기라, 우회하면 아무것도 증명되지 않는다. */
    private List<String> titlesMatching(String needle) {
        return adapter
                .search(userId, new ScheduleSearchCriteria(needle, null, SchedulePeriod.ALL), ANCHOR, 500)
                .content()
                .stream()
                .map(Schedule::title)
                .toList();
    }

    /** 커서를 따라 끝까지 걷는다. 겹치거나 빠지는 것이 없어야 한다. */
    private List<String> walkAllPages(String needle, int pageSize) {
        ScheduleSearchCriteria criteria = new ScheduleSearchCriteria(needle, null, SchedulePeriod.ALL);
        List<String> walked = new ArrayList<>();
        CursorPage<Schedule> page = adapter.search(userId, criteria, ANCHOR, pageSize);
        while (true) {
            page.content().forEach(schedule -> walked.add(schedule.title()));
            if (!page.hasNext()) {
                return walked;
            }
            page = adapter.searchAfterCursor(userId, criteria, ScheduleCursor.decode(page.nextCursor()), pageSize);
        }
    }

    /**
     * <b>어댑터로 저장한다.</b> 평문 칸이 없어진 뒤로는 그것이 유일한 길이고, 확인하려는 것도
     * "저장 경로가 잠그는가"다.
     */
    private UUID insertPlain(String title, String location, String description) {
        Schedule saved = adapter.save(Schedule.create(
                userId,
                new com.jaeychoi.omnime.domain.schedule.model.NewSchedule(
                        title,
                        description,
                        OffsetDateTime.parse("2026-02-09T09:00:00+09:00"),
                        OffsetDateTime.parse("2026-02-09T10:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        location,
                        null,
                        null,
                        java.util.List.of(),
                        com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE,
                        null,
                        null,
                        java.util.List.of())));
        return saved.id();
    }

    private byte[] sealedOf(UUID id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM schedules WHERE id = ?", byte[].class, id);
    }

    private String sealedTextOf(UUID id, String column) {
        byte[] sealed = sealedOf(id, column);
        assertThat(sealed).as(column + " 가 비어 있다").isNotNull();
        return new String(sealed, StandardCharsets.UTF_8);
    }
}

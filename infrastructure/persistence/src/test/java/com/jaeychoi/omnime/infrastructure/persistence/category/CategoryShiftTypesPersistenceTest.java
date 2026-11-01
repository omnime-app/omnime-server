package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.category.shift.CategoryShiftType;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.shift.ShiftTypeValues;

/**
 * 근무 시간대 표({@code shift_types}의 개인 근무 줄, 재설계 4-1) — 목록 통째 저장의 고치기·넣기·지움 표시·되살리기·차례, 값이 바뀐 줄만
 * 이력과 revision, 약칭 맞바꾸기, 종류 지우기(지움 표시하고 떼기)와 탈퇴 파기(함께 지워짐), 값 읽기 함수.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class CategoryShiftTypesPersistenceTest {

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ScheduleCategoryJpaRepository categoryJpa;

    private JdbcCategoryShiftTypes shiftTypes;
    private UUID owner;
    private UUID category;

    @BeforeEach
    void setUp() {
        shiftTypes = new JdbcCategoryShiftTypes(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager));
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", owner, "사람-" + owner);
        category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '근무', '#637387', 0, 'SHIFT')",
                category,
                owner);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    private static CategoryShiftType type(UUID id, String name, String code, int start, int end) {
        return CategoryShiftType.of(id, name, code, LocalTime.of(start, 0), LocalTime.of(end, 0), 30, null, "#2563EB");
    }

    @Test
    void replacesTheWholeListInItsOrder() {
        List<CategoryShiftType> first =
                shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15), type(null, "나이트", "N", 23, 7)));
        assertThat(first).extracting(CategoryShiftType::code).containsExactly("D", "N");
        assertThat(first.get(1).night()).isTrue();
        assertThat(first.get(1).end()).isEqualTo(LocalTime.of(7, 0));

        List<CategoryShiftType> second = shiftTypes.replace(
                category, List.of(type(first.get(1).id(), "나이트", "N", 22, 6), type(null, "이브닝", "E", 15, 23)));

        assertThat(second).extracting(CategoryShiftType::code).containsExactly("N", "E");
        assertThat(second.get(0).id()).isEqualTo(first.get(1).id());
        assertThat(second.get(0).start()).isEqualTo(LocalTime.of(22, 0));
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_at IS NOT NULL FROM shift_types WHERE id = ?",
                        Boolean.class,
                        first.get(0).id()))
                .as("빠진 것은 지움 표시만 한다")
                .isTrue();
        assertThat(shiftTypes.findByCategoryIds(List.of(category, UUID.randomUUID())))
                .isEqualTo(Map.of(category, second));
    }

    @Test
    void swapsCodesBetweenTwoShiftTypesInOneSave() {
        List<CategoryShiftType> first =
                shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15), type(null, "나이트", "N", 23, 7)));

        List<CategoryShiftType> swapped = shiftTypes.replace(
                category,
                List.of(
                        type(first.get(0).id(), "데이", "N", 7, 15),
                        type(first.get(1).id(), "나이트", "D", 23, 7)));

        assertThat(swapped).extracting(CategoryShiftType::code).containsExactly("N", "D");
        assertThat(revision(first.get(0).id())).isEqualTo(2);
        assertThat(jdbc.queryForList(
                        "SELECT code FROM shift_type_history WHERE shift_type_id = ? ORDER BY revision",
                        String.class,
                        first.get(0).id()))
                .containsExactly("D");
    }

    @Test
    void keepsOnlyTheValueBeforeEachChangeAndBumpsTheRevision() {
        UUID day = shiftTypes
                .replace(category, List.of(type(null, "데이", "D", 7, 15)))
                .get(0)
                .id();

        shiftTypes.replace(category, List.of(type(day, "데이", "D", 8, 16)));
        shiftTypes.replace(category, List.of(type(day, "주간", "D", 8, 16)));

        assertThat(revision(day)).isEqualTo(3);
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT revision, name, start_time, valid_from <= valid_to AS ordered FROM shift_type_history"
                        + " WHERE shift_type_id = ? ORDER BY revision",
                day);
        assertThat(history).extracting(row -> row.get("revision")).containsExactly(1, 2);
        assertThat(history).extracting(row -> row.get("name")).containsExactly("데이", "데이");
        assertThat(history).extracting(row -> row.get("start_time").toString()).containsExactly("07:00:00", "08:00:00");
        assertThat(history).extracting(row -> row.get("ordered")).containsOnly(true);
        assertThat(jdbc.queryForObject(
                        "SELECT h2.valid_from = h1.valid_to FROM shift_type_history h1 JOIN shift_type_history h2"
                                + " ON h2.shift_type_id = h1.shift_type_id AND h2.revision = 2 WHERE h1.shift_type_id = ?"
                                + " AND h1.revision = 1",
                        Boolean.class,
                        day))
                .as("이력은 끊김 없이 이어진다")
                .isTrue();

        ShiftTypeValues values = new ShiftTypeValues(new NamedParameterJdbcTemplate(jdbc));
        assertThat(values.at(day, 3).name()).isEqualTo("주간");
        assertThat(values.at(day, 2).start()).isEqualTo(LocalTime.of(8, 0));
        assertThat(values.at(day, 1).start()).isEqualTo(LocalTime.of(7, 0));
        assertThatThrownBy(() -> values.at(day, 4))
                .as("지금에도 이력에도 없는 revision은 조용히 비우지 않고 드러낸다")
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reorderingAloneKeepsTheRevision() {
        List<CategoryShiftType> first =
                shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15), type(null, "나이트", "N", 23, 7)));

        List<CategoryShiftType> reordered = shiftTypes.replace(category, List.of(first.get(1), first.get(0)));

        assertThat(reordered).extracting(CategoryShiftType::code).containsExactly("N", "D");
        assertThat(revision(first.get(0).id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_type_history", Integer.class))
                .isZero();
    }

    @Test
    void aRemovedShiftTypeComesBackWithTheSameIdAndItsCodeIsFreeMeanwhile() {
        UUID day = shiftTypes
                .replace(category, List.of(type(null, "데이", "D", 7, 15)))
                .get(0)
                .id();
        shiftTypes.replace(category, List.of());

        UUID other = shiftTypes
                .replace(category, List.of(type(null, "다른 데이", "D", 9, 17)))
                .get(0)
                .id();
        assertThat(other).as("지운 D가 새 D를 막지 않는다").isNotEqualTo(day);
        assertThat(shiftTypes.knownIds(category)).containsExactlyInAnyOrder(day, other);

        List<CategoryShiftType> back = shiftTypes.replace(category, List.of(type(day, "데이", "D", 7, 15)));

        assertThat(back).extracting(CategoryShiftType::id).containsExactly(day);
        assertThat(revision(day)).as("값이 그대로면 revision도 그대로").isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT deleted_at IS NOT NULL FROM shift_types WHERE id = ?", Boolean.class, other))
                .isTrue();
    }

    @Test
    void twoLiveShiftTypesCannotShareACode() {
        UUID day = shiftTypes
                .replace(category, List.of(type(null, "데이", "D", 7, 15)))
                .get(0)
                .id();

        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO shift_types (id, category_id, name, code, start_time, end_time, break_minutes, night,"
                                + " sort_order, revision) VALUES (gen_random_uuid(), ?, '또 데이', 'D', '07:00', '15:00', 0,"
                                + " false, 1, 1)",
                        category))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(day).isNotNull();
    }

    @Test
    void emptiesTheList() {
        shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15)));

        assertThat(shiftTypes.replace(category, List.of())).isEmpty();
    }

    /**
     * 앱의 종류 지우기 — 그 종류 일정의 근무 줄을 먼저 지우고(종류 없는 일정은 근무가 아니다, 재설계 PR-C 7절), 시간대는 지움 표시하고 종류에서 뗀다.
     * 아무 근무도 가리키지 않게 된 시간대는 지운다 — 소속이 없어 탈퇴 파기가 찾지 못한다. 다른 종류로 옮긴 근무가 아직 가리키면 남는다.
     */
    @Test
    void deletingTheCategoryEndsItsShiftsAndDropsShiftTypesNobodyPointsTo() {
        List<UUID> ids =
                shiftTypes
                        .replace(category, List.of(type(null, "데이", "D", 7, 15), type(null, "나이트", "N", 22, 7)))
                        .stream()
                        .map(CategoryShiftType::id)
                        .toList();
        UUID day = ids.get(0);
        UUID night = ids.get(1);
        UUID other = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '알바', '#8899AA', 1, 'SHIFT')",
                other,
                owner);
        UUID inCategory = shiftSchedule(category, day, "2026-11-02");
        UUID moved = shiftSchedule(other, night, "2026-11-03");

        new JpaScheduleCategoryRepository(
                        categoryJpa, new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager))
                .deleteById(category);

        assertThat(shiftTypes.findByCategoryId(category)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_shifts WHERE schedule_id = ?", Integer.class, inCategory))
                .as("그 종류 일정의 근무 줄은 지운다")
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_types WHERE id = ?", Integer.class, day))
                .as("아무도 가리키지 않는 시간대는 지운다")
                .isZero();
        assertThat(jdbc.queryForMap(
                        "SELECT category_id, deleted_at IS NOT NULL AS deleted FROM shift_types WHERE id = ?", night))
                .as("다른 종류로 옮긴 근무가 가리키는 시간대는 지움 표시하고 떼어 남긴다")
                .containsEntry("category_id", null)
                .containsEntry("deleted", true);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_shifts WHERE schedule_id = ?", Integer.class, moved))
                .isEqualTo(1);
    }

    /** 성격을 근무에서 다른 것으로 바꾸면 그 종류 일정(지운 것 포함)의 근무 줄을 지운다(재설계 PR-C 7절). */
    @Test
    void changingTheTypeAwayFromShiftEndsItsShifts() {
        UUID day = shiftTypes
                .replace(category, List.of(type(null, "데이", "D", 7, 15)))
                .get(0)
                .id();
        UUID live = shiftSchedule(category, day, "2026-11-02");
        UUID deleted = shiftSchedule(category, day, "2026-11-03");
        jdbc.update("UPDATE schedules SET deleted_at = now(), deleted_via = 'APP' WHERE id = ?", deleted);
        JpaScheduleCategoryRepository repository = new JpaScheduleCategoryRepository(
                categoryJpa, new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager));
        com.jaeychoi.omnime.domain.category.ScheduleCategory current =
                repository.findByIdAndUserId(category, owner).orElseThrow();

        repository.save(new com.jaeychoi.omnime.domain.category.ScheduleCategory(
                current.id(),
                current.userId(),
                current.name(),
                current.color(),
                com.jaeychoi.omnime.domain.category.CategoryType.PLAIN,
                current.builtInKey(),
                current.sortOrder()));

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_shifts WHERE schedule_id IN (?, ?)",
                        Integer.class,
                        live,
                        deleted))
                .isZero();
    }

    /** 근무 종류 일정 하나와 그 근무 줄(시간대 revision 1). */
    private UUID shiftSchedule(UUID categoryId, UUID shiftType, String date) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, end_at, timezone, all_day, status, source,"
                        + " recurrence_rule, category_id) VALUES (?, ?, '\\x00'::bytea, ?::date + time '07:00', ?::date + time '15:00',"
                        + " 'Asia/Seoul', FALSE, 'ACTIVE', 'MANUAL', 'NONE', ?)",
                id,
                owner,
                date,
                date,
                categoryId);
        jdbc.update(
                "INSERT INTO schedule_shifts (schedule_id, shift_type_id, shift_type_revision, shift_date)"
                        + " VALUES (?, ?, 1, ?::date)",
                id,
                shiftType,
                date);
        return id;
    }

    /** 탈퇴 파기처럼 종류 행이 바로 지워지면(사용자 행 → 종류) 매달린 시간대도 함께 사라진다. */
    @Test
    void goesAwayWithItsCategoryWhenTheCategoryRowIsPurged() {
        UUID day = shiftTypes
                .replace(category, List.of(type(null, "데이", "D", 7, 15)))
                .get(0)
                .id();

        jdbc.update("DELETE FROM schedule_categories WHERE id = ?", category);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_types WHERE id = ?", Integer.class, day))
                .isZero();
    }

    private int revision(UUID id) {
        return jdbc.queryForObject("SELECT revision FROM shift_types WHERE id = ?", Integer.class, id);
    }
}

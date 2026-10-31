package com.jaeychoi.omnime.infrastructure.persistence.category;

import static org.assertj.core.api.Assertions.assertThat;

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

/** 근무 시간대 표({@code category_shift_types}) — 목록 통째 저장의 고치기·넣기·지우기·차례, 약칭 맞바꾸기, 종류와 함께 지워짐. */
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
                        "SELECT COUNT(*) FROM category_shift_types WHERE id = ?",
                        Integer.class,
                        first.get(0).id()))
                .as("빠진 것은 지운다")
                .isZero();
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
    }

    @Test
    void emptiesTheList() {
        shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15)));

        assertThat(shiftTypes.replace(category, List.of())).isEmpty();
    }

    @Test
    void goesAwayWithItsCategory() {
        shiftTypes.replace(category, List.of(type(null, "데이", "D", 7, 15)));

        jdbc.update("DELETE FROM schedule_categories WHERE id = ?", category);

        assertThat(shiftTypes.findByCategoryId(category)).isEmpty();
    }
}

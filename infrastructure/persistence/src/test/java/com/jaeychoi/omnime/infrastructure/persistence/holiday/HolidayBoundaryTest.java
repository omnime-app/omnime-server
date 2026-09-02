package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 공휴일 표의 경계를 실제 Postgres에 걸어 확인한다. 여기서 보는 것은 셋이다 — 마이그레이션이 심은
 * 양력 고정 공휴일이 실제로 들어갔는가, 해가 어디서 갈리는가, 그리고 <b>동기화를 몇 번 돌려도 행이
 * 늘지 않는가</b>. 셋 다 SQL이 하는 일이라 인메모리 대역으로는 확인할 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class HolidayBoundaryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private HolidayJpaRepository holidayJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private HolidayRepository holidays;

    @BeforeEach
    void setUp() {
        holidays = new JpaHolidayRepository(holidayJpaRepository, new TransactionTemplate(transactionManager));
    }

    /**
     * 마이그레이션이 양력 고정 공휴일 여덟 개를 심어 둔다. 음력 기반과 임시공휴일은 <b>없는 것이
     * 정상</b>이다 — 지어내지 않고 KASI 키가 생길 때 채운다.
     */
    @Test
    void servesTheEightSolarHolidaysThatTheMigrationSeeded() {
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::date)
                .containsExactly(
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 3, 1),
                        LocalDate.of(2026, 5, 5),
                        LocalDate.of(2026, 6, 6),
                        LocalDate.of(2026, 8, 15),
                        LocalDate.of(2026, 10, 3),
                        LocalDate.of(2026, 10, 9),
                        LocalDate.of(2026, 12, 25));
    }

    /** 시드는 대체공휴일을 만들지 않는다. 만들려면 음력 공휴일을 알아야 하고, 시드는 그걸 모른다. */
    @Test
    void seedsNoSubstituteHolidays() {
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::substitute)
                .containsOnly(false);
    }

    /**
     * 해는 12월 31일과 1월 1일 사이에서 갈린다. 구간의 양끝이 포함이라야 신정과 성탄절이 각자의 해에
     * 남는다 — 한쪽만 열면 연말이나 연초가 통째로 빈다.
     */
    @Test
    void keepsTheYearsApartAtBothEnds() {
        holidays.upsertAll(
                HolidayCountry.KR,
                List.of(
                        new Holiday(LocalDate.of(2025, 12, 31), "섣달그믐", false),
                        new Holiday(LocalDate.of(2027, 1, 1), "1월1일", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2025))
                .extracting(Holiday::name)
                .contains("섣달그믐");
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .doesNotContain("섣달그믐");
    }

    /**
     * 같은 해를 다시 동기화해도 행이 늘지 않는다. 주기 작업이 매일 같은 해를 다시 집으므로, 이것이
     * 깨지면 사용자 달력에 같은 공휴일이 며칠마다 한 줄씩 늘어난다.
     */
    @Test
    void staysIdempotentWhenTheSameYearIsStoredAgain() {
        Holiday lunarNewYear = new Holiday(LocalDate.of(2026, 2, 17), "설날", false);

        holidays.upsertAll(HolidayCountry.KR, List.of(lunarNewYear));
        holidays.upsertAll(HolidayCountry.KR, List.of(lunarNewYear));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .filteredOn(holiday -> holiday.name().equals("설날"))
                .hasSize(1);
    }

    /**
     * <b>한 날짜에 한 행이다.</b> 하루에 공휴일이 둘일 수 있지만(2025-05-05는 어린이날이면서
     * 부처님오신날이었다) 그것을 합치는 일은 저장하기 전에 끝난다 — 표는 날짜 하나에 줄 하나만 든다.
     *
     * <p>키에 이름을 두면 <b>같은 공휴일을 다르게 부르는 것</b>까지 다른 행이 된다. 시드의 '3·1절'과
     * 출처의 '삼일절'이 그렇게 두 벌로 남아 달력에 빨간 점이 두 개 찍혔다.
     */
    @Test
    void keepsOneRowPerDate() {
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2025, 5, 5), "부처님오신날", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2025))
                .filteredOn(holiday -> holiday.date().equals(LocalDate.of(2025, 5, 5)))
                .extracting(Holiday::name)
                .containsExactly("부처님오신날");
    }

    /** 같은 날을 다르게 부르던 시드를 출처가 덮는다. 행이 늘지 않고 이름만 바뀐다. */
    @Test
    void letsTheSourceRenameASeededDate() {
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 3, 1), "삼일절", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .filteredOn(holiday -> holiday.date().equals(LocalDate.of(2026, 3, 1)))
                .extracting(Holiday::name)
                .containsExactly("삼일절");
    }

    /**
     * 저장은 <b>지우지 않는다.</b> 출처가 그 해를 통째로 잊은 날에도 시드가 남아야 한다 — 한 해를 갈아
     * 끼우는 구현이었다면 그날 사용자 달력에서 설날이 조용히 사라진다.
     */
    @Test
    void neverRemovesRowsThatTheIncomingSetDoesNotMention() {
        int seeded = holidays.findByCountryAndYear(HolidayCountry.KR, 2026).size();

        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).hasSize(seeded + 1);
    }

    /** 갱신되는 것은 {@code substitute} 하나다. 나머지 셋은 충돌 키 자체라 바뀔 수 없다. */
    @Test
    void updatesTheSubstituteFlagOfAHolidayItAlreadyHas() {
        LocalDate date = LocalDate.of(2026, 8, 17);

        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(date, "대체공휴일", false)));
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(date, "대체공휴일", true)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .filteredOn(holiday -> holiday.date().equals(date))
                .singleElement()
                .extracting(Holiday::substitute)
                .isEqualTo(true);
    }

    /** 넣을 것이 없으면 아무 문장도 보내지 않는다. 출처가 꺼져 있는 지금이 매 회차 그 상태다. */
    @Test
    void sendsNoStatementForAnEmptySet() {
        assertThat(holidays.upsertAll(HolidayCountry.KR, List.of())).isZero();
    }
}

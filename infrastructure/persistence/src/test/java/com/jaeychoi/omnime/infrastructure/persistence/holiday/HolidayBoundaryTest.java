package com.jaeychoi.omnime.infrastructure.persistence.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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
import com.jaeychoi.omnime.domain.holiday.HolidayCoverageStatus;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayRule;
import com.jaeychoi.omnime.domain.holiday.HolidayRuleRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverage;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 공휴일 표 셋의 경계를 실제 Postgres에 걸어 확인한다. 해가 어디서 갈리는지, 동기화를 몇 번 돌려도
 * 행이 늘지 않는지, 마이그레이션이 심은 규칙이 실제로 읽히는지 — 전부 SQL과 매핑이 하는 일이라
 * 인메모리 대역으로는 확인할 수 없다.
 *
 * <p><b>새 표 둘을 여기서 함께 보는 이유가 그것이다.</b> 인메모리 대역은 포트의 계약을 공유하지만
 * 매핑은 공유하지 않는다. 복합 키({@code country}, {@code year})와 네이티브 upsert는 도메인 테스트를
 * 전부 통과하고도 실제 요청에서만 터질 수 있다 — 실제로 그런 적이 있다.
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

    @Autowired
    private HolidayRuleJpaRepository holidayRuleJpaRepository;

    @Autowired
    private HolidayYearCoverageJpaRepository holidayYearCoverageJpaRepository;

    private HolidayRepository holidays;
    private HolidayRuleRepository holidayRules;
    private HolidayYearCoverageRepository coverage;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        holidays = new JpaHolidayRepository(holidayJpaRepository, transactions);
        holidayRules = new JpaHolidayRuleRepository(holidayRuleJpaRepository);
        coverage = new JpaHolidayYearCoverageRepository(holidayYearCoverageJpaRepository, transactions);
    }

    /**
     * <b>이 표에는 이제 출처가 준 것만 남는다.</b> 예전에는 마이그레이션이 양력 고정 여덟 개를
     * 2020~2040년에 걸쳐 168행으로 심어 두었는데, 그 여덟 개가 완전한 한 해처럼 보이는 것이 문제였다 —
     * 설날도 추석도 대체공휴일도 없는 달력이 빈 달력보다 알아채기 어렵다.
     */
    @Test
    void leavesTheHolidayTableEmptyUntilTheSourceFillsIt() {
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).isEmpty();
        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2035)).isEmpty();
    }

    /**
     * 규칙은 해마다 복제되지 않는다. 168행이 하던 일을 열두 행이 한다.
     *
     * <p><b>유효 구간이 이 표의 핵심이다.</b> 제헌절은 2007년까지였다가 2026년에 돌아왔고, 식목일은
     * 2005년이 마지막이며, 한글날은 2013년부터다 — 전부 KASI 2004~2028년 응답에서 읽은 것이다.
     */
    @Test
    void seedsTheRulesThatCoverEveryYearAtOnce() {
        List<HolidayRule> rules = holidayRules.findByCountry(HolidayCountry.KR);

        assertThat(rules).hasSize(12);
        assertThat(rules)
                .filteredOn(rule -> rule.name().equals("제헌절"))
                .as("폐지와 재지정으로 한 공휴일이 두 구간을 갖는다")
                .hasSize(2);
        assertThat(applying(rules, 2012)).doesNotContain("한글날").contains("삼일절");
        assertThat(applying(rules, 2013)).contains("한글날");
        assertThat(applying(rules, 2005)).contains("식목일", "제헌절");
        assertThat(applying(rules, 2006))
                .as("식목일은 2005년이 마지막이지만 제헌절은 2007년까지다. 두 경계가 서로 다르다")
                .doesNotContain("식목일")
                .contains("제헌절");
        assertThat(applying(rules, 2008)).doesNotContain("제헌절");
        assertThat(applying(rules, 2025)).doesNotContain("제헌절", "노동절");
        assertThat(applying(rules, 2026)).contains("제헌절", "노동절");
    }

    /** 2003년 이하는 규칙조차 없다. 근거 없이 지어내느니 모른다고 답한다. */
    @Test
    void knowsNothingAboutTheYearsBelowWhatTheSourceCovers() {
        assertThat(applying(holidayRules.findByCountry(HolidayCountry.KR), 2003))
                .isEmpty();
    }

    /**
     * 복합 키 위의 네이티브 upsert. 같은 해를 다시 적으면 행이 늘지 않고 덮인다 — 백필과 갱신이 겹쳐
     * 돌 수 있으므로 읽고 나서 넣는 방식으로는 안 된다.
     */
    @Test
    void overwritesTheCoverageOfAYearItAlreadyAskedAbout() {
        Instant first = Instant.parse("2026-09-03T00:00:00Z");
        Instant later = Instant.parse("2026-09-04T00:00:00Z");

        coverage.record(HolidayCountry.KR, 2029, HolidayCoverageStatus.UNAVAILABLE, first);
        coverage.record(HolidayCountry.KR, 2029, HolidayCoverageStatus.CONFIRMED, later);

        assertThat(coverage.find(HolidayCountry.KR, 2029))
                .get()
                .extracting(HolidayYearCoverage::status, HolidayYearCoverage::askedAt)
                .containsExactly(HolidayCoverageStatus.CONFIRMED, later);
    }

    /** 물어본 적 없는 해는 비어 있다. 이것이 "아직 모른다"와 "출처가 모른다"를 가른다. */
    @Test
    void answersEmptyForAYearThatWasNeverAskedAbout() {
        assertThat(coverage.find(HolidayCountry.KR, 2044)).isEmpty();
    }

    private static List<String> applying(List<HolidayRule> rules, int year) {
        return rules.stream()
                .filter(rule -> rule.appliesTo(year))
                .map(HolidayRule::name)
                .toList();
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

    /** 같은 날을 다르게 부르던 행을 출처가 덮는다. 행이 늘지 않고 이름만 바뀐다. */
    @Test
    void letsTheSourceRenameADateItAlreadyHas() {
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 3, 1), "삼일절", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026))
                .filteredOn(holiday -> holiday.date().equals(LocalDate.of(2026, 3, 1)))
                .extracting(Holiday::name)
                .containsExactly("삼일절");
    }

    /**
     * 저장은 <b>지우지 않는다.</b> 출처가 그 해를 부분적으로만 답한 날에도 이미 있던 것이 남아야 한다 —
     * 한 해를 갈아 끼우는 구현이었다면 그날 사용자 달력에서 설날이 조용히 사라진다.
     */
    @Test
    void neverRemovesRowsThatTheIncomingSetDoesNotMention() {
        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 3, 1), "삼일절", false)));
        int existing = holidays.findByCountryAndYear(HolidayCountry.KR, 2026).size();

        holidays.upsertAll(HolidayCountry.KR, List.of(new Holiday(LocalDate.of(2026, 2, 17), "설날", false)));

        assertThat(holidays.findByCountryAndYear(HolidayCountry.KR, 2026)).hasSize(existing + 1);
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

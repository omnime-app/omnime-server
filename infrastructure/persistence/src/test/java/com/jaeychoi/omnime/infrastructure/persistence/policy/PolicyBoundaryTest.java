package com.jaeychoi.omnime.infrastructure.persistence.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.policy.GetCurrentPolicy;
import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyNotFoundException;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.policy.PolicyType;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 약관·개인정보 처리방침에서 <b>지금 시행 중인 버전</b>을 고르는 경계를 실제 Postgres에 걸어 확인한다.
 *
 * <p>여기서 고르기는 SQL이 하지 않는다. 리포지터리는 유형별 전체 버전을 돌려주고 발효일 판정과 정렬은
 * {@link GetCurrentPolicy}가 한다. 그래서 이 클래스는 리포지터리가 <b>무엇을 빠뜨리지 않고 돌려주는가</b>와,
 * 그렇게 돌려준 행들 위에서 <b>발효일 경계와 동률이 어떻게 갈리는가</b>를 함께 본다 — 둘을 나눠 보면
 * "리포지터리는 다 줬고 유스케이스는 잘 골랐는데 사용자는 옛 약관을 본다"가 어느 쪽 문제인지 아무도
 * 말할 수 없다.
 *
 * <p>마이그레이션이 실제 약관 두 건을 심어 두므로 각 테스트는 빈 표에서 시작한다. 그러지 않으면
 * "가장 최근에 발효한 버전"이 테스트가 넣은 것인지 심어 둔 것인지가 실행 시각에 따라 갈린다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class PolicyBoundaryTest {

    private static final long ONE_MICROSECOND = 1_000L;
    private static final long ONE_HOUR = 3_600L;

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
    private PolicyJpaRepository policyJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private PolicyRepository policies;
    private GetCurrentPolicy currentPolicy;

    @BeforeEach
    void setUp() {
        policies = new JpaPolicyRepository(policyJpaRepository);
        currentPolicy = new GetCurrentPolicy(policies);
        entityManager.createNativeQuery("DELETE FROM policies").executeUpdate();
    }

    /**
     * 아직 발효하지 않은 버전도 리포지터리는 그대로 돌려준다. 여기서 걸러 버리면 "다음 약관 미리보기"
     * 같은 화면이 서버에 있는 행을 볼 방법이 없어진다 — 거르는 자리는 유스케이스다.
     */
    @Test
    void handsBackVersionsThatAreNotEffectiveYetAsWell() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now.minusSeconds(ONE_HOUR), now.minusSeconds(ONE_HOUR));
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "2.0", now.plusSeconds(ONE_HOUR), now);

        assertThat(policies.findByType(PolicyType.TERMS_OF_SERVICE))
                .extracting(Policy::version)
                .containsExactlyInAnyOrder("1.0", "2.0");
    }

    /** 유형은 섞이지 않는다. 약관을 물었는데 개인정보 처리방침이 한 줄이라도 끼면 동의 기록이 어긋난다. */
    @Test
    void keepsThePolicyTypesApart() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now.minusSeconds(ONE_HOUR), now);
        insertPolicy(PolicyType.PRIVACY_POLICY, "1.0", now.minusSeconds(ONE_HOUR), now);

        assertThat(policies.findByType(PolicyType.PRIVACY_POLICY))
                .singleElement()
                .extracting(Policy::type)
                .isEqualTo(PolicyType.PRIVACY_POLICY);
    }

    /** 한 건도 없는 유형은 빈 목록이다. 공개 메서드는 {@code null}을 돌려주지 않는다. */
    @Test
    void answersAnEmptyListForATypeThatHasNoVersionYet() {
        assertThat(policies.findByType(PolicyType.TERMS_OF_SERVICE)).isEmpty();
    }

    /**
     * 같은 유형에 같은 버전 문자열은 하나뿐이다. 두 벌이 되면 어느 본문에 동의한 것인지 기록으로
     * 되짚을 수 없다.
     */
    @Test
    void rejectsASecondRowWithTheSameTypeAndVersion() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now.minusSeconds(ONE_HOUR), now);

        assertThatThrownBy(() -> insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now, now))
                .isInstanceOf(PersistenceException.class)
                .hasStackTraceContaining("policies_type_version_key");
    }

    /** 유니크 키의 반대편. 유형이 다르면 버전 문자열은 같아도 된다 — 두 문서의 버전은 따로 매겨진다. */
    @Test
    void allowsTheSameVersionStringUnderADifferentType() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now.minusSeconds(ONE_HOUR), now);
        insertPolicy(PolicyType.PRIVACY_POLICY, "1.0", now.minusSeconds(ONE_HOUR), now);

        assertThat(policies.findByType(PolicyType.TERMS_OF_SERVICE)).hasSize(1);
        assertThat(policies.findByType(PolicyType.PRIVACY_POLICY)).hasSize(1);
    }

    /** {@code timestamptz}는 마이크로초까지만 적는다. 발효일의 그 아래 자리는 저장되지 않는다. */
    @Test
    void dropsSubMicrosecondPrecisionFromTheEffectiveDate() {
        Instant effectiveAt = Instant.parse("2026-01-01T00:00:00Z");
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", effectiveAt.plusNanos(499), effectiveAt);

        assertThat(policies.findByType(PolicyType.TERMS_OF_SERVICE))
                .singleElement()
                .extracting(Policy::effectiveAt)
                .isEqualTo(effectiveAt);
    }

    /** 발효일이 전부 미래면 시행 중인 버전은 없다. 앞당겨 보여 주면 동의하지 않은 문서에 묶인다. */
    @Test
    void hasNoCurrentVersionWhileEveryVersionIsStillAhead() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "2.0", now.plusSeconds(ONE_HOUR), now);

        assertThat(currentPolicy.findCurrent(PolicyType.TERMS_OF_SERVICE)).isEmpty();
        assertThatThrownBy(() -> currentPolicy.current(PolicyType.TERMS_OF_SERVICE))
                .isInstanceOf(PolicyNotFoundException.class);
    }

    /**
     * 발효 시각을 <b>막 지난</b> 버전은 이미 시행 중이다. 판정이 strict {@code <}로 되어 있으면 발효
     * 정각에 걸린 버전이 잠깐 사라지고, 그 순간의 요청은 이전 버전을 받아 간다.
     */
    @Test
    void takesAVersionThatBecameEffectiveOneMicrosecondAgo() {
        Instant justBefore = Instant.now().minusNanos(ONE_MICROSECOND);
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "2.0", justBefore, justBefore);

        assertThat(currentPolicy.findCurrent(PolicyType.TERMS_OF_SERVICE))
                .map(Policy::version)
                .contains("2.0");
    }

    /** 같은 날 두 번 올렸다면 나중에 발효한 쪽이 시행 중이다. 등록 순서와 무관해야 한다. */
    @Test
    void takesTheVersionThatBecameEffectiveLastOnTheSameDay() {
        Instant now = Instant.now();
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "2.0", now.minusSeconds(ONE_HOUR), now);
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", now.minusSeconds(2 * ONE_HOUR), now.minusSeconds(ONE_HOUR));

        assertThat(currentPolicy.current(PolicyType.TERMS_OF_SERVICE).version()).isEqualTo("2.0");
    }

    /**
     * 발효 시각까지 <b>완전히 같은</b> 두 버전. 오타 하나를 고쳐 다시 올리면서 발효일을 그대로 두면
     * 이 모양이 되고, 그때 시행 중인 것은 나중에 등록한 쪽이어야 한다 — 그러라고 다시 올린 것이다.
     *
     * <p>발효일 하나로만 고르면 동률을 가를 축이 없고, 리포지터리에 {@code ORDER BY}도 없어 어느
     * 버전이 나올지는 표의 물리적 순서가 정한다.
     */
    @Test
    void takesTheVersionRegisteredLastWhenTwoVersionsShareTheSameEffectiveDate() {
        Instant effectiveAt = Instant.now().minusSeconds(ONE_HOUR);
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.0", effectiveAt, effectiveAt);
        insertPolicy(PolicyType.TERMS_OF_SERVICE, "1.1", effectiveAt, effectiveAt.plusSeconds(60));

        assertThat(currentPolicy.current(PolicyType.TERMS_OF_SERVICE).version()).isEqualTo("1.1");
    }

    private void insertPolicy(PolicyType type, String version, Instant effectiveAt, Instant createdAt) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO policies (id, type, version, content, effective_at, created_at)
                        VALUES (:id, :type, :version, :content, :effectiveAt, :createdAt)
                        """)
                .setParameter("id", UUID.randomUUID())
                .setParameter("type", type.name())
                .setParameter("version", version)
                .setParameter("content", "본문 " + version)
                .setParameter("effectiveAt", effectiveAt)
                .setParameter("createdAt", createdAt)
                .executeUpdate();
    }
}

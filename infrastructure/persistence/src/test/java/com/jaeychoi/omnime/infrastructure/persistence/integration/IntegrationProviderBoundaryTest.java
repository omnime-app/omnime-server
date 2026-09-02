package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.persistence.EntityManager;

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

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 카탈로그 조회의 경계. 이 저장소는 <b>키로 정확히 찾기</b>와 <b>종류로 걸러 정렬해 내려보내기</b>
 * 둘뿐이라, 경계는 키 문자열의 표기와 정렬값이 겹칠 때의 순서에 몰려 있다.
 *
 * <p>키는 앱이 화면에 박아 두고 서버에 되보내는 값이고 그 비교는 DB가 대소문자와 공백까지 그대로
 * 한다 — 어긋나면 앱은 "준비 중"만 보게 된다. 정렬은 사용자가 보는 목록의 순서 그 자체다.
 *
 * <p>{@link IntegrationPersistenceTest}가 이미 보는 것(시드된 세 제공자, 캘린더와 메신저 분리,
 * 안내 문구)은 다시 쓰지 않는다.
 *
 * <p>테스트마다 넣는 행은 테스트 트랜잭션과 함께 되돌아간다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class IntegrationProviderBoundaryTest {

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
    private IntegrationProviderJpaRepository providerJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private IntegrationProviderRepository providers;

    @BeforeEach
    void setUp() {
        providers = new JpaIntegrationProviderRepository(providerJpaRepository);
    }

    /**
     * 키 비교는 대소문자를 구분한다. 앱이 표기를 바꿔 보내면 카탈로그에 있는 제공자가 없는 것이 되고,
     * 클라이언트는 모르는 키를 "준비 중"으로 그리므로 사용자는 멀쩡한 연동이 사라진 것을 본다.
     */
    @Test
    void findsNothingForAKeyThatDiffersOnlyInCase() {
        assertThat(providers.findByKey("slack")).isPresent();

        assertThat(providers.findByKey("Slack")).isEmpty();
        assertThat(providers.findByKey("SLACK")).isEmpty();
    }

    /**
     * 공백도 같다. {@code VARCHAR}는 {@code CHAR}와 달리 짧은 쪽을 공백으로 채워 맞추지 않으므로
     * 뒤에 붙은 공백 하나가 조회를 통째로 비운다.
     */
    @Test
    void findsNothingForAKeyWithATrailingSpace() {
        assertThat(providers.findByKey("slack ")).isEmpty();
        assertThat(providers.findByKey(" slack")).isEmpty();
    }

    /** 빈 키는 "아무거나"가 아니라 없는 키다. 여기서 아무 행이나 잡히면 엉뚱한 제공자로 연동이 시작된다. */
    @Test
    void findsNothingForAnEmptyKey() {
        assertThat(providers.findByKey("")).isEmpty();
    }

    /**
     * 아직 열지 않은 제공자도 목록에 실린다. 카탈로그가 가용성으로 거르면 앱이 "준비 중"으로 그릴
     * 행 자체가 내려가지 않아, 곧 열릴 제공자를 사용자에게 미리 보여 줄 방법이 없어진다.
     */
    @Test
    void listsAProviderThatIsNotAvailableYet() {
        insertProvider("test-preview", "준비 중", IntegrationProviderKind.MESSENGER, false, 3);

        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key, IntegrationProvider::available)
                .contains(tuple("test-preview", false));
    }

    /**
     * 정렬값이 겹치면 <b>순서를 정하는 두 번째 기준이 없다.</b> 카탈로그는 사용자에게 그대로 보이는
     * 목록이라 요청마다 순서가 뒤바뀌면 눈에 띈다 — 지금은 시드가 값을 겹치지 않게 두어 드러나지
     * 않을 뿐이고, 제공자를 하나 더 넣는 마이그레이션이 그 전제를 언제든 깨뜨릴 수 있다.
     *
     * <p>겹치지 않는 쪽의 순서만 참이라는 것을 여기 못 박아 둔다.
     */
    @Test
    void doesNotPromiseAnOrderBetweenProvidersThatShareASortOrder() {
        insertProvider("test-aircall", "Aircall", IntegrationProviderKind.MESSENGER, true, 0);

        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key)
                .containsExactlyInAnyOrder("webex", "test-aircall", "slack", "discord")
                .as("정렬값이 같은 둘 사이의 순서는 이 질의가 약속하지 않는다")
                .containsSubsequence("webex", "slack", "discord")
                .containsSubsequence("test-aircall", "slack", "discord");
    }

    /** 시드된 카탈로그 앞에 끼워 넣는 방법은 음수뿐이다. 정렬값이 부호 없는 것으로 굳으면 그 자리가 막힌다. */
    @Test
    void putsANegativeSortOrderBeforeTheSeededCatalog() {
        insertProvider("test-first", "맨 앞", IntegrationProviderKind.MESSENGER, true, -1);

        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key)
                .startsWith("test-first");
    }

    /** {@code INT} 상한도 그냥 큰 수다. 뒤로 밀어 두려고 큰 값을 쓴 행이 넘쳐서 앞으로 오면 안 된다. */
    @Test
    void putsTheLargestSortOrderLast() {
        insertProvider("test-last", "맨 뒤", IntegrationProviderKind.MESSENGER, true, Integer.MAX_VALUE);

        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key)
                .endsWith("test-last");
    }

    /** 키 컬럼은 {@code VARCHAR(32)}다. 딱 맞는 길이는 잘리지 않고 그대로 되찾을 수 있어야 한다. */
    @Test
    void storesAProviderKeyExactlyAtTheColumnLimit() {
        String atLimit = "k".repeat(32);

        insertProvider(atLimit, "긴 키", IntegrationProviderKind.MESSENGER, true, 4);

        assertThat(providers.findByKey(atLimit))
                .get()
                .extracting(IntegrationProvider::key)
                .isEqualTo(atLimit);
    }

    /**
     * 로고 주소가 빈 문자열인 행. 마이그레이션이 "없는 주소를 지어 넣으면 앱에서 깨진 이미지가 뜬다"고
     * 못 박아 두었는데, 빈 문자열은 {@code null} 검사를 통과해 <b>빈 URI</b>가 되어 그대로 앱에
     * 내려간다 — 없는 것과 같이 다뤄지지 않는다.
     */
    @Test
    void treatsAnEmptyLogoUrlAsNoLogo() {
        insertProviderWithLogo("test-nologo", "로고 없음", IntegrationProviderKind.MESSENGER, true, 5, "");

        assertThat(providers.findByKey("test-nologo"))
                .get()
                .extracting(IntegrationProvider::logoUrl)
                .as("빈 주소는 주소가 없는 것이다. 그대로 내려보내면 앱이 깨진 이미지를 그린다")
                .isNull();
    }

    /**
     * 정렬값은 테이블 전체가 한 축이라 종류가 다른 행끼리도 겹칠 수 있다. 목록을 가르는 것은 정렬값이
     * 아니라 {@code kind}뿐이므로, 값이 겹쳐도 캘린더 제공자가 메신저 목록에 새어 들어오면 안 된다.
     */
    @Test
    void keepsAProviderOfAnotherKindOutOfTheListEvenWhenTheSortOrdersCollide() {
        insertProvider("test-gcal", "구글 캘린더", IntegrationProviderKind.CALENDAR, true, 0);

        assertThat(providers.findAllByKind(IntegrationProviderKind.MESSENGER))
                .extracting(IntegrationProvider::key)
                .doesNotContain("test-gcal");
        assertThat(providers.findAllByKind(IntegrationProviderKind.CALENDAR))
                .extracting(IntegrationProvider::key)
                .containsExactly("test-gcal", "apple_local");
    }

    private void insertProvider(
            String key, String displayName, IntegrationProviderKind kind, boolean available, int sortOrder) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_providers
                            (provider_key, display_name, kind, available, sort_order)
                        VALUES
                            (CAST(:key AS VARCHAR), CAST(:displayName AS VARCHAR), CAST(:kind AS VARCHAR),
                             CAST(:available AS BOOLEAN), CAST(:sortOrder AS INT))
                        """)
                .setParameter("key", key)
                .setParameter("displayName", displayName)
                .setParameter("kind", kind.name())
                .setParameter("available", available)
                .setParameter("sortOrder", sortOrder)
                .executeUpdate();
    }

    /**
     * 파라미터마다 타입을 적어 준다. 자리 하나의 타입을 Postgres가 정하지 못하면
     * {@code could not determine data type of parameter}로 질의가 준비 단계에서 통째로 실패한다 —
     * 이 저장소에서 실제로 한 번 겪은 사고이고, 값이 무엇이냐와 무관하게 매번 난다.
     */
    private void insertProviderWithLogo(
            String key,
            String displayName,
            IntegrationProviderKind kind,
            boolean available,
            int sortOrder,
            String logoUrl) {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO integration_providers
                            (provider_key, display_name, kind, available, sort_order, logo_url)
                        VALUES
                            (CAST(:key AS VARCHAR), CAST(:displayName AS VARCHAR), CAST(:kind AS VARCHAR),
                             CAST(:available AS BOOLEAN), CAST(:sortOrder AS INT), CAST(:logoUrl AS VARCHAR))
                        """)
                .setParameter("key", key)
                .setParameter("displayName", displayName)
                .setParameter("kind", kind.name())
                .setParameter("available", available)
                .setParameter("sortOrder", sortOrder)
                .setParameter("logoUrl", logoUrl)
                .executeUpdate();
    }
}

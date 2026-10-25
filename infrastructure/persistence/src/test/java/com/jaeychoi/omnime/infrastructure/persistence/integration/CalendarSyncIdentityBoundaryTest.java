package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentity;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncIdentityRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 비밀값 발급의 <b>값 경계</b>를 실제 Postgres에 걸어 확인한다 — 컬럼이 받아 주는 길이의 양끝, 없는
 * 계정, 계정끼리의 격리, 그리고 두 번째 호출이 저장된 행을 정말 건드리지 않는가.
 *
 * <p>겹친 첫 요청과 "먼저 저장된 값이 남는다"는 {@link CalendarSyncIdentityPersistenceTest}가 이미
 * 본다. 여기서 보는 것은 그 판정의 재료인 <b>행 하나</b>다. 비밀값은 길이를 늘릴 여지를 두고 잡은
 * 컬럼이라 실제 발급 길이(43자)와 상한(64자) 사이가 비어 있고, 그 상한을 넘기는 순간은 발급기를
 * 손볼 때 온다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class CalendarSyncIdentityBoundaryTest {

    /** {@code secret VARCHAR(64)}. 32바이트를 base64url로 적은 43자를 넉넉히 담으려고 잡은 값이다. */
    private static final int SECRET_COLUMN_LIMIT = 64;

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private CalendarSyncIdentityRepository identities;
    private UUID userId;

    @BeforeEach
    void setUp() {
        identities = new JdbcCalendarSyncIdentityRepository(
                new NamedParameterJdbcTemplate(dataSource), new TransactionTemplate(transactionManager));
        userId = insertUser(UUID.randomUUID());
    }

    /** 컬럼이 받아 주는 가장 긴 값. 발급기가 바이트 수를 늘려도 여기까지는 그대로 저장된다. */
    @Test
    void storesASecretOfExactlyTheColumnLimit() {
        String longest = "s".repeat(SECRET_COLUMN_LIMIT);

        assertThat(identities
                        .insertIfAbsent(new CalendarSyncIdentity(userId, longest))
                        .secret())
                .isEqualTo(longest);
    }

    /** 한 글자만 넘어도 저장은 거절된다. 잘려 들어가면 그 계정의 서명이 조용히 약해진다. */
    @Test
    void rejectsASecretOneCharacterOverTheColumnLimit() {
        String tooLong = "s".repeat(SECRET_COLUMN_LIMIT + 1);

        assertThatThrownBy(() -> identities.insertIfAbsent(new CalendarSyncIdentity(userId, tooLong)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 없는 계정으로는 발급되지 않는다. 주인 없는 비밀값이 남으면 그 id를 받은 다음 계정이 물려받는다. */
    @Test
    void rejectsAnIdentityForAnAccountThatIsNotThere() {
        assertThatThrownBy(() -> identities.insertIfAbsent(new CalendarSyncIdentity(UUID.randomUUID(), "secret")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 계정마다 따로다. 한 계정의 발급이 다른 계정의 값을 건드리면 그 계정의 미러가 전부 남의 것이 된다. */
    @Test
    void keepsEachAccountsSecretApart() {
        UUID otherUserId = insertUser(UUID.randomUUID());
        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "secret-a"));

        identities.insertIfAbsent(new CalendarSyncIdentity(otherUserId, "secret-b"));

        assertThat(identities.findByUserId(userId))
                .map(CalendarSyncIdentity::secret)
                .contains("secret-a");
        assertThat(identities.findByUserId(otherUserId))
                .map(CalendarSyncIdentity::secret)
                .contains("secret-b");
    }

    /**
     * 두 번째 호출은 행에 손대지 않는다. {@code DO NOTHING}이 아니라 {@code DO UPDATE}였다면 값이
     * 같더라도 {@code updated_at}이 움직인다 — 그 움직임이 곧 "덮어썼다"는 증거다.
     */
    @Test
    void leavesTheStoredRowUntouchedOnASecondCall() {
        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "first-secret"));
        Instant marker = Instant.parse("2026-01-01T00:00:00Z");
        stampUpdatedAt(marker);

        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "second-secret"));

        assertThat(rowsUpdatedAt(marker)).isEqualTo(1);
    }

    /** 앱이 뜰 때마다 불러도 행은 하나다. 계정당 한 행이라는 것을 기본키가 지킨다. */
    @Test
    void keepsExactlyOneRowPerAccountHoweverOftenItIsCalled() {
        for (int call = 0; call < 5; call++) {
            identities.insertIfAbsent(new CalendarSyncIdentity(userId, "secret-" + call));
        }

        assertThat(identityRowsOf(userId)).isEqualTo(1);
    }

    /** 실제 발급 형태는 base64url(패딩 없음) 43자다. {@code -}와 {@code _}가 그대로 왕복해야 한다. */
    @Test
    void roundTripsABase64UrlSecretWithoutTouchingItsAlphabet() {
        String base64url = "-_" + "a".repeat(41);

        identities.insertIfAbsent(new CalendarSyncIdentity(userId, base64url));

        assertThat(identities.findByUserId(userId))
                .map(CalendarSyncIdentity::secret)
                .contains(base64url);
    }

    /**
     * 끄기나 짝이 먼저 연결 행을 만들었어도 비밀값은 처음 발급할 때 채운다. 채운 뒤에는 바꾸지 않고, 옛 표에도 같은 값이
     * 비친다(1.11.x 서버로 되돌려도 같은 비밀값을 낸다).
     */
    @Test
    void fillsTheSecretOnAConnectionThatAlreadyExistsAndMirrorsIt() {
        entityManager
                .createNativeQuery(
                        """
                        INSERT INTO calendar_connections (id, user_id, provider_key, reader, direction, connected_at)
                        VALUES (gen_random_uuid(), :id, 'apple_local', 'DEVICE', 'TWO_WAY', now())
                        """)
                .setParameter("id", userId)
                .executeUpdate();

        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "first-secret"));
        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "second-secret"));

        assertThat(identities.findByUserId(userId))
                .map(CalendarSyncIdentity::secret)
                .contains("first-secret");
        assertThat(entityManager
                        .createNativeQuery("SELECT secret FROM calendar_sync_identities WHERE user_id = :id")
                        .setParameter("id", userId)
                        .getSingleResult())
                .isEqualTo("first-secret");
        assertThat(identityRowsOf(userId)).isEqualTo(1);
    }

    /** 길이의 하한은 이 계층이 막지 않는다. 빈 값도 컬럼은 받는다 — 막는다면 발급기 쪽이다. */
    @Test
    void storesAnEmptySecretBecauseTheFloorIsNotGuardedHere() {
        assertThat(identities
                        .insertIfAbsent(new CalendarSyncIdentity(userId, ""))
                        .secret())
                .isEmpty();
    }

    /** 계정이 지워졌다가 같은 id로 다시 생기면 비밀값은 없다. 남아 있으면 지운 계정의 미러를 물려받는다. */
    @Test
    void hasNoSecretForAnAccountThatWasRecreatedWithTheSameId() {
        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "secret"));

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();
        insertUser(userId);
        // 네이티브 DELETE는 영속성 컨텍스트에 남은 엔티티를 모른다. 요청마다 컨텍스트가 새로 열리는
        // 실제 동작과 맞추려면 여기서 비워야 하고, 그러지 않으면 지워진 행을 캐시가 돌려준다.
        entityManager.clear();

        assertThat(identities.findByUserId(userId)).isEmpty();
    }

    /**
     * 유니크한 것은 계정이지 비밀값이 아니다. 두 계정이 같은 값을 갖는 것을 DB가 막지 않으므로,
     * 값이 겹치지 않는다는 것은 발급기의 난수성에만 기댄다.
     */
    @Test
    void letsTwoAccountsCarryTheSameSecret() {
        UUID otherUserId = insertUser(UUID.randomUUID());

        identities.insertIfAbsent(new CalendarSyncIdentity(userId, "same-secret"));
        identities.insertIfAbsent(new CalendarSyncIdentity(otherUserId, "same-secret"));

        assertThat(identities.findByUserId(otherUserId))
                .map(CalendarSyncIdentity::secret)
                .contains("same-secret");
    }

    private void stampUpdatedAt(Instant marker) {
        entityManager
                .createNativeQuery(
                        "UPDATE calendar_connections SET updated_at = :marker WHERE user_id = :id AND provider_key = 'apple_local'")
                .setParameter("marker", marker)
                .setParameter("id", userId)
                .executeUpdate();
    }

    private long rowsUpdatedAt(Instant marker) {
        return ((Number) entityManager
                        .createNativeQuery(
                                "SELECT count(*) FROM calendar_connections WHERE user_id = :id AND provider_key = 'apple_local'"
                                        + " AND updated_at = :marker")
                        .setParameter("id", userId)
                        .setParameter("marker", marker)
                        .getSingleResult())
                .longValue();
    }

    private long identityRowsOf(UUID ownerId) {
        return ((Number) entityManager
                        .createNativeQuery(
                                "SELECT count(*) FROM calendar_connections WHERE user_id = :id AND provider_key = 'apple_local'")
                        .setParameter("id", ownerId)
                        .getSingleResult())
                .longValue();
    }

    private UUID insertUser(UUID id) {
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}

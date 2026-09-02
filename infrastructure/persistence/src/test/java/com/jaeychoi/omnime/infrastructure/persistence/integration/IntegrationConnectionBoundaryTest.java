package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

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

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 연동 저장소의 경계. <b>범위 질의가 하나뿐인 저장소</b>라 그 질의에 무게를 싣는다 —
 * {@code findConnectedExpiringBefore}는 상태 필터 + 시각 상한 + 정렬 + 상한 개수가 한 줄에 겹쳐 있어
 * 경계를 한 칸씩만 밀어도 결과가 통째로 바뀐다.
 *
 * <p>겹침 판정에 strict {@code >}를 써서 경계에 정확히 걸친 행이 전부 빠진 사고가 이 저장소가 아닌
 * 곳에서 이미 났다. 여기서는 그 반대편(등호가 들어간 {@code <=})이 어디까지 잡는지를 못 박는다.
 *
 * <p>{@link IntegrationPersistenceTest}가 이미 보는 것(정렬, 상한, 만료 없는 토큰이 섞인 배치,
 * 사용자 격리, 재연결)은 다시 쓰지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class IntegrationConnectionBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final Duration ONE_HOUR = Duration.ofHours(1);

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
    private IntegrationConnectionJpaRepository connectionJpaRepository;

    @Autowired
    private EntityManager entityManager;

    private IntegrationConnectionRepository connections;
    private UUID userId;

    @BeforeEach
    void setUp() {
        connections = new JpaIntegrationConnectionRepository(connectionJpaRepository, new ReversingCipher());
        userId = insertUser();
    }

    /**
     * 임계값에 정확히 걸친 토큰. 여기서 strict {@code <}를 쓰면 "6시간 안에 만료되는 것"을 물었을 때
     * 정확히 6시간 뒤에 죽는 토큰만 빠지고, 그 연동은 다음 회차에서야 잡혀 만료된 뒤에 갱신된다.
     */
    @Test
    void includesAConnectionExpiringExactlyAtTheThreshold() {
        IntegrationConnection onTheEdge = connections.save(webexConnection("edge", ONE_HOUR));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(ONE_HOUR), 10))
                .extracting(IntegrationConnection::id)
                .containsExactly(onTheEdge.id());
    }

    /**
     * 한 칸 뒤는 밖이다. DB가 가진 가장 작은 눈금이 마이크로초이므로 이것이 "범위 밖"의 최소 단위다 —
     * 이보다 작은 차이는 아래 {@code pullsAnExpiryBackOntoTheThreshold...}가 보여 주듯 사라진다.
     */
    @Test
    void excludesAConnectionExpiringOneMicrosecondAfterTheThreshold() {
        connections.save(webexConnection("just-outside", ONE_HOUR.plusNanos(1_000)));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(ONE_HOUR), 10))
                .isEmpty();
    }

    /**
     * 이 질의에는 하한이 없다. 배치가 며칠 멈춰 있었다면 이미 만료된 토큰이 쌓여 있고, 그것들이야말로
     * 가장 먼저 손대야 할 대상이다. 하한을 슬쩍 넣으면 그 연동들이 영원히 안 잡힌다.
     */
    @Test
    void includesAConnectionWhoseTokenExpiredLongAgo() {
        IntegrationConnection stale = connections.save(webexConnection("stale", Duration.ofDays(-30)));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(ONE_HOUR), 10))
                .extracting(IntegrationConnection::id)
                .containsExactly(stale.id());
    }

    /**
     * 상한이 0인 회차. 배치가 남은 처리량을 계산해서 넘기면 0이 나올 수 있고, 그때 "제한 없음"으로
     * 뒤집히면 한 회차가 연동 전체를 집어 든다. {@code Limit.of(0)}은 그런 뜻이 아니다.
     */
    @Test
    void returnsNothingWhenTheLimitIsZero() {
        connections.save(webexConnection("soon", ONE_HOUR));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofHours(6)), 0))
                .isEmpty();
    }

    /**
     * 만료가 똑같은 두 연동. 정렬 기준이 {@code access_token_expires_at} 하나뿐이라 <b>둘 사이의 순서를
     * 정하는 기준이 없다.</b> 상한이 하나면 어느 쪽이 잡힐지는 실행 계획에 달렸고, 늘 같은 쪽이 잡히면
     * 나머지 하나는 만료될 때까지 굶는다.
     */
    @Test
    void takesOnlyOneOfTwoConnectionsThatExpireAtTheSameInstant() {
        IntegrationConnection first = connections.save(webexConnection("tie-1", ONE_HOUR));
        IntegrationConnection second = connections.save(webexConnection("tie-2", ONE_HOUR));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofHours(6)), 1))
                .as("상한이 하나면 하나만 나온다 — 어느 쪽인지는 이 질의가 약속하지 않는다")
                .hasSize(1);
        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofHours(6)), 10))
                .extracting(IntegrationConnection::id)
                .containsExactlyInAnyOrder(first.id(), second.id());
    }

    /**
     * 만료가 없는 토큰만 있는 상태. {@code NULL <= ?}가 참이 아니라는 성질 하나로 빠지므로, 조건을
     * 손으로 쓰지 않았다는 사실이 결과로만 드러난다 — 인메모리 대역이 이 규칙을 잃어버려도 도메인
     * 테스트는 초록색을 유지한다.
     */
    @Test
    void returnsNothingWhenEveryTokenHasNoExpiry() {
        connections.save(webexConnection("forever-1", null));
        connections.save(webexConnection("forever-2", null));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(Duration.ofDays(3650)), 10))
                .isEmpty();
    }

    /**
     * <b>DB 눈금보다 촘촘한 차이는 판정에 쓸 수 없다.</b> 임계값보다 400ns 뒤에 만료되는 토큰은
     * 마이크로초 격자에 접히면서 임계값과 같아지고 등호 경계 안으로 들어온다.
     *
     * <p>결함이 아니라 {@code TIMESTAMPTZ}의 계약이다 — 갱신이 눈금 하나만큼 이를 뿐 잃는 것은
     * 없다. 여기 적어 두는 이유는 <b>인메모리 대역에서는 나노초가 그대로 남아 정확히 빠지기</b>
     * 때문이다. 시각 동등이나 1µs 미만 경계를 계약으로 삼으면 두 구현이 갈린다.
     */
    @Test
    void cannotTellAnExpiryApartFromTheThresholdBelowTheMicrosecondGrid() {
        connections.save(webexConnection("nanos", ONE_HOUR.plusNanos(400)));

        assertThat(connections.findConnectedExpiringBefore(NOW.plus(ONE_HOUR), 10))
                .as("1µs 미만 차이는 격자에서 사라져 임계값과 구별되지 않는다")
                .hasSize(1);
    }

    /**
     * 목록 순서는 {@code connected_at} 오름차순이다. DB의 눈금이 마이크로초라 그보다 촘촘하게 붙은
     * 두 연동은 같은 시각이 되고, 그러면 순서를 정할 두 번째 기준이 없어 목록이 요청마다 뒤바뀔 수
     * 있다. 여기서는 눈금 하나만큼 떨어진 경우가 제대로 서는지를 고정한다.
     */
    @Test
    void ordersTheUserListByConnectedAtDownToTheMicrosecond() {
        IntegrationConnection earlier = connections.save(webexConnectionAt("earlier", NOW));
        IntegrationConnection later = connections.save(webexConnectionAt("later", NOW.plusNanos(1_000)));

        assertThat(connections.findAllByUserId(userId))
                .extracting(IntegrationConnection::id)
                .containsExactly(earlier.id(), later.id());
    }

    /**
     * 유니크는 {@code (user_id, provider_key, external_account_id)}이고 마지막 칸은 대소문자를
     * 구분한다. 제공자가 계정 id의 표기를 바꿔 보내면 갈아 끼워져야 할 연동이 새 행으로 늘어나고,
     * 사용자 목록에 같은 계정이 두 줄로 뜬다.
     */
    @Test
    void keepsTwoAccountsWhoseExternalIdsDifferOnlyInCase() {
        IntegrationConnection upper = connections.save(webexAccount("T1:U1"));
        IntegrationConnection lower = connections.save(webexAccount("t1:u1"));

        assertThat(connections.findAllByUserId(userId))
                .extracting(IntegrationConnection::id)
                .containsExactlyInAnyOrder(upper.id(), lower.id());
        assertThat(connections.findByUserIdAndProviderKeyAndExternalAccountId(userId, "webex", "t1:u1"))
                .get()
                .extracting(IntegrationConnection::id)
                .isEqualTo(lower.id());
    }

    /**
     * 공백도 같다. {@code VARCHAR} 비교는 짧은 쪽을 공백으로 채워 맞추지 않으므로 뒤에 붙은 공백 하나가
     * 다른 계정을 만든다. 웹훅이 주인을 되찾을 때 쓰는 열쇠가 이 값이라, 어긋나면 그 계정의 메시지가
     * 전부 주인 없는 것이 된다.
     */
    @Test
    void keepsTwoAccountsWhoseExternalIdsDifferOnlyByATrailingSpace() {
        connections.save(webexAccount("T1:U1"));
        IntegrationConnection padded = connections.save(webexAccount("T1:U1 "));

        assertThat(connections.findAllByProviderKeyAndExternalAccountId("webex", "T1:U1 "))
                .extracting(IntegrationConnection::id)
                .containsExactly(padded.id());
        assertThat(connections.findAllByProviderKeyAndExternalAccountId("webex", "T1:U1"))
                .as("공백이 붙은 행은 붙지 않은 조회에 걸리지 않는다")
                .hasSize(1);
    }

    private IntegrationConnection webexConnection(String name, Duration accessTokenLife) {
        return webexConnectionAt(name, NOW, accessTokenLife);
    }

    private IntegrationConnection webexConnectionAt(String name, Instant connectedAt) {
        return webexConnectionAt(name, connectedAt, ONE_HOUR);
    }

    private IntegrationConnection webexConnectionAt(String name, Instant connectedAt, Duration accessTokenLife) {
        return IntegrationConnection.connect(
                userId,
                "webex",
                new IntegrationIdentity(name, null, null),
                new IntegrationTokens("access-" + name, "refresh-" + name, accessTokenLife, Duration.ofDays(90)),
                connectedAt);
    }

    private IntegrationConnection webexAccount(String externalAccountId) {
        return IntegrationConnection.connect(
                userId,
                "webex",
                new IntegrationIdentity(externalAccountId, null, null),
                new IntegrationTokens("access-1", "refresh-1", ONE_HOUR, Duration.ofDays(90)),
                NOW);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }

    /** 눈으로 확인할 수 있는 변환. 이 테스트는 암호화 자체를 보지 않으므로 가장 단순한 대역을 끼운다. */
    private static final class ReversingCipher implements SecretCipher {

        @Override
        public EncryptedSecret encrypt(String plaintext) {
            return new EncryptedSecret(
                    new byte[] {1, 2, 3},
                    new StringBuilder(plaintext).reverse().toString().getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public String decrypt(EncryptedSecret secret) {
            return new StringBuilder(new String(secret.ciphertext(), StandardCharsets.UTF_8))
                    .reverse()
                    .toString();
        }
    }
}

package com.jaeychoi.omnime.infrastructure.push;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * APNs가 인증 토큰에 거는 두 벽을 고정한다. 20분보다 자주 갱신하면
 * {@code TooManyProviderTokenUpdates}로, 한 시간이 지나면 {@code ExpiredProviderToken}으로 거절당한다.
 * 둘 다 요청이 나가야 알 수 있는 실패라 여기서 잡지 못하면 운영에서 잡는다.
 */
class ApnsProviderTokenTest {

    private static final Instant START = Instant.parse("2026-08-31T00:00:00Z");
    private static final Duration REFRESH_INTERVAL = Duration.ofMinutes(50);
    private static final String KEY_ID = "ABC1234DEF";
    private static final String TEAM_ID = "TEAM123456";

    private final ObjectMapper json = new ObjectMapper();
    private final KeyPair keyPair = EcKeyPairFixture.generate();
    private final MutableClock clock = new MutableClock(START);
    private final ApnsProviderToken providerToken = providerToken(REFRESH_INTERVAL);

    @Test
    void reusesTheSameTokenInsideTheRefreshWindow() {
        String first = providerToken.value();

        clock.advance(REFRESH_INTERVAL.minusMinutes(1));

        assertThat(providerToken.value()).isEqualTo(first);
    }

    @Test
    void signsANewTokenOnceTheWindowHasPassed() throws Exception {
        String first = providerToken.value();

        clock.advance(REFRESH_INTERVAL);
        String second = providerToken.value();

        assertThat(second).isNotEqualTo(first);
        assertThat(claimsOf(second).get("iat").asLong())
                .isEqualTo(START.plus(REFRESH_INTERVAL).getEpochSecond());
    }

    /** APNs가 만료라고 답하면 창이 남았다는 우리 계산보다 그 판정이 우선이다. */
    @Test
    void signsAgainAfterBeingInvalidated() {
        String first = providerToken.value();

        providerToken.invalidate();

        assertThat(providerToken.value()).isNotEqualTo(first);
    }

    @Test
    void refusesARefreshIntervalThatSitsOnEitherApnsWall() {
        assertThatThrownBy(() -> providerToken(Duration.ofMinutes(20))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> providerToken(Duration.ofMinutes(60))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> providerToken(Duration.ofMinutes(5))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void putsTheKeyIdInTheHeaderAndTheTeamIdInTheClaims() throws Exception {
        String token = providerToken.value();

        assertThat(headerOf(token).get("alg").asText()).isEqualTo("ES256");
        assertThat(headerOf(token).get("kid").asText()).isEqualTo(KEY_ID);
        assertThat(claimsOf(token).get("iss").asText()).isEqualTo(TEAM_ID);
        assertThat(claimsOf(token).get("iat").asLong()).isEqualTo(START.getEpochSecond());
    }

    /**
     * JWS가 요구하는 서명은 {@code r‖s} 64바이트다. JDK 기본 {@code SHA256withECDSA}가 내놓는 DER
     * 서명을 그대로 실으면 길이만 그럴듯하고 Apple만 거절한다 — 여기서 공개키로 직접 검증해 그 차이를
     * 잡는다.
     */
    @Test
    void signsInTheRawFormatJwsRequires() throws Exception {
        String token = providerToken.value();

        assertThat(Base64.getUrlDecoder().decode(token.split("\\.")[2])).hasSize(64);
        assertThat(verifies(token)).isTrue();
    }

    private boolean verifies(String token) throws Exception {
        String[] parts = token.split("\\.");
        Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(keyPair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(UTF_8));
        return verifier.verify(Base64.getUrlDecoder().decode(parts[2]));
    }

    /**
     * 개발 기기에는 받아 둔 {@code .p8}가 파일로 있다. 그 경로를 그대로 적을 수 있어야 한다 — 여러 줄
     * PEM을 {@code .env} 한 줄에 밀어 넣는 과정에서 줄바꿈이 깨지는 것이 흔한 실패다.
     */
    @Test
    void readsTheKeyFromTheFileTheSettingPointsAt(@TempDir Path directory) throws Exception {
        Path keyFile = Files.writeString(directory.resolve("AuthKey_ABC1234DEF.p8"), EcKeyPairFixture.toPem(keyPair));

        ApnsProviderToken fromFile =
                new ApnsProviderToken(keyFile.toString(), KEY_ID, TEAM_ID, REFRESH_INTERVAL, clock, json);

        // ECDSA 서명은 매번 달라진다. 같은 키를 읽었다는 것은 같은 공개키로 검증되는지로 확인한다.
        assertThat(verifies(fromFile.value())).isTrue();
    }

    /** 경로를 잘못 적으면 그 문자열이 키로 읽히고, 키가 아니므로 기동에서 걸린다. 조용히 넘어가지 않는다. */
    @Test
    void refusesAPathThatPointsAtNothing(@TempDir Path directory) {
        String missing = directory.resolve("AuthKey_MISSING.p8").toString();

        assertThatThrownBy(() -> new ApnsProviderToken(missing, KEY_ID, TEAM_ID, REFRESH_INTERVAL, clock, json))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PKCS#8");
    }

    private ApnsProviderToken providerToken(Duration refreshInterval) {
        return new ApnsProviderToken(EcKeyPairFixture.toPem(keyPair), KEY_ID, TEAM_ID, refreshInterval, clock, json);
    }

    private JsonNode headerOf(String token) throws Exception {
        return json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[0]));
    }

    private JsonNode claimsOf(String token) throws Exception {
        return json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
    }
}

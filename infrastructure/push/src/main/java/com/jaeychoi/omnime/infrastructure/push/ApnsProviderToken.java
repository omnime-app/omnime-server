package com.jaeychoi.omnime.infrastructure.push;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * APNs 인증 토큰(provider token)을 만들어 재사용한다. ES256으로 서명한 JWT다.
 *
 * <p><b>매 요청마다 새로 만들면 안 된다.</b> APNs는 같은 키로 20분보다 자주 갱신된 토큰을
 * {@code TooManyProviderTokenUpdates}로 거절하고, 한 시간이 지난 토큰은 {@code ExpiredProviderToken}으로
 * 거절한다. 유효 창은 (20분, 60분)이고, 그 안의 값 하나를 골라 그 간격으로만 다시 서명한다.
 *
 * <p>서명 알고리즘 이름에 {@code inP1363Format}이 붙은 이유: JDK 기본 {@code SHA256withECDSA}는 DER로
 * 감싼 서명을 내놓는데 JWS가 요구하는 것은 {@code r‖s} 64바이트 원본이다. 그대로 쓰면 컴파일도 되고
 * 테스트에서 길이만 보면 그럴듯하지만 Apple만 거절한다.
 *
 * <p>토큰 문자열도 개인키도 로그에 남기지 않는다. 인증 토큰 하나면 우리 앱 앞으로 아무 푸시나 보낼 수
 * 있다.
 */
final class ApnsProviderToken {

    private static final Duration MINIMUM_REFRESH_INTERVAL = Duration.ofMinutes(20);
    private static final Duration MAXIMUM_REFRESH_INTERVAL = Duration.ofMinutes(60);

    private static final String SIGNATURE_ALGORITHM = "SHA256withECDSAinP1363Format";
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();

    private final PrivateKey privateKey;
    private final String keyId;
    private final String teamId;
    private final Duration refreshInterval;
    private final Clock clock;
    private final ObjectMapper json;

    private String cached;
    private Instant issuedAt;

    ApnsProviderToken(
            String privateKey, String keyId, String teamId, Duration refreshInterval, Clock clock, ObjectMapper json) {
        if (refreshInterval.compareTo(MINIMUM_REFRESH_INTERVAL) <= 0
                || refreshInterval.compareTo(MAXIMUM_REFRESH_INTERVAL) >= 0) {
            throw new IllegalArgumentException(
                    "APNs provider token refresh interval must be between 20 and 60 minutes exclusive, but was "
                            + refreshInterval);
        }
        this.privateKey = readPrivateKey(privateKey);
        this.keyId = keyId;
        this.teamId = teamId;
        this.refreshInterval = refreshInterval;
        this.clock = clock;
        this.json = json;
    }

    /** 창 안이면 같은 문자열을 그대로 돌려준다. */
    synchronized String value() {
        Instant now = clock.instant();
        if (cached == null || !now.isBefore(issuedAt.plus(refreshInterval))) {
            cached = sign(now);
            issuedAt = now;
        }
        return cached;
    }

    /**
     * APNs가 그 토큰을 만료로 거절했을 때 버린다. 시계가 어긋났거나 키를 교체한 경우이고, 창이 남았다는
     * 우리 계산보다 제공자의 판정이 우선이다.
     */
    synchronized void invalidate() {
        cached = null;
        issuedAt = null;
    }

    private String sign(Instant now) {
        String signingInput = encode(header()) + "." + encode(claims(now));
        try {
            Signature signature = Signature.getInstance(SIGNATURE_ALGORITHM);
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            return signingInput + "." + BASE64_URL.encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            // 예외 메시지에 키가 실리지 않는다. 서명 실패 사실만 올린다.
            throw new IllegalStateException("Failed to sign the APNs provider token", e);
        }
    }

    private ObjectNode header() {
        ObjectNode header = json.createObjectNode();
        header.put("alg", "ES256");
        header.put("kid", keyId);
        return header;
    }

    /** APNs가 보는 클레임은 발급자(팀)와 발급 시각 둘뿐이다. {@code exp}는 넣지 않는다 — 수명은 APNs가 정한다. */
    private ObjectNode claims(Instant now) {
        ObjectNode claims = json.createObjectNode();
        claims.put("iss", teamId);
        claims.put("iat", now.getEpochSecond());
        return claims;
    }

    private String encode(ObjectNode node) {
        try {
            return BASE64_URL.encodeToString(json.writeValueAsBytes(node));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to encode the APNs provider token", e);
        }
    }

    /**
     * {@code .p8}는 PKCS#8 PEM이다. 환경변수로 넣으면 줄바꿈이 {@code \n} 두 글자로 들어오는 경우가
     * 흔해서 그것도 받는다. 실패해도 키 내용은 남기지 않는다.
     */
    private static PrivateKey readPrivateKey(String privateKey) {
        String base64 = contentOf(privateKey)
                .replace("\\n", "\n")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] encoded = Base64.getDecoder().decode(base64);
            return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(encoded));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("APNs private key is not a readable PKCS#8 EC key (.p8)", e);
        }
    }

    /**
     * 설정값은 키의 내용일 수도, 키 파일의 경로일 수도 있다. 두는 자리가 환경마다 다르기 때문이다 —
     * 손에 {@code .p8} 파일이 있는 개발 기기에서는 그것을 가리키는 편이 낫고, 파일을 둘 자리가 마땅치
     * 않은 배포 환경에서는 내용을 환경변수에 담는다.
     *
     * <p>둘을 가르는 기준은 <b>읽을 수 있는 파일이 실제로 거기 있는지</b> 하나뿐이다. 키 내용은 200자가
     * 넘고 줄바꿈을 품고 있어 그런 파일과 겹치지 않는다. 경로를 잘못 적으면 파일이 없으니 내용으로
     * 읽히고, 곧바로 "읽을 수 없는 키"로 걸린다.
     *
     * <p>상대 경로는 프로세스의 작업 디렉터리를 기준으로 푼다.
     */
    private static String contentOf(String privateKey) {
        Path path;
        try {
            path = Path.of(privateKey);
        } catch (InvalidPathException e) {
            return privateKey;
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            return privateKey;
        }
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            // 경로는 비밀이 아니다. 어느 파일을 못 읽었는지 말해 준다.
            throw new IllegalStateException("Failed to read the APNs private key file at " + path, e);
        }
    }
}

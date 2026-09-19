package com.jaeychoi.omnime.infrastructure.appstore;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Set;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.apple.itunes.storekit.model.Environment;
import com.apple.itunes.storekit.verification.SignedDataVerifier;
import com.jaeychoi.omnime.domain.billing.purchase.StoreTransactionVerifier;

import lombok.extern.slf4j.Slf4j;

/**
 * App Store 거래 검증기를 배선한다.
 *
 * <p>믿는 뿌리는 <b>저장소에 넣어 둔 Apple Root CA - G3 하나</b>다(apple.com/certificateauthority에서 받은
 * 공개 인증서, SHA-256 63:34:3A:BF…:91:79). 실행 중에 내려받지 않는다 — 받는 경로가 곧 믿는 대상을 바꿀
 * 수 있는 경로가 된다.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(AppStoreProperties.class)
public class AppStoreConfiguration {

    private static final String ROOT_CERTIFICATE = "/appstore/AppleRootCA-G3.cer";

    @Bean
    StoreTransactionVerifier storeTransactionVerifier(AppStoreProperties properties) {
        SignedDataVerifier sandbox = verifier(properties, Environment.SANDBOX, null);
        if (properties.appAppleId() == null) {
            log.warn("App Store app id is not configured; only sandbox (TestFlight) transactions will be accepted");
            return new AppStoreTransactionVerifier(null, sandbox);
        }
        return new AppStoreTransactionVerifier(
                verifier(properties, Environment.PRODUCTION, properties.appAppleId()), sandbox);
    }

    private static SignedDataVerifier verifier(
            AppStoreProperties properties, Environment environment, Long appAppleId) {
        return new SignedDataVerifier(
                Set.of(rootCertificate()), properties.bundleId(), appAppleId, environment, properties.onlineChecks());
    }

    private static InputStream rootCertificate() {
        InputStream stream = AppStoreConfiguration.class.getResourceAsStream(ROOT_CERTIFICATE);
        if (stream == null) {
            throw new UncheckedIOException(new IOException("missing " + ROOT_CERTIFICATE));
        }
        return stream;
    }
}

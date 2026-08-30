package com.jaeychoi.omnime.domain.user.consent;

import java.time.Instant;
import java.util.UUID;

/**
 * 약관 동의 이력 한 행. 법적으로 동의 시각과(버전이 있는 항목은) 동의한 버전을 남겨야 하므로 덮어쓰지
 * 않고 append한다 — 철회했다가 다시 동의한 이력도 그대로 남는다.
 *
 * <p>{@code policyVersion}은 {@link ConsentType#TERMS_OF_SERVICE}와 {@link ConsentType#PRIVACY_POLICY}만
 * 갖는다. {@link ConsentType#AGE_14_OVER}와 {@link ConsentType#MARKETING}은 버전이 없어 항상
 * {@code null}이다.
 */
public record UserConsent(UUID userId, ConsentType type, boolean agreed, String policyVersion, Instant agreedAt) {}

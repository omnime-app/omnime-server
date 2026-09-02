package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;
import com.jaeychoi.omnime.support.common.UuidV7;

@Entity
@Table(name = "user_consents")
class UserConsentEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ConsentType type;

    @Column(nullable = false)
    private boolean agreed;

    @Column(name = "policy_version")
    private String policyVersion;

    @Column(name = "agreed_at", nullable = false)
    private Instant agreedAt;

    protected UserConsentEntity() {}

    private UserConsentEntity(
            UUID id, UUID userId, ConsentType type, boolean agreed, String policyVersion, Instant agreedAt) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.agreed = agreed;
        this.policyVersion = policyVersion;
        this.agreedAt = agreedAt;
    }

    /** 동의 이력은 append 전용이라 저장할 때마다 새 id를 발급한다. 도메인 record는 id를 모른다. */
    static UserConsentEntity from(UserConsent consent) {
        return new UserConsentEntity(
                UuidV7.generate(),
                consent.userId(),
                consent.type(),
                consent.agreed(),
                consent.policyVersion(),
                // DB 눈금은 마이크로초다. 그대로 넘기면 저장이 돌려준 값과 다시 읽은 값이 갈린다 —
                // 심는 쪽에서 접어 두 값을 같게 만든다. 내림인 이유는 동의 시각이 실제보다 뒤로
                // 밀려서는 안 되기 때문이다.
                consent.agreedAt().truncatedTo(ChronoUnit.MICROS));
    }

    UserConsent toDomain() {
        return new UserConsent(userId, type, agreed, policyVersion, agreedAt);
    }
}

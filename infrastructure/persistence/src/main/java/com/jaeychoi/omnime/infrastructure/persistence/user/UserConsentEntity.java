package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;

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
                UUID.randomUUID(),
                consent.userId(),
                consent.type(),
                consent.agreed(),
                consent.policyVersion(),
                consent.agreedAt());
    }

    UserConsent toDomain() {
        return new UserConsent(userId, type, agreed, policyVersion, agreedAt);
    }
}

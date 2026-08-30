package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;

@Entity
@Table(name = "social_identities")
class SocialIdentityEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SocialProvider provider;

    @Column(nullable = false)
    private String subject;

    private String email;

    @Column(name = "created_at", insertable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected SocialIdentityEntity() {}

    private SocialIdentityEntity(UUID id, UUID userId, SocialProvider provider, String subject, String email) {
        this.id = id;
        this.userId = userId;
        this.provider = provider;
        this.subject = subject;
        this.email = email;
    }

    SocialIdentity toDomain() {
        return new SocialIdentity(id, userId, provider, subject, email);
    }

    static SocialIdentityEntity from(SocialIdentity identity) {
        return new SocialIdentityEntity(
                identity.id(), identity.userId(), identity.provider(), identity.subject(), identity.email());
    }

    UUID userId() {
        return userId;
    }

    SocialProvider provider() {
        return provider;
    }
}

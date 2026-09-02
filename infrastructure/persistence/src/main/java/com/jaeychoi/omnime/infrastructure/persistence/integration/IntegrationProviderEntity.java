package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.net.URI;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;

@Entity
@Table(name = "integration_providers")
class IntegrationProviderEntity {

    @Id
    @Column(name = "provider_key")
    private String providerKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IntegrationProviderKind kind;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(nullable = false)
    private boolean available;

    @Column(name = "consent_notice")
    private String consentNotice;

    @Column(name = "requirement_notice")
    private String requirementNotice;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected IntegrationProviderEntity() {}

    IntegrationProvider toDomain() {
        return new IntegrationProvider(
                providerKey,
                kind,
                displayName,
                logoUrl == null || logoUrl.isBlank() ? null : URI.create(logoUrl),
                available,
                consentNotice,
                requirementNotice,
                sortOrder);
    }
}

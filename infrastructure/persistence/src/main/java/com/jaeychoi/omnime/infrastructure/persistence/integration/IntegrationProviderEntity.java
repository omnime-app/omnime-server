package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.net.URI;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;

@Entity
@Table(name = "integration_providers")
class IntegrationProviderEntity {

    @Id
    @Column(name = "provider_key")
    private String providerKey;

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
                displayName,
                logoUrl == null ? null : URI.create(logoUrl),
                available,
                consentNotice,
                requirementNotice,
                sortOrder);
    }
}

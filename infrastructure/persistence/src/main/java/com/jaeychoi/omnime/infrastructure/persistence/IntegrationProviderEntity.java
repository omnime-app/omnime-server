package com.jaeychoi.omnime.infrastructure.persistence;

import java.net.URI;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.integration.IntegrationProvider;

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

    @Column(name = "supports_multiple", nullable = false)
    private boolean supportsMultiple;

    @Column(name = "consent_notice")
    private String consentNotice;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected IntegrationProviderEntity() {}

    IntegrationProvider toDomain() {
        return new IntegrationProvider(
                providerKey,
                displayName,
                logoUrl == null ? null : URI.create(logoUrl),
                available,
                supportsMultiple,
                consentNotice,
                sortOrder);
    }
}

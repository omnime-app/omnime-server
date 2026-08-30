package com.jaeychoi.omnime.domain.integration.provider;

import java.util.List;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class ListIntegrationProviders {

    private final IntegrationProviderRepository providers;

    public List<IntegrationProvider> list() {
        return providers.findAll();
    }
}

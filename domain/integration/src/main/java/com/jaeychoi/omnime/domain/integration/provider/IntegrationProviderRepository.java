package com.jaeychoi.omnime.domain.integration.provider;

import java.util.List;
import java.util.Optional;

public interface IntegrationProviderRepository {

    /** {@code sortOrder} 오름차순. 목록 순서는 서버가 정한다. */
    List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind);

    Optional<IntegrationProvider> findByKey(String key);
}

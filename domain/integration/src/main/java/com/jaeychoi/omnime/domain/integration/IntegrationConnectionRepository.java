package com.jaeychoi.omnime.domain.integration;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationConnectionRepository {

    /** 연결한 순서대로 반환한다. */
    List<IntegrationConnection> findAllByUserId(UUID userId);

    /** 소유자까지 함께 확인한다. 다른 사용자의 연동이면 빈 값이다. */
    Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 같은 계정을 다시 연동했는지 본다. {@code providerKey}만으로 찾으면 Slack에서 두 번째 워크스페이스가
     * 첫 번째를 덮어쓴다 — 토큰이 워크스페이스마다 따로이므로 다른 계정은 다른 연동이다.
     */
    Optional<IntegrationConnection> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId);

    IntegrationConnection save(IntegrationConnection connection);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}

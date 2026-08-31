package com.jaeychoi.omnime.domain.integration.connection;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IntegrationConnectionRepository {

    /** 연결한 순서대로 반환한다. */
    List<IntegrationConnection> findAllByUserId(UUID userId);

    /** 소유자까지 함께 확인한다. 다른 사용자의 연동이면 빈 값이다. */
    Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId);

    /**
     * 사용자를 모르는 채 연결 하나를 찾는다. 로그인 토큰이 없는 경로 — 수신과 선별 워커 — 만 쓴다.
     * 사용자가 부르는 경로는 반드시 {@link #findByIdAndUserId}를 써서 남의 연결에 닿지 못하게 한다.
     */
    Optional<IntegrationConnection> findById(UUID id);

    /**
     * 같은 계정을 다시 연동했는지 본다. {@code providerKey}만으로 찾으면 Slack에서 두 번째 워크스페이스가
     * 첫 번째를 덮어쓴다 — 토큰이 워크스페이스마다 따로이므로 다른 계정은 다른 연동이다.
     */
    Optional<IntegrationConnection> findByUserIdAndProviderKeyAndExternalAccountId(
            UUID userId, String providerKey, String externalAccountId);

    /**
     * 웹훅으로 들어온 이벤트의 주인을 찾는다. 그 요청에는 로그인 토큰이 없어 사용자를 먼저 알 수 없고,
     * 이벤트가 말해 주는 것은 제공자 쪽 계정뿐이다.
     *
     * <p>목록을 돌려주는 이유는 같은 외부 계정을 두 사용자가 각각 연동할 수 있기 때문이다. 하나만
     * 골라 주면 나머지 사용자의 대화방은 이유 없이 조용히 비어 있게 된다.
     */
    List<IntegrationConnection> findAllByProviderKeyAndExternalAccountId(String providerKey, String externalAccountId);

    IntegrationConnection save(IntegrationConnection connection);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}

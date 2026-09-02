package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Instant;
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

    /**
     * 곧 갱신이 필요해지는 연동을 {@code limit}개까지, 만료가 이른 순서로 찾는다.
     * {@link TouchIntegrationConnections}가 미리 훑을 대상을 고르는 데만 쓴다.
     *
     * <p>규칙이 셋이고 구현마다 어긋나면 안 된다.
     *
     * <ul>
     *   <li>저장된 상태가 {@code CONNECTED}인 것만. 이미 재동의가 필요한 연동은 다시 두들겨도
     *       달라지는 것이 없고, 제공자에게 소용없는 요청만 남는다
     *   <li>{@code accessTokenExpiresAt}이 있고 {@code threshold} 이하인 것만. 만료가 없는 토큰은
     *       갱신할 이유가 없다
     *   <li>만료가 이른 것부터. 상한에 걸려 잘리는 쪽은 언제나 덜 급한 연동이어야 한다
     * </ul>
     *
     * <p>전량을 훑지 않는다. 이 질의는 주기적으로 돌고, 대상이 아닌 연동이 늘어난다고 해서 한 회차가
     * 무거워지면 안 된다.
     */
    List<IntegrationConnection> findConnectedExpiringBefore(Instant threshold, int limit);

    /**
     * 이 연동의 토큰을 <b>지금 갈아 끼울 권리</b>를 집는다. 집었으면 {@code true}, 남이 이미 들고
     * 있으면 {@code false}다.
     *
     * <p>회전형 리프레시 토큰에서 갱신이 겹치면 낭비가 아니라 손실이다. 둘이 같은 리프레시 토큰을
     * 들고 나가면 늦게 도착한 쪽은 이미 회전된 토큰을 쓰게 되어 반드시 거절당하고, 그 거절이
     * <b>멀쩡한 연동을 재동의 상태로 떨어뜨린다.</b>
     *
     * <p><b>판정은 DB가 한다.</b> 읽고 나서 비었으면 쓰는 식으로는 동시에 들어온 둘이 검사를 모두
     * 통과한다 — {@code interpretation_jobs}의 선점과 같은 이유로 같은 모양이다.
     *
     * <p>푸는 일은 시각이 한다. 잡은 쪽이 죽어도 {@code claimedUntil}이 지나면 다음 회차가 다시
     * 집으므로, 명시적으로 놓아 주는 경로를 두지 않는다.
     */
    boolean claimForRefresh(UUID id, Instant claimedUntil, Instant now);

    IntegrationConnection save(IntegrationConnection connection);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}

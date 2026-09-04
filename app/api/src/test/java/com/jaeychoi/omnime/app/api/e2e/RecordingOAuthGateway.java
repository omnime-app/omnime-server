package com.jaeychoi.omnime.app.api.e2e;

import java.net.URI;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;

/**
 * {@link IntegrationOAuthGateway} 자리에 끼워 넣는 기록용 대역. <b>제공자에게 실제 요청을 보내지
 * 않는다</b> — 탈퇴 정리가 어느 연동의 토큰을 폐기하려 했는지만 적어 둔다.
 *
 * <p>폐기만 흉내 내는 것이 아니라 나머지도 함께 막는다. 실제 어댑터는 설정된 제공자 주소로 곧바로
 * 나가므로, 하나만 덮어 두면 남은 경로가 시험 도중에 밖으로 나갈 수 있다.
 */
final class RecordingOAuthGateway implements IntegrationOAuthGateway {

    private final List<String> revoked = new CopyOnWriteArrayList<>();

    @Override
    public URI authorizeUrl(String providerKey, String state) {
        throw new UnsupportedOperationException("This test never starts an OAuth authorization");
    }

    @Override
    public IntegrationTokens exchangeCode(String providerKey, String code) {
        throw new UnsupportedOperationException("This test never connects an integration through OAuth");
    }

    @Override
    public IntegrationTokens refresh(String providerKey, String refreshToken) {
        throw new UnsupportedOperationException("This test never refreshes an integration token");
    }

    @Override
    public void revoke(String providerKey, String accessToken) {
        revoked.add(providerKey + ":" + accessToken);
    }

    List<String> revoked() {
        return List.copyOf(revoked);
    }

    void clear() {
        revoked.clear();
    }
}

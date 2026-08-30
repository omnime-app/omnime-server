package com.jaeychoi.omnime.domain.integration.connection;

/**
 * 연동이 지금 쓸 수 있는 상태인지.
 *
 * <p>둘을 구분하지 않으면 사용자는 연동이 왜 조용히 멈췄는지 알 수 없다. 리프레시 토큰이 만료됐거나
 * 제공자가 갱신을 거절하면 {@link #NEEDS_RECONSENT}로 남겨 다시 연결하라고 보여 준다.
 */
public enum IntegrationConnectionStatus {
    CONNECTED,
    NEEDS_RECONSENT
}

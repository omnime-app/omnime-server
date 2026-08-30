package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Duration;
import java.time.Instant;

/**
 * 토큰 엔드포인트가 돌려준 것.
 *
 * <p>수명을 상수로 박지 않는다. 제공자 문서가 "일반적으로 14일/90일"이라고 말하면서도 응답값을 쓰라고
 * 하고 있으므로, 만료 시각은 언제나 이 응답에서 계산한다.
 *
 * <p>{@code refreshToken}은 갱신 응답에서 비어 있을 수 있다.
 * 둘 다 없음은 {@code null}이 아니라 비어 있는 값으로 다루지 않고 호출자가 명시적으로 판단한다.
 *
 * <p>{@code expiresIn}도 비어 있을 수 있다. 만료 시각을 주지 않는 제공자가 있고, 그것은 응답이 잘못된
 * 것이 아니라 <b>만료가 없다</b>는 뜻이다 — Slack은 token rotation을 켜지 않는 한 {@code expires_in}을
 * 주지 않고, 그렇게 받은 토큰은 폐기하기 전까지 살아 있다.
 *
 * <p>{@code installation}은 이 인가가 어디에 걸렸는지를 토큰 응답이 함께 알려 준 제공자에게만 있다.
 * 신원은 보통 {@link IntegrationAccountLookup}(별도 호출)에서 오지만 설치 대상은 토큰 응답에만 실려
 * 오므로, 출처가 다른 두 사실을 여기서 만나게 해 유스케이스가 한자리에서 합칠 수 있게 한다.
 * 갱신 응답에는 오지 않는다 — 설치 대상은 처음 동의할 때 정해지고 그 뒤로 바뀌지 않는다.
 */
public record IntegrationTokens(
        String accessToken,
        String refreshToken,
        Duration expiresIn,
        Duration refreshTokenExpiresIn,
        IntegrationInstallation installation) {

    /** 설치 대상이라는 개념이 없는 제공자. 대부분이 여기에 해당하므로 매번 빈 값을 적지 않는다. */
    public IntegrationTokens(
            String accessToken, String refreshToken, Duration expiresIn, Duration refreshTokenExpiresIn) {
        this(accessToken, refreshToken, expiresIn, refreshTokenExpiresIn, null);
    }

    public boolean hasRefreshToken() {
        return refreshToken != null && !refreshToken.isBlank();
    }

    /**
     * 만료가 없는 토큰이면 비어 있다. 임의의 수명을 지어내지 않는다 — 그러면 갱신할 리프레시 토큰도
     * 없는 연동이 갱신 대상이 되고, 결국 멀쩡한 연동이 재동의 상태로 떨어진다.
     */
    public Instant accessTokenExpiresAt(Instant now) {
        return expiresIn == null ? null : now.plus(expiresIn);
    }

    /**
     * 제공자가 리프레시 토큰 수명을 주지 않으면 비어 있다. 문서에 적힌 90일을 대신 넣지 않는다 —
     * 지어낸 만료 시각은 멀쩡한 연동을 재동의 상태로 떨어뜨린다.
     */
    public Instant refreshTokenExpiresAt(Instant now) {
        return refreshTokenExpiresIn == null ? null : now.plus(refreshTokenExpiresIn);
    }
}

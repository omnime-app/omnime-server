package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 액세스 토큰이 죽기 전에 갈아 끼운다.
 *
 * <p>실패를 두 종류로 나눈다. 제공자가 리프레시 토큰 자체를 거절하면({@link
 * IntegrationRefreshRejectedException}) 다시 시도해도 같은 답이므로 연동을 {@code NEEDS_RECONSENT}로
 * 내리고 사용자에게 보여 준다. 타임아웃이나 5xx 같은 일시적 실패는 상태를 건드리지 않고 그대로
 * 올린다 — 제공자가 잠깐 흔들렸을 뿐인데 멀쩡한 연동을 끊어 놓으면 안 된다.
 *
 * <p>만료가 없는 액세스 토큰은 여기 들어오지 않는다. 갱신할 이유가 없으니 제공자를 부르지도 않고
 * 상태를 내리지도 않는다 — Slack처럼 {@code expires_in}을 주지 않는 제공자의 연동은 사용자가 끊기
 * 전까지 그대로 쓴다.
 *
 * <p>연동은 지우지 않는다. 사라진 연동은 사용자에게 아무것도 설명해 주지 못한다.
 *
 * <p><b>거절을 그대로 믿지 않는다.</b> 같은 연동을 둘이 동시에 갈아 끼우면 늦게 도착한 쪽은 이미
 * 회전된 토큰을 들고 가 반드시 거절당한다. 그 거절로 멀쩡한 연동을 내리면 사용자는 아무것도 하지
 * 않았는데 연동이 끊긴다 — 거절을 받으면 다시 읽어, 저장된 토큰이 바뀌었는지로 <b>내 거절인지 남의
 * 성공인지</b>를 가른다.
 */
@RequiredArgsConstructor
public class RefreshIntegrationConnection {

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthGateway oauth;
    private final Duration refreshLeeway;
    private final Clock clock;

    public IntegrationConnection refresh(UUID userId, UUID connectionId) {
        IntegrationConnection connection = connections
                .findByIdAndUserId(connectionId, userId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId));
        return ensureFreshAccessToken(connection);
    }

    /** 이미 신선하면 그대로 돌려준다. 다음 슬라이스(메시지 수집)가 요청 직전에 부를 자리다. */
    public IntegrationConnection ensureFreshAccessToken(IntegrationConnection connection) {
        return ensureFreshAccessToken(connection, refreshLeeway);
    }

    /**
     * 여유 시간을 호출자가 정한다. 요청 경로는 "지금 이 요청이 살아서 도착할까"만 물으므로 짧아도
     * 되지만, 주기적으로 미리 훑는 {@link TouchIntegrationConnections}는 제공자가 몇 시간 흔들려도
     * 만료 전에 다시 시도할 수 있어야 해서 훨씬 길다.
     *
     * <p>판단이 아니라 <b>기준만</b> 밖에서 온다. 재동의와 일시적 실패를 가르는 일은 여기 한 곳에
     * 남는다.
     */
    public IntegrationConnection ensureFreshAccessToken(IntegrationConnection connection, Duration leeway) {
        Instant now = clock.instant();

        if (connection.statusAt(now) == IntegrationConnectionStatus.NEEDS_RECONSENT) {
            markNeedingReconsent(connection);
            throw new IntegrationNeedsReconsentException(connection.id());
        }
        if (!connection.needsRefreshAt(now, leeway)) {
            return connection;
        }
        // 만료가 있는데 갱신할 토큰이 없으면 물어볼 곳이 없다. 빈 값으로 제공자를 부르면 무슨 오류가
        // 오든 원인이 가려지므로, 여기서 재동의로 끝낸다.
        if (!connection.hasRefreshToken()) {
            markNeedingReconsent(connection);
            throw new IntegrationNeedsReconsentException(connection.id());
        }

        try {
            IntegrationTokens tokens = oauth.refresh(connection.providerKey(), connection.refreshToken());
            return connections.save(connection.refreshedWith(tokens, now));
        } catch (IntegrationRefreshRejectedException rejected) {
            return handleRejection(connection);
        }
    }

    /**
     * <b>이 거절이 우리 것이 아닐 수 있다.</b> 같은 연동을 다른 스레드나 다른 인스턴스가 먼저 갈아
     * 끼웠으면, 우리가 들고 나간 리프레시 토큰은 이미 회전된 뒤라 <b>반드시</b> 거절당한다. 그 거절을
     * 그대로 믿고 재동의로 내리면 사용자는 아무것도 하지 않았는데 연동이 끊긴 것을 나중에 발견한다.
     *
     * <p>그래서 다시 읽어 본다. 저장된 리프레시 토큰이 우리가 쓴 것과 다르면 <b>누군가 이미 성공했다는
     * 뜻</b>이고, 그때 답은 그쪽이 남긴 신선한 연동이다.
     *
     * <p>{@link TouchIntegrationConnections}의 선점이 이 겹침을 대부분 막지만 그것만으로는 부족하다 —
     * 선점은 시각으로 풀리고, 요청 경로의 지연 갱신은 선점을 거치지 않는다. <b>막는 것과 틀렸을 때
     * 안전한 것은 다른 일이라 둘 다 필요하다.</b>
     */
    private IntegrationConnection handleRejection(IntegrationConnection used) {
        IntegrationConnection latest = connections
                .findById(used.id())
                // 그 사이에 사용자가 끊었다. 되살리지 않는다 — 저장하면 지운 연동이 되돌아온다.
                .orElseThrow(() -> new IntegrationNeedsReconsentException(used.id()));

        if (latest.status() == IntegrationConnectionStatus.CONNECTED
                && !Objects.equals(used.refreshToken(), latest.refreshToken())) {
            return latest;
        }
        // 읽어 온 쪽에 내린다. 우리가 들고 있던 값은 이미 낡았을 수 있고, 그것으로 덮으면 그 사이의
        // 갱신이 지워진다.
        markNeedingReconsent(latest);
        throw new IntegrationNeedsReconsentException(used.id());
    }

    /**
     * 제공자가 이 토큰을 거절했다. 갱신이 거절된 것과 결말이 같으므로 상태 전이도 같은 자리에서 한다 —
     * 두 곳에서 하면 한쪽만 고쳐지고 사용자는 왜 어떤 경로에서는 재연결 안내가 안 뜨는지 알 수 없다.
     *
     * <p>던질 예외를 돌려준다. 호출자가 {@code throw}를 직접 쓰게 해야 그 자리에서 흐름이 끝난다는 것이
     * 읽힌다.
     */
    public IntegrationNeedsReconsentException reject(IntegrationConnection connection) {
        markNeedingReconsent(connection);
        return new IntegrationNeedsReconsentException(connection.id());
    }

    private void markNeedingReconsent(IntegrationConnection connection) {
        if (connection.status() != IntegrationConnectionStatus.NEEDS_RECONSENT) {
            // TODO(푸시): 여기가 사용자에게 "다시 연결해 주세요"를 알려야 하는 유일한 지점이다. 지금은
            // 앱 목록에 빨간 글씨로만 뜨므로, 앱을 열지 않는 사용자는 연동이 멈춘 줄 모른다. 푸시
            // 인프라가 생기면 이 자리에서 알림을 보낸다.
            connections.save(connection.needingReconsent());
        }
    }
}

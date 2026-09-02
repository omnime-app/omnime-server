package com.jaeychoi.omnime.domain.integration.connection;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 아무도 쓰지 않는 연동의 토큰을 미리 갈아 끼운다.
 *
 * <p>{@link RefreshIntegrationConnection}은 지연 갱신이다 — 그 연동을 실제로 쓰려는 요청이 들어와야
 * 불린다. <b>그래서 조용한 연동은 조용히 죽는다.</b> 메시지가 한동안 들어오지 않는 워크스페이스는
 * 아무도 갱신을 부르지 않고, 그 사이 액세스 토큰이 만료된다. 더 나쁜 것은 리프레시 토큰이다 —
 * 제공자들은 갱신할 때마다 리프레시 토큰을 회전시키고 <b>일정 기간(대개 90일) 쓰이지 않은 것을
 * 폐기</b>한다. 사용자는 자기가 아무것도 하지 않았는데 연동이 끊긴 것을 나중에 발견한다.
 *
 * <p>사용자가 {@link DisconnectIntegration}으로 명시적으로 끊기 전까지 연동은 살아 있어야 한다.
 * 이 유스케이스가 그 약속을 지킨다. 갱신 자체는 {@link RefreshIntegrationConnection}이 하고 여기서는
 * <b>대상을 고르고 하나가 넘어져도 나머지를 계속 세우는 일</b>만 한다 — 재동의와 일시적 실패를
 * 가르는 판단은 저쪽에 이미 정확하게 들어 있고, 두 곳에 두면 한쪽만 고쳐진다.
 *
 * <p>고르는 조건은 {@link IntegrationConnection#needsRefreshAt}과 <b>같은 여유 시간</b>을 쓴다. 창을
 * 넓게 잡고 갱신 판단을 좁게 두면 골라 놓고 아무것도 하지 않는 회차가 돌고, 반대면 만료된 토큰을
 * 지나친다.
 *
 * <p><b>고른 뒤에 하나씩 집는다.</b> 조건에 맞는 연동을 읽는 것만으로는 부족하다 — 주기 워커와
 * 요청 경로의 지연 갱신이, 그리고 인스턴스를 늘리면 워커끼리, 같은 연동을 동시에 집을 수 있다.
 * 회전형 리프레시 토큰에서 그 겹침은 낭비가 아니라 손실이다. 판정은 DB가 한다.
 *
 * <p><b>만료 시각이 없는 토큰은 대상이 아니다.</b> 갱신할 이유가 없기도 하지만, 그런 연동은 리프레시
 * 토큰 회전 문제도 없다 — {@link IntegrationTokens} 문서대로 만료를 주지 않는 제공자(Slack의 기본
 * 발급)는 리프레시 토큰도 함께 주지 않는다. 회전시킬 것이 없으니 미사용 폐기의 대상도 아니고, 그
 * 토큰은 사용자가 끊거나 제공자 쪽에서 폐기할 때까지 살아 있다. 반대로 Slack에서 token rotation을
 * 켜면 {@code expires_in}과 리프레시 토큰이 함께 오므로 그때는 자동으로 여기 들어온다 — 판단 기준을
 * 제공자 이름이 아니라 <b>응답이 만료를 줬는지</b>에 두는 이유다.
 */
@Slf4j
@RequiredArgsConstructor
public class TouchIntegrationConnections {

    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;
    private final Duration refreshLeeway;
    private final int batchSize;
    /**
     * 집은 갱신 권리가 살아 있는 시간. <b>제공자 호출 하나를 덮을 만큼만 짧게</b> 잡는다 — 길게 잡으면
     * 실패한 연동이 그 시간만큼 재시도에서 빠지고, 짧게 잡으면 겹침을 막지 못한다. 주기(10분)보다
     * 짧아야 실패가 다음 회차에 그대로 다시 잡힌다.
     */
    private final Duration refreshClaimTtl;

    private final Clock clock;

    /** 실제로 갈아 끼운 연동 수를 돌려준다. 워커가 로그로 남긴다. */
    public int touch() {
        Instant now = clock.instant();
        List<IntegrationConnection> due = connections.findConnectedExpiringBefore(now.plus(refreshLeeway), batchSize);

        int refreshed = 0;
        for (IntegrationConnection connection : due) {
            // 집지 못했으면 남이 지금 이 연동을 갈아 끼우고 있다. 같은 리프레시 토큰을 들고 뒤따라
            // 나가면 회전된 뒤라 거절당하고, 그 거절이 멀쩡한 연동을 재동의로 떨어뜨린다.
            if (!connections.claimForRefresh(connection.id(), now.plus(refreshClaimTtl), now)) {
                continue;
            }
            if (touch(connection)) {
                refreshed++;
            }
        }
        return refreshed;
    }

    /**
     * 한 연동의 실패가 나머지를 막으면 안 된다. 배치가 첫 번째 연동에서 넘어져 멈추면 뒤에 있는 멀쩡한
     * 연동들이 이번 회차를 통째로 건너뛴다.
     *
     * <p>{@code RuntimeException}만 잡으면 {@code Error} 하나에 회차가 통째로 죽는다 — 해석 워커가
     * 실제로 그렇게 조용히 멈췄다. 힙이나 스택이 무너진 상태에서 더 도는 것은 의미가 없으므로
     * {@link VirtualMachineError}만 그대로 올린다.
     */
    private boolean touch(IntegrationConnection connection) {
        try {
            refresh.ensureFreshAccessToken(connection, refreshLeeway);
            return true;
        } catch (IntegrationNeedsReconsentException reconsent) {
            // 실패가 아니라 결말이다. 상태 전이는 갱신 안에서 이미 끝났고 사용자에게 다시 연결하라고
            // 보여 주는 일만 남는다. 다음 회차는 이 연동을 고르지 않는다.
            log.info("integration connection needs reconsent: connectionId={}", connection.id());
            return false;
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            // 일시적 실패다. 상태를 건드리지 않았으므로 다음 회차가 같은 연동을 다시 고른다 —
            // 여유 시간 안에 여러 번 시도하게 주기를 잡는 이유가 이것이다.
            log.warn(
                    "integration connection touch failed: connectionId={} reason={}",
                    connection.id(),
                    failure.toString());
            return false;
        }
    }
}

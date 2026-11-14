package com.jaeychoi.omnime.domain.notification;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * 알림 한 통을 한 번 맡아 끝까지 보내는 자리 — 발송 기록이자 다시 보낼 줄이다.
 *
 * <p><b>잠금이 아니라 여기가 본체다.</b> 잠금은 헛일을 줄이지만 빠져나가는 길이 여럿이다 — Redis
 * 장애 조치, 실행이 수명을 넘김, 배치 중간에 죽어 다시 돎, 발송 재시도. 전부 "이미 보낸 것을 또
 * 보낸다"로 끝난다. 표를 먼저 끊으면 서버가 몇 대든 같은 알림을 맡는 것은 한 번이다.
 *
 * <p><b>표를 끊은 뒤에도 끝난 것이 아니다.</b> 한 줄은 보내는 중 → 보냄 또는 실패로 간다. 보내는 중인 줄에는 다음 시도 시각이 있어,
 * 그 시각이 지나면 다시 보내는 작업이 가져간다. 처음 보낼 때도 그 시각을 맡음 끝으로 적어 두므로 보내던 서버가 결과를 적지 못하고
 * 죽어도 줄이 잊히지 않는다.
 *
 * <p>결과를 적는 메서드는 모두 {@code attempt}가 맞을 때만 적는다. 맡음이 풀려 다른 서버가 다음 시도를 가져간 뒤에 늦게 온 결과가
 * 그 시도를 덮지 않게 하는 울타리다.
 */
public interface PushDeliveryLedger {

    /**
     * 이 알림을 보낼 권리를 끊는다(시도 0번). 부르는 쪽에 트랜잭션이 있으면 그 안에서 끊긴다 — 작업 행의 "알렸음"과 함께 커밋되게. 처음이면 {@code true}, 이미 누가 가져갔으면 {@code false}다.
     *
     * <p>보기와 끊기가 나뉘면 그 사이에 다른 대가 같은 것을 가져간다. 한 걸음이어야 한다.
     *
     * @param leaseUntil 이 시각까지 첫 시도를 아무도 맡지 않으면(커밋 뒤 보내기 전에 죽음) 다시 보내는 작업이 가져간다
     * @param expiresAt 이 시각이 지나면 다시 보내지 않는다
     */
    boolean claim(PendingPush push, Instant now, Instant leaseUntil, Instant expiresAt);

    /**
     * 끊어 둔 표의 첫 시도를 맡는다(시도 0번 → 1번). 이미 누가 맡았으면 {@code false} — 커밋이 늦어 다시 보내는 작업이 먼저 가져간
     * 경우다.
     */
    boolean takeFirst(UUID userId, NotificationKey key, Instant leaseUntil);

    /** 보냈다. 다시 보내지 않고, 다시 보낼 때만 쓰던 알림 내용을 지운다. */
    void markSent(UUID userId, NotificationKey key, int attempt, Instant now);

    /** 못 보냈지만 다시 보내면 닿을 수 있다. {@code nextAttemptAt}에 다시 보내는 작업이 가져간다. */
    void retryAt(UUID userId, NotificationKey key, int attempt, Instant nextAttemptAt);

    /** 끝났다 — 다시 보내도 안 되거나, 받을 사람이 더는 받지 않거나, 시도를 다 했다. 알림 내용을 지운다. */
    void markFailed(UUID userId, NotificationKey key, int attempt, Instant now);

    /**
     * 다시 보낼 때가 된 줄 하나를 맡는다 — 시도 수를 하나 올리고 다음 시도 시각을 맡음 끝으로 미룬다. 없으면 비어 있다.
     *
     * <p><b>여러 서버가 함께 불러도 한 줄은 한 서버만 맡는다.</b> 고르고 미루는 일이 한 문장이고, 다른 서버가 잡고 있는 줄은 건너뛴다.
     * 분산 락이 필요 없는 이유다.
     */
    Optional<PendingPush> takeDue(Instant now, Instant leaseUntil, int maxAttempts);

    /** 다시 보낼 때가 됐지만 만료됐거나 시도를 다 한 줄을 실패로 닫는다. 닫은 수를 돌려준다. */
    int giveUpDue(Instant now, int maxAttempts);

    /**
     * 오래된 기록을 버린다. 끝난 줄(보냄·실패)만 버린다 — 보내는 중인 줄은 만료가 지나 닫힌 뒤에 버린다. 중복을 막아야 하는 창이 지나면
     * 남겨 둘 이유가 없다.
     */
    void forgetFinishedBefore(Instant threshold);
}

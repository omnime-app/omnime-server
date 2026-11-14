package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 발송 기록에 걸어 둔 알림 한 통 — 다시 보내는 데 필요한 것을 모두 담는다.
 *
 * <p>다시 보내는 쪽은 처음 보낸 트리거를 다시 부르지 않는다. 트리거는 이미 "알렸음"을 저장하고 지나갔다 — 그래서 무엇을 누구에게
 * 보낼지와, 보내기 직전에 다시 볼 판정의 재료(갈래·일으킨 사람·정지된 사람에게도 가는지)를 기록에 함께 둔다.
 *
 * @param actor 알림을 일으킨 사람. 다른 사람의 행동 때문에 생긴 알림이 아니면 비어 있다({@link SendPushNotification#sendFrom})
 * @param evenIfSuspended 정지된 사람에게도 가는 알림인가({@link SendPushNotification#sendEvenIfSuspended})
 * @param attempt 몇 번째 시도인가. 표를 끊었지만 아직 아무도 보내지 않았으면 0이다. 결과를 적을 때 이 값이 맞아야 적힌다 — 맡음이 풀려 다른 서버가 다음 시도를 가져간 뒤 늦게 온 결과가
 *     그것을 덮지 않게
 */
public record PendingPush(
        UUID userId,
        NotificationKey key,
        NotificationCategory category,
        PushNotification notification,
        UUID actor,
        boolean evenIfSuspended,
        int attempt) {

    public PendingPush {
        if (userId == null || key == null || category == null || notification == null || attempt < 0) {
            throw new IllegalArgumentException("Invalid pending push for key " + key);
        }
    }

    public PendingPush withAttempt(int next) {
        return new PendingPush(userId, key, category, notification, actor, evenIfSuspended, next);
    }
}

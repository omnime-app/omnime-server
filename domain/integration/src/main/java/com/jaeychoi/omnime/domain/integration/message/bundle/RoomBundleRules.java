package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.time.Duration;

/**
 * 방 묶음을 언제 읽는지와 얼마나 들고 있는지. 값과 그 이유는 {@code integration.bundle}에 있다.
 *
 * @param quiet 방이 이만큼 조용하면 읽는다(마지막 말이 통에 들어온 때부터)
 * @param maxMessages 통에 이만큼 차면 조용해지기를 기다리지 않고 곧바로 읽는다
 * @param maxAge 통이 열린 지 이만큼 지나면 대화가 이어지고 있어도 끊어 읽는다
 * @param contextMessages 묶음 앞에 문맥으로 붙일 앞 말의 수. 방마다 이만큼만 들고 있다
 * @param contextRetention 앞 말과 묶음의 문맥을 들고 있는 시간. 이보다 오래된 말은 문맥이 되지 않는다
 * @param retention 통과 나눠 주는 중인 묶음의 수명. 읽기가 이만큼 밀리면 그 묶음은 사라진다 — 안전판이다
 * @param claimLease 나눠 주던 서버가 이만큼 끝을 알리지 않으면 죽은 것으로 보고 다른 서버가 이어받는다
 */
public record RoomBundleRules(
        Duration quiet,
        int maxMessages,
        Duration maxAge,
        int contextMessages,
        Duration contextRetention,
        Duration retention,
        Duration claimLease) {

    public RoomBundleRules {
        if (maxMessages < 1) {
            throw new IllegalArgumentException("a room bundle holds at least one message");
        }
        if (contextMessages < 0) {
            throw new IllegalArgumentException("context message count cannot be negative");
        }
        if (retention.compareTo(maxAge.plus(claimLease)) <= 0) {
            throw new IllegalArgumentException("bundle retention must outlive max-age plus the claim lease");
        }
    }
}

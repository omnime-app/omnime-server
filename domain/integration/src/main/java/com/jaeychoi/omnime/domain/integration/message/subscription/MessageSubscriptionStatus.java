package com.jaeychoi.omnime.domain.integration.message.subscription;

/**
 * 구독이 지금 살아 있는지.
 *
 * <p>{@code DISABLED}는 제공자가 우리 쪽 전달 실패를 이유로 구독을 꺼 버린 상태다. 우리가 다시 켤 수
 * 없고 새로 등록해야 하므로, 행을 지우지 않고 상태만 뒤집는다 — 지워 버리면 사용자가 그 방을 여전히
 * 골라 두었다는 사실만 남고 왜 메시지가 오지 않는지 설명할 것이 없다.
 */
public enum MessageSubscriptionStatus {
    ACTIVE,
    DISABLED
}

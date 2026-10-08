package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 보내는 사람과 받는 사람이 차단 관계인가(기획 2026-10-08 N1). 차단은 {@code domain:moderation}의 것이라 {@code app:api}가 채운다. 방향을
 * 보지 않는다 — 상대의 행동 때문에 생기는 알림은 어느 쪽에도 가지 않는다.
 */
@FunctionalInterface
public interface PushSenderBlocks {

    PushSenderBlocks NONE = (a, b) -> false;

    boolean between(UUID a, UUID b);
}

package com.jaeychoi.omnime.domain.integration.message.bundle;

import java.util.Objects;

/**
 * 방 묶음 통의 열쇠 — 어느 제공자의 어느 방인가.
 *
 * <p><b>연동이 들어 있지 않다.</b> 같은 방을 여러 사람이 골랐어도 방은 하나이고, 그 방에서 오간 말은 한 묶음으로 읽힌다. 사람마다
 * 갈라지는 것은 묶음을 나눠 줄 때다. 방 id가 제공자 안에서만 유일하므로 제공자를 함께 넣는다.
 */
public record RoomBundleKey(String providerKey, String externalRoomId) {

    public RoomBundleKey {
        Objects.requireNonNull(providerKey, "providerKey");
        Objects.requireNonNull(externalRoomId, "externalRoomId");
    }
}

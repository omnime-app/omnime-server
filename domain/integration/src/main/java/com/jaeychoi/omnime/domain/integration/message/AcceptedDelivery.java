package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;
import java.util.UUID;

/**
 * 받는 사람 한 명에게 나눠 준 것 — <b>해석 요청 하나가 될 단위</b>. 워커가 저장 뒤에 연동을 다시 읽지 않아도 되도록 누구의 어느
 * 연동·방인지까지 함께 든다.
 *
 * <p>방 묶음에서 왔으면 {@code bundleId}가 있고 묶음에서 그 사람이 받을 말 전부를 올라온 차례로 든다. 연동 하나가 읽어 온 글(네이버
 * 밴드)은 묶음이 없고 말이 하나다.
 */
public record AcceptedDelivery(
        UUID connectionId,
        UUID userId,
        String providerKey,
        String externalRoomId,
        UUID bundleId,
        List<AcceptedMessage> messages) {

    public AcceptedDelivery {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("a delivery carries at least one message");
        }
        messages = List.copyOf(messages);
    }
}

package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 읽어 왔지만 아직 선별 대기열에 싣지 않은 글. 읽기와 싣기 사이에 서버가 죽어도 제공자를 다시 부르지 않도록
 * 여기 먼저 남긴다.
 *
 * <p>{@code externalMessageId}는 {@code 글 id#지문 앞 16자}다. 고친 글은 같은 글 id로 다시 오므로 글 id만
 * 쓰면 수신 저장의 {@code (connection_id, external_message_id)} 유니크가 고친 글을 튕긴다.
 *
 * <p><b>받는 사람은 읽어 온 연동 하나뿐이다.</b> 웹훅으로 받는 제공자는 같은 방을 한 번 받아 고른 사람
 * 모두에게 나눠 주지만 밴드는 그러지 않는다. 읽기 자체가 연동마다 자기 요금제 간격과 자기 지문으로 도는
 * 일이라 "한 번 받기"가 성립하지 않고, 남이 읽어 온 글을 나눠 받으면 연결하기 전의 글을 가져오지 않는다는
 * 규칙(처음 보는 방은 싣지 않는다)이 그 사람에게 지켜지지 않는다.
 */
public record PolledMessage(
        UUID id,
        UUID connectionId,
        String externalRoomId,
        String externalMessageId,
        String text,
        Instant occurredAt,
        Instant fetchedAt) {

    public ScreeningCandidate toCandidate() {
        // 방 묶음에 넣지 않는다(말한 사람이 없다) — 받는 사람이 읽어 온 연동 하나라 나눠 들 방이 없다.
        return new ScreeningCandidate(
                connectionId,
                List.of(connectionId),
                externalRoomId,
                externalMessageId,
                text,
                occurredAt,
                fetchedAt,
                null);
    }
}

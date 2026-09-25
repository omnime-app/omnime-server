package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;

/**
 * 읽어 왔지만 아직 선별 대기열에 싣지 않은 글. 읽기와 싣기 사이에 서버가 죽어도 제공자를 다시 부르지 않도록
 * 여기 먼저 남긴다.
 *
 * <p>{@code externalMessageId}는 {@code 글 id#지문 앞 16자}다. 고친 글은 같은 글 id로 다시 오므로 글 id만
 * 쓰면 수신 저장의 {@code (connection_id, external_message_id)} 유니크가 고친 글을 튕긴다.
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
        return new ScreeningCandidate(connectionId, externalRoomId, externalMessageId, text, occurredAt, fetchedAt);
    }
}

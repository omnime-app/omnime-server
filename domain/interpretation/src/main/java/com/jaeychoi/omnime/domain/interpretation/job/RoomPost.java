package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Objects;
import java.util.UUID;

/**
 * 요청에 담긴 말이 <b>메신저 방에 올라온 글</b>일 때 그 글의 표식 — 받아 둔 메시지와 말한 사람의 가명.
 *
 * <p>{@code receivedMessageId}는 연동이 받아 둔 메시지({@code integration_received_messages})다. 확정된 일정이 어느 메시지에서
 * 나왔는지 되짚는 열쇠이고, 한 메시지는 한 요청에만 담긴다(유니크) — 같은 메시지를 두 번 해석하지 않는다.
 *
 * <p>{@code speaker}는 <b>묶음 안에서 처음 말한 차례대로 붙인 가명</b>(A, B, C …)이다. 실명도 제공자의 사용자 id도 아니다 —
 * AI에게 넘기는 것은 누가 누구와 이야기하는지뿐이고 그 사람이 누구인지가 아니다. 같은 사람은 한 묶음 안에서 늘 같은 글자다.
 * 묶음마다 새로 붙이므로 다른 묶음의 A와 같은 사람이라는 보장은 없다. 묶지 않는 글(네이버 밴드)에는 없다.
 */
public record RoomPost(UUID receivedMessageId, String speaker) {

    public RoomPost {
        Objects.requireNonNull(receivedMessageId, "receivedMessageId");
    }
}

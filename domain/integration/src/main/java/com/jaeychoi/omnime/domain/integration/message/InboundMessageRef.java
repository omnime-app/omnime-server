package com.jaeychoi.omnime.domain.integration.message;

import java.time.Instant;

/**
 * 제공자가 알려 준 메시지 하나의 좌표. 본문은 아직 들어 있지 않다.
 *
 * <p>좌표와 본문을 한 타입으로 묶지 않는 이유는 본문이 오는 시점이 제공자마다 다르기 때문이다. 하나는
 * 이벤트에 본문을 인라인으로 실어 보내고, 다른 하나는 id만 보내 본문을 따로 불러야 한다. 묶어 두면
 * 본문 없는 좌표가 "덜 채워진 메시지"로 돌아다니고, 그것을 채웠는지 확인하는 일이 도메인에 남는다.
 *
 * <p>{@code externalAccountId}는 <b>메시지를 쓴 사람이 아니라 이 이벤트가 우리에게 오게 만든 연동
 * 계정</b>이다. 연동을 되찾는 유일한 열쇠이므로 제공자 어댑터가 그 값으로 채운다.
 *
 * <p>메시지를 쓴 사람은 {@code externalAuthorId}다 — 제공자 안의 사용자 id(Slack {@code user}, Webex
 * {@code personId}, Discord {@code author.id}). <b>방 묶음 안에서 같은 사람인지 가리는 데만 쓴다</b>: 묶음을 읽을 때
 * 말한 사람은 가명(A, B, C …)이 되고, 이 값은 AI에게도 DB에도 가지 않는다. 제공자가 적어 보내지 않으면 비어 있다.
 */
public record InboundMessageRef(
        String externalAccountId,
        String externalRoomId,
        String externalMessageId,
        Instant occurredAt,
        String externalAuthorId) {}

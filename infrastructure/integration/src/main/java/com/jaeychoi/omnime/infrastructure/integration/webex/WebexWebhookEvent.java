package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Webex가 웹훅으로 보내 오는 알림 하나. 제공자 DTO는 이 모듈 밖으로 나가지 않는다.
 *
 * <p><b>본문이 없다.</b> {@code data}에 {@code text}가 오지 않는 것은 누락이 아니라 Webex의 설계다 —
 * 방 메시지가 암호화돼 있어 Webex가 우리 토큰 없이 복호화할 수 없다. 본문은 {@code data.id}로
 * {@code GET /v1/messages/&#123;id&#125;}를 한 번 더 불러 가져온다.
 *
 * <p>{@code createdBy}는 <b>이 웹훅을 만든 사람</b>, 즉 우리가 연동한 Webex 계정이다. {@code data
 * .personId}(메시지를 쓴 사람)나 {@code actorId}(행동한 사람)와 다르다 — 우리에게 필요한 것은 "이
 * 이벤트가 누구의 연동을 통해 왔는가"이고 그것을 말하는 필드는 {@code createdBy}뿐이다.
 *
 * <p>{@code id}는 웹훅 id다. 서명 검증에 쓸 비밀값은 웹훅마다 다르므로 이 값이 그것을 되찾는 열쇠다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WebexWebhookEvent(String id, String resource, String event, String createdBy, Data data) {

    private static final String MESSAGES = "messages";
    private static final String CREATED = "created";

    /**
     * {@code personId}는 메시지를 쓴 사람이다. 방 묶음 안에서 같은 사람인지 가리는 데만 쓰고, 없으면 비운 채로 받는다 — 쓴
     * 사람을 몰라도 메시지는 읽을 수 있다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Data(String id, String roomId, String personId, Instant created) {}

    /** 우리가 다루는 것은 새 메시지뿐이다. 수정·삭제 알림은 받지도 않지만 와도 버린다. */
    boolean isNewMessage() {
        return MESSAGES.equals(resource) && CREATED.equals(event);
    }

    boolean isUsable() {
        return createdBy != null
                && !createdBy.isBlank()
                && data != null
                && data.id() != null
                && !data.id().isBlank()
                && data.roomId() != null
                && !data.roomId().isBlank();
    }
}

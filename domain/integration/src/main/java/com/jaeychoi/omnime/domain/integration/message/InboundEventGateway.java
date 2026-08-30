package com.jaeychoi.omnime.domain.integration.message;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;

/**
 * 제공자가 보낸 웹훅 요청을 우리 말로 옮기는 포트. 제공자마다 하나씩 있고 {@link #providerKey}로 고른다.
 *
 * <p>서명 검증을 공통 필터로 빼지 않는다. 알고리즘도(HMAC-SHA256 / HMAC-SHA1) 헤더 이름도 키의 출처도
 * 제공자마다 다르다 — 앱 전역 비밀값을 쓰는 곳이 있고, 우리가 구독마다 만들어 등록한 비밀값을 쓰는
 * 곳이 있다. 하나로 합치면 어느 쪽도 정확하지 않은 검사가 된다.
 *
 * <p>{@link #materialize}가 본문의 비대칭을 흡수한다. 이벤트에 본문이 실려 오는 제공자는 들고 있던
 * 것을 그대로 돌려주고, id만 보내는 제공자만 추가 조회를 한다. 그 조회에 토큰이 필요하므로 연결을
 * 함께 받으며, 호출자는 갱신을 마친 연결을 넘긴다.
 */
public interface InboundEventGateway {

    /** {@code integration_providers.provider_key}와 같은 값. */
    String providerKey();

    /**
     * 서명과 리플레이 창을 확인한다. 이 경로에는 로그인 토큰이 없으므로 신원은 여기서만 선다.
     *
     * @throws InboundEventVerificationFailedException 서명이 맞지 않거나 너무 오래된 요청이다
     */
    void verify(RawInboundEvent event);

    /**
     * 제공자가 주소 소유를 확인하려고 보낸 요청이면 그대로 돌려줄 응답 본문을 준다. 값이 있으면 이
     * 요청에 저장할 메시지는 없다.
     */
    Optional<String> handshake(RawInboundEvent event);

    /**
     * 이벤트가 담고 있는 메시지들의 좌표. 한 요청에 여러 개가 올 수 있고, 우리가 다루지 않는 종류의
     * 이벤트만 담겼으면 빈 목록이다.
     */
    List<InboundMessageRef> parse(RawInboundEvent event);

    /** 좌표에 본문을 채운다. 이벤트에 본문이 함께 온 제공자는 아무것도 더 부르지 않는다. */
    InboundMessage materialize(IntegrationConnection connection, InboundMessageRef ref);
}

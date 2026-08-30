package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.net.URI;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Webex 웹훅 등록 하나. {@code POST /v1/webhooks}의 요청과 응답이 같은 모양이라 한 타입으로 읽고 쓴다.
 *
 * <p>{@code filter}를 보내지 않는다. Webex는 {@code filter=roomId=...}로 방마다 등록하는 것을 허용하지만
 * 그러면 방을 고를 때마다 웹훅이 늘고, 전달이 계속 실패하면 <b>웹훅마다 각각</b> 꺼진다. 필터 없이
 * 하나만 걸고 어느 방을 남길지는 우리가 고른다.
 *
 * <p>{@code secret}은 우리가 만들어 넘기는 값이고 응답에는 돌아오지 않는다. 이 값이 그 웹훅이 보낸
 * 이벤트의 서명을 검증하는 열쇠이므로 넘긴 것을 우리가 저장한다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
record WebexWebhook(String id, String name, String targetUrl, String resource, String event, String secret) {

    private static final String MESSAGES = "messages";
    private static final String CREATED = "created";

    static WebexWebhook register(String name, URI targetUrl, String secret) {
        return new WebexWebhook(null, name, targetUrl.toString(), MESSAGES, CREATED, secret);
    }

    boolean isUsable() {
        return id != null && !id.isBlank();
    }
}

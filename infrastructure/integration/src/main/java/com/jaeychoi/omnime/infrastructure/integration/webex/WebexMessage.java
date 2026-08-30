package com.jaeychoi.omnime.infrastructure.integration.webex;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@code GET /v1/messages/&#123;messageId&#125;}의 응답.
 *
 * <p>웹훅 페이로드에 본문이 없어 이 요청이 반드시 한 번 더 난다. Webex는 방 메시지를 암호화해 두고
 * 우리 토큰 없이는 복호화하지 못하므로, 본문을 아는 유일한 경로가 사용자 토큰으로 여는 이곳이다.
 *
 * <p>{@code html}과 {@code files}는 읽지 않는다. 지금 저장하는 것은 평문 본문 하나이고, 첨부는 다른
 * 파이프라인(이미지 입력)이 다룰 일이다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WebexMessage(String id, String text) {}

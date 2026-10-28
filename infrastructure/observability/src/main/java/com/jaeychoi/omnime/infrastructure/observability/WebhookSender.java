package com.jaeychoi.omnime.infrastructure.observability;

import java.io.IOException;

/**
 * 완성된 JSON 본문 하나를 운영 채널의 웹훅으로 밀어 넣는다. 이 좁은 계약이 있어야 테스트가 실제 웹훅을 부르지
 * 않고도 "무엇을 보내려 했는지"를 그대로 들여다볼 수 있다.
 */
@FunctionalInterface
interface WebhookSender {

    void send(String jsonBody) throws IOException, InterruptedException;
}

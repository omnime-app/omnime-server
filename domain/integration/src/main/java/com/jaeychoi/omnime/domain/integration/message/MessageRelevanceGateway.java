package com.jaeychoi.omnime.domain.integration.message;

/**
 * 메시지 본문을 벡터로 옮기고 남길 값어치가 있는지 보는 자리.
 *
 * <p>판정 규칙도 기준 문장도 여기 없다. 이 모듈이 아는 것은 "물어보면 답이 온다"까지이고, 무엇을
 * 기준으로 가르는지는 {@code domain:interpretation}과 그 테이블에 있다 — 기준이 늘어도 이 경로는
 * 바뀌지 않는다.
 */
public interface MessageRelevanceGateway {

    InboundMessageScreening screen(String text);
}

package com.jaeychoi.omnime.domain.interpretation.job;

/**
 * 해석 결과를 밖으로 알린다. 구현은 프로세스 밖으로 나가는 발행이다 — 워커를 별도 프로세스로 떼어도
 * 이 포트를 쓰는 쪽은 바뀌지 않는다.
 */
public interface InterpretationEventPublisher {

    void publish(InterpretationEvent event);
}

package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.function.Consumer;

/**
 * 발행된 사건을 받는 자리. API 프로세스가 열어 둔 SSE 스트림으로 흘려보내기 위한 것이다.
 *
 * <p>지금은 발행하는 쪽과 받는 쪽이 같은 프로세스지만 그대로 메시지 버스를 지난다. 그래야 워커를
 * 떼어낼 때 이 경로가 바뀌지 않는다.
 */
public interface InterpretationEventSubscriber {

    void subscribe(Consumer<InterpretationEvent> listener);
}

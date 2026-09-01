package com.jaeychoi.omnime.domain.integration.message;

/**
 * 받아 온 메시지를 선별 대기열에 싣는 자리.
 *
 * <p><b>싣는 것이 수신 경로가 하는 마지막 일이다.</b> 저장도 판정도 이 뒤에서 일어난다 — 걸러 낼
 * 메시지를 저장했다 지우는 것보다 애초에 저장하지 않는 편이 낫고, 그러려면 판정이 저장 앞에 서야 한다.
 *
 * <p>싣지 못하면 그 메시지는 사라진다. 되찾을 곳이 없다는 뜻이고, 그것을 감수한 이유는
 * {@link MessageScreeningQueue}에 적어 뒀다.
 */
public interface MessageScreeningGateway {

    void submit(ScreeningCandidate candidate);
}

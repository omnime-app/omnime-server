package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Optional;

/**
 * 같은 지시문·같은 입력에 대한 모델의 답을 잠깐 붙잡아 둔다.
 *
 * <p>이 포트가 있는 이유는 <b>한 대화방에 우리 사용자가 여럿일 때</b>다. 방 하나에 셋이 연동해 두면
 * 같은 메시지가 연동마다 하나씩 저장되고 — 그것이 맞다, 사용자마다 자기 일정으로 해석되어야 하니까 —
 * 잡도 셋이 생겨 <b>같은 문장을 세 번 모델에 보낸다.</b> 결과는 셋 다 같고 비용만 세 배다.
 *
 * <p>못 찾으면 그냥 부르면 된다. 캐시가 죽어도 예전처럼 동작할 뿐이라 실패를 위로 올리지 않는다.
 */
public interface InterpretationResponseCache {

    Optional<AiResponse> find(String key);

    void put(String key, AiResponse response);
}

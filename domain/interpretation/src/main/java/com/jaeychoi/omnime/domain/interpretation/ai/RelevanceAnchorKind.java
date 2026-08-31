package com.jaeychoi.omnime.domain.interpretation.ai;

/**
 * 기준 문장이 어느 쪽의 본인지.
 *
 * <p>양쪽을 다 두는 이유는 한쪽만으로는 임계값이 서지 않기 때문이다. "회의 재밌었어요"는 일정 문장과도
 * 꽤 닮아서, 잡담과 <b>더</b> 닮았다는 것까지 봐야 걸러진다.
 */
public enum RelevanceAnchorKind {
    SCHEDULE,
    CHITCHAT
}

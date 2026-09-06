package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.Optional;
import java.util.UUID;

/**
 * 받아 둔 메시지가 어느 연동의 어느 방에서 왔는지 되짚는다.
 *
 * <p>이 조회가 포트인 이유는 {@code domain:interpretation}이 {@code domain:integration}을 알지 못하기
 * 때문이다. 잡이 드는 것은 메시지 id 하나뿐이고, 그 id에서 연동과 방까지 가는 길은 두 도메인을 함께
 * 아는 {@code app:api}에만 있다 — {@code ProposalOriginLookup}이 수락 시점에 같은 길을 걷는다.
 *
 * <p><b>못 찾으면 비운다.</b> 앱 안 입력과 공유하기에는 가리킬 메시지가 없고, 연동이 끊기면 메시지도
 * 함께 지워진다. 어느 쪽이든 해석을 막을 이유가 아니라 모르는 채로 진행한다 — 대상 판정은 "방 모름"
 * 등급으로 떨어지고, 자동화는 제공자 단위 설정을 쓴다.
 */
public interface InterpretationMessageOriginLookup {

    Optional<InterpretationMessageOrigin> originOf(UUID sourceMessageId);
}

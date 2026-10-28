package com.jaeychoi.omnime.domain.assistant.action;

import java.util.Optional;

/**
 * 카드를 눌렀다가 막힌 까닭이 <b>다시 눌러도 될 수 없는</b> 것인가(끝난 모임, 마감된 조율, 꽉 찬 모임, 없어진 대상). 그러면 사람에게 보일
 * 한 줄을 돌려준다 — 카드는 닫힌다. 비어 있으면 잠깐의 실패(그사이 바뀜·한도·충돌)라 카드는 기다림으로 남는다.
 *
 * <p>무슨 예외가 그런지는 그 도메인을 아는 {@code app:api}가 정한다. 이 모듈은 예외 종류를 모른다.
 */
@FunctionalInterface
public interface ActionFailures {

    ActionFailures NONE = refused -> Optional.empty();

    Optional<String> lastingMessageOf(RuntimeException refused);
}

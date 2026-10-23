package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

/**
 * AI 대화에서 {@code @}으로 고른 모임의 멤버 — 모임 조각에 이름을 주고, 모델이 읽은 이름을 사람에 맞추는 데 쓴다.
 *
 * <p><b>나와 차단한 사이는 빠진다.</b> 모임 일정 만들기가 그들에게 요청을 보내지 않으니 여기서도 고를 수 없다 — 이름이 맞아도 "찾지
 * 못한 이름"이 되고, 까닭은 말하지 않는다(만들기 화면과 같다).
 */
@FunctionalInterface
public interface AskedTeamMembers {

    AskedTeamMembers NONE = (userId, teamId) -> List.of();

    List<Member> of(UUID userId, UUID teamId);

    record Member(UUID userId, String nickname) {}
}

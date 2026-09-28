package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 대화의 한 턴이 닫은 대기 카드 — "그거 넣지 마"가 앞 턴 번호로 가리킨 새 일정 제안. 앱은 이것으로 "‘치과’를 넣지 않았어요"를 그린다
 * (문구는 앱이 만든다).
 *
 * @param proposalId 닫은 제안. 앞 턴에는 그 제안이 거절된 모습으로 그대로 남는다
 * @param title 닫은 초안의 제목. 초안에 제목이 없었으면 비어 있다
 */
public record DismissedProposal(UUID proposalId, String title) {}

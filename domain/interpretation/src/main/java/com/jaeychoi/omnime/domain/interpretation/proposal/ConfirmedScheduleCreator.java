package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 수락된 제안을 확정 일정으로 만들고 그 id를 돌려준다.
 *
 * <p>확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다.
 */
public interface ConfirmedScheduleCreator {

    /**
     * {@code categoryId}는 사용자가 수락하며 고른 카테고리이고 없으면 {@code null}이다. AI는 사용자의
     * 카테고리를 모르므로 초안({@link ScheduleDraft})이 아니라 수락 시점에만 정해진다. 무카테고리는
     * 예외 상황이 아니라 정상 상태다.
     */
    UUID createFrom(ScheduleProposal proposal, UUID categoryId);
}

package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

/**
 * 수락된 제안을 확정 일정으로 만들고 그 id를 돌려준다.
 *
 * <p>확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다.
 */
public interface ConfirmedScheduleCreator {

    UUID createFrom(ScheduleProposal proposal);
}

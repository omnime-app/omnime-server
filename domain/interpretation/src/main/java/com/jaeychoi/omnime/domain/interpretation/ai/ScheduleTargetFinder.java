package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 이 기간에 걸치는 사용자의 확정 일정을 모은다. 변경·취소가 가리킬 후보를 좁히는 자리다.
 *
 * <p>확정 일정은 {@code domain:schedule}의 것이고 {@code domain:interpretation}은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다 — {@link ScheduleTargetCandidate}로 좁혀 받는다.
 *
 * <p><b>점수는 여기서 매기지 않는다.</b> 이 포트는 후보를 꺼내 주기만 하고, 어느 것이 답인지는
 * {@link ResolveScheduleTarget}이 정한다. 기간으로 거르는 일은 인덱스가 하는 것이 싸고, 의미로 재는
 * 일은 도메인이 해야 규칙이 한 곳에 모인다.
 */
public interface ScheduleTargetFinder {

    List<ScheduleTargetCandidate> findCandidates(UUID userId, OffsetDateTime from, OffsetDateTime to);
}

package com.jaeychoi.omnime.domain.interpretation.proposal.course;

import java.util.Optional;
import java.util.UUID;

/**
 * 코스 고치기 제안이 묻는 여정과 코스. 여정·코스·공유는 {@code domain:schedule}의 것이라 {@code app:api}가 엮는다.
 *
 * <p><b>함께 편집하는 여정도 든다</b> — 다른 대상 확인과 같다. 볼 수만 있는 여정, 여정이 아닌 일정, 없는 일정은 없는 것이다.
 */
public interface ItineraryCourses {

    /** 여정을 모르는 조립(시험 등). 코스 고치기 제안은 대상을 찾지 못한다. */
    ItineraryCourses NONE = new ItineraryCourses() {
        @Override
        public Optional<ItineraryCourse> courseOf(UUID userId, UUID scheduleId) {
            return Optional.empty();
        }
    };

    /** 이 사람이 코스를 고칠 수 있는 여정이면 그 코스. 여정이 아니거나 고칠 수 없으면 빈 값이다. */
    Optional<ItineraryCourse> courseOf(UUID userId, UUID scheduleId);
}

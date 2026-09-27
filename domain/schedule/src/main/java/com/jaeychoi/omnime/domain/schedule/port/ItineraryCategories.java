package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 여정 종류. 그 종류로 지정한 일정은 <b>하루 종일이고 반복하지 않는다</b>({@link Schedule#asItinerary()}).
 *
 * <p>{@code domain:schedule}은 종류의 성격을 알지 못하므로 포트로 둔다 — {@link DeadlineCategories}와
 * 같은 꼴이다.
 */
public interface ItineraryCategories {

    /** 여정 종류가 없는 사람. 이 포트를 모르는 조립(시험 등)이 쓴다. */
    ItineraryCategories NONE = userId -> Set.of();

    Set<UUID> idsFor(UUID userId);

    /** 그 사람의 여정 종류에 붙은 일정이면 여정의 모양으로 접고, 아니면 그대로 둔다. */
    default Schedule shaped(UUID userId, Schedule schedule) {
        UUID categoryId = schedule.categoryId();
        if (categoryId == null || !idsFor(userId).contains(categoryId)) {
            return schedule;
        }
        return schedule.asItinerary();
    }
}

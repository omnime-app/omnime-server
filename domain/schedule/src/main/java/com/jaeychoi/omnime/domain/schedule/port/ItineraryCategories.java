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

    /**
     * 성격이 여정인 모임 일정인가. 모임 일정에는 종류가 없어 성격을 일정에 바로 적는다 — 종류 id로는 가를 수 없다. 모임 일정을
     * 모르는 조립은 언제나 거짓이다.
     */
    default boolean isTeamItinerary(UUID scheduleId) {
        return false;
    }

    /** 여정인 일정인가 — 그 사람의 여정 종류에 붙었거나, 성격이 여정인 모임 일정이다. */
    default boolean isItinerary(UUID userId, Schedule schedule) {
        UUID categoryId = schedule.categoryId();
        if (categoryId != null) {
            return idsFor(userId).contains(categoryId);
        }
        return isTeamItinerary(schedule.id());
    }

    /** 여정인 일정이면 여정의 모양으로 접고, 아니면 그대로 둔다. */
    default Schedule shaped(UUID userId, Schedule schedule) {
        return isItinerary(userId, schedule) ? schedule.asItinerary() : schedule;
    }
}

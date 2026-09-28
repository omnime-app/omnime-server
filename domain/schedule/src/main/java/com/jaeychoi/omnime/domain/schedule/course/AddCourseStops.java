package com.jaeychoi.omnime.domain.schedule.course;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 코스를 더한다 — 입력 줄 한 곳도, 붙여넣은 다섯 곳도 이 길이다. <b>전부 넣거나 하나도 넣지 않는다</b>: 다섯 줄 중 하나가 기간
 * 밖이면 아무것도 들어가지 않는다. 앱이 무엇이 들어갔는지 따로 셀 일이 없다.
 *
 * <p>한 번에 넣은 줄의 차례는 <b>보낸 차례</b>다. 적은 때가 같으면 차례가 흔들리므로 줄마다 1마이크로초씩 뒤로 적는다.
 */
public class AddCourseStops {

    private final ItineraryLookup itinerary;
    private final CourseStops courseStops;
    private final CourseStopLimits limits;
    private final Clock clock;

    public AddCourseStops(
            ScheduleRepository schedules,
            ItineraryCategories itineraries,
            CourseStops courseStops,
            CourseStopLimits limits,
            Clock clock) {
        this.itinerary = new ItineraryLookup(schedules, itineraries);
        this.courseStops = courseStops;
        this.limits = limits;
        this.clock = clock;
    }

    /** {@code ownerId}는 일정 소유자다 — 공유받은 편집자의 요청도 소유자의 일정을 고친다. */
    public List<CourseStop> add(UUID ownerId, UUID scheduleId, List<CourseStopDraft> drafts) {
        return add(ownerId, scheduleId, drafts, false);
    }

    /**
     * AI 제안이 담은 코스를 더한다. {@link #add}와 같되 <b>여정 기간 밖의 날도 받는다</b> — 모델이 읽은 날이 기간을 벗어났다고
     * 그 곳을 버리거나 수락 전체를 막지 않는다. 앱은 그런 줄을 "기간 밖 코스"로 따로 보여 주고 사용자가 옮기거나 지운다. 앱의 코스
     * 입력은 지금처럼 기간 밖이면 422다 — 사람이 적는 줄은 적는 자리에서 바로잡을 수 있다.
     */
    public List<CourseStop> addFromProposal(UUID ownerId, UUID scheduleId, List<CourseStopDraft> drafts) {
        return add(ownerId, scheduleId, drafts, true);
    }

    private List<CourseStop> add(
            UUID ownerId, UUID scheduleId, List<CourseStopDraft> drafts, boolean outOfRangeAllowed) {
        ItineraryDays days = itinerary.daysOf(ownerId, scheduleId);
        if (drafts.isEmpty()) {
            return courseStops.of(scheduleId);
        }
        drafts.forEach(draft -> {
            if (outOfRangeAllowed) {
                requireDay(draft);
            } else {
                requireWithin(days, draft);
            }
        });
        if (courseStops.count(scheduleId) + drafts.size() > limits.maxStops()) {
            throw new TooManyCourseStopsException(limits.maxStops());
        }
        drafts.forEach(draft -> CourseTextRules.check(limits, draft, null));

        OffsetDateTime now = OffsetDateTime.now(clock);
        List<CourseStop> stops = new ArrayList<>(drafts.size());
        for (int index = 0; index < drafts.size(); index++) {
            CourseStopDraft draft = drafts.get(index);
            stops.add(new CourseStop(
                    UuidV7.generate(),
                    draft.day(),
                    draft.time(),
                    draft.title(),
                    draft.location(),
                    draft.memo(),
                    now.plusNanos(index * 1_000L)));
        }
        courseStops.add(scheduleId, stops);
        return courseStops.of(scheduleId);
    }

    static void requireWithin(ItineraryDays days, CourseStopDraft draft) {
        requireDay(draft);
        if (!days.contains(draft.day())) {
            throw new CourseStopOutOfRangeException(draft.day());
        }
    }

    private static void requireDay(CourseStopDraft draft) {
        if (draft.day() == null) {
            throw new InvalidCourseStopException("day is required");
        }
    }
}

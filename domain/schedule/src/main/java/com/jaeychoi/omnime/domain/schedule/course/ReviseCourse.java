package com.jaeychoi.omnime.domain.schedule.course;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.ItineraryDays;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * AI 제안 "코스 고치기"를 반영한다 — 더하기·바꾸기·빼기를 <b>한 번에</b>. 전부 확인한 뒤에 쓰므로 한 줄이 어긋나면(없는 줄,
 * 한도 초과, 너무 긴 글) 아무것도 쓰지 않는다. 쓰는 도중의 실패까지 되돌리는 것은 트랜잭션을 아는 {@code app:api}가 감싼다.
 *
 * <p><b>여정 기간 밖의 날도 받는다</b>({@link AddCourseStops#addFromProposal}과 같은 결정) — 모델이 읽은 날이 기간을 벗어났다고
 * 줄을 버리거나 수락 전체를 막지 않는다. 앱이 "기간 밖 코스"로 보여 주고 사용자가 옮긴다.
 *
 * <p><b>메모는 건드리지 않는다.</b> 모델은 메모를 보지 못하고 바꾸자고 하지도 않는다 — 바꾸는 줄의 메모는 그 줄의 것을 지킨다.
 *
 * <p>한도는 <b>늘어날 때만</b> 본다({@link CourseStopLimits}와 같다). 빼는 만큼 자리가 나므로 "카페 빼고 경포대 추가"는 꽉 찬
 * 여정에서도 된다.
 */
public class ReviseCourse {

    private final ItineraryLookup itinerary;
    private final CourseStops courseStops;
    private final CourseStopLimits limits;
    private final Clock clock;

    public ReviseCourse(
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

    /** {@code ownerId}는 일정 소유자다 — 공유받은 편집자의 수락도 소유자의 일정을 고친다. 돌려주는 것은 고친 뒤의 코스다. */
    public List<CourseStop> revise(UUID ownerId, UUID scheduleId, CourseRevision revision) {
        return revise(ownerId, scheduleId, revision, false);
    }

    /**
     * 사람이 코스 편집 화면에서 저장한 고치기를 한 번에 반영한다(코스 고치기 제안의 "수정하기"). {@link #revise}와 같이 전부 확인한 뒤에
     * 쓰되, 규칙은 앱의 코스 입력({@link AddCourseStops#add}·{@link ChangeCourseStop#change})과 같다 — 더하는 곳과 날을 바꾸는 곳은
     * 여정 기간 안이어야 하고(422 {@code COURSE_STOP_OUT_OF_RANGE}), 메모는 사람이 보낸 값으로 바꾼다. 같은 줄을 두 번 바꾸거나 빼면
     * 거절한다.
     */
    public List<CourseStop> reviseByPerson(UUID ownerId, UUID scheduleId, CourseRevision revision) {
        return revise(ownerId, scheduleId, revision, true);
    }

    private List<CourseStop> revise(UUID ownerId, UUID scheduleId, CourseRevision revision, boolean byPerson) {
        ItineraryDays days = itinerary.daysOf(ownerId, scheduleId);
        List<CourseStop> current = courseStops.of(scheduleId);
        if (revision.isEmpty()) {
            return current;
        }
        Map<UUID, CourseStop> byId = current.stream().collect(Collectors.toMap(CourseStop::id, Function.identity()));
        Set<UUID> removed = new HashSet<>();
        for (UUID stopId : revision.removals()) {
            if (!byId.containsKey(stopId) || !removed.add(stopId)) {
                throw new CourseStopNotFoundException(stopId);
            }
        }
        List<CourseStop> changed = new ArrayList<>();
        Set<UUID> changedIds = new HashSet<>();
        for (CourseRevision.Change change : revision.changes()) {
            CourseStop previous = byId.get(change.stopId());
            if (previous == null || removed.contains(change.stopId())) {
                throw new CourseStopNotFoundException(change.stopId());
            }
            if (byPerson && !changedIds.add(change.stopId())) {
                throw new InvalidCourseStopException("stop changed twice");
            }
            CourseStopDraft draft = new CourseStopDraft(
                    change.draft().day(),
                    change.draft().time(),
                    change.draft().title(),
                    change.draft().location(),
                    byPerson ? change.draft().memo() : previous.memo());
            if (byPerson && !previous.day().equals(draft.day())) {
                AddCourseStops.requireWithin(days, draft);
            } else {
                requireDay(draft);
            }
            CourseTextRules.check(limits, draft, previous);
            changed.add(previous.changedTo(draft));
        }
        revision.additions().forEach(draft -> {
            if (byPerson) {
                AddCourseStops.requireWithin(days, draft);
            } else {
                requireDay(draft);
            }
            CourseTextRules.check(limits, draft, null);
        });
        int growth = revision.additions().size() - removed.size();
        if (growth > 0 && current.size() + growth > limits.maxStops()) {
            throw new TooManyCourseStopsException(limits.maxStops());
        }

        removed.forEach(stopId -> courseStops.delete(scheduleId, stopId));
        for (CourseStop stop : changed) {
            if (courseStops.replace(scheduleId, stop) == 0) {
                throw new CourseStopNotFoundException(stop.id());
            }
        }
        if (!revision.additions().isEmpty()) {
            OffsetDateTime now = OffsetDateTime.now(clock);
            List<CourseStop> added = new ArrayList<>(revision.additions().size());
            for (int index = 0; index < revision.additions().size(); index++) {
                CourseStopDraft draft = revision.additions().get(index);
                added.add(new CourseStop(
                        UuidV7.generate(),
                        draft.day(),
                        draft.time(),
                        draft.title(),
                        draft.location(),
                        draft.memo(),
                        now.plusNanos(index * 1_000L)));
            }
            courseStops.add(scheduleId, added);
        }
        return courseStops.of(scheduleId);
    }

    private static void requireDay(CourseStopDraft draft) {
        if (draft.day() == null) {
            throw new InvalidCourseStopException("day is required");
        }
    }
}

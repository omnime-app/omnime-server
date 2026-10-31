package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftRecurrenceNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypeRequiredException;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 일정 여러 개를 한 번에 만든다 — 캘린더 동기화가 200개씩 보낸다. 규칙은 {@link CreateSchedule#create}와 같다: 카테고리는 내
 * 것이어야 하고, 같은 외부 캘린더 짝으로 이미 있으면 새로 만들지 않고 그것을 돌려준다.
 *
 * <p><b>확인은 트랜잭션 밖, 쓰기만 안.</b> 카테고리 확인, 이미 있는 짝 찾기, 모델의 규칙(시각·알림·반복)은 잠글 것이 없어 먼저 하고, 걸린 항목은 그 자리에서
 * 거절로 빠진다. 남은 것만 {@link SaveNewSchedules}가 한 트랜잭션에 묶어 넣는다 — 하나가 거절돼도 나머지는 저장된다.
 *
 * <p>쓰는 도중 DB가 거절하면(그 사이 다른 기기가 같은 짝을 만든 경합) 이 묶음 전체가 되돌아가고 예외가 그대로 올라간다. 앱은
 * 다음 맞추기에 다시 보내고, 그때는 이미 있는 짝으로 잡힌다.
 */
public class CreateSchedules {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryOwnership categories;
    private final ItineraryCategories itineraries;
    private final SaveNewSchedules saveNew;
    private final ShiftTypes shiftTypes;

    public CreateSchedules(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            SaveNewSchedules saveNew,
            ShiftTypes shiftTypes) {
        this.schedules = schedules;
        this.categories = categories;
        this.itineraries = itineraries;
        this.saveNew = saveNew;
        this.shiftTypes = shiftTypes;
    }

    /** 근무 종류를 모르는 조립. */
    public CreateSchedules(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            SaveNewSchedules saveNew) {
        this(schedules, categories, itineraries, saveNew, ShiftTypes.NONE);
    }

    /** 보낸 순서대로 하나씩. 같은 짝이 한 묶음에 두 번 오면 둘 다 같은 일정을 받는다. */
    public List<Outcome> createAll(UUID userId, List<NewSchedule> inputs) {
        Map<UUID, String> refusedCategories = refusedCategories(userId, inputs);
        Map<ExternalCalendarLink, Schedule> paired = pairedByEvent(userId, inputs);
        Set<UUID> itineraryCategoryIds = itineraries.idsFor(userId);
        Set<UUID> shiftCategoryIds = shiftTypes.shiftCategoryIds(userId);

        Outcome[] outcomes = new Outcome[inputs.size()];
        Map<ExternalCalendarLink, Integer> firstInBatch = new HashMap<>();
        Map<Integer, Integer> sameAsEarlier = new HashMap<>();
        List<Integer> freshAt = new ArrayList<>();
        List<Schedule> fresh = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            NewSchedule input = inputs.get(i);
            String refused = input.categoryId() == null ? null : refusedCategories.get(input.categoryId());
            if (refused != null) {
                outcomes[i] = Outcome.rejected(refused);
                continue;
            }
            Optional<ExternalCalendarLink> event = eventOf(input);
            if (event.isPresent() && paired.containsKey(event.get())) {
                outcomes[i] = Outcome.created(paired.get(event.get()));
                continue;
            }
            if (event.isPresent() && firstInBatch.containsKey(event.get())) {
                sameAsEarlier.put(i, firstInBatch.get(event.get()));
                continue;
            }
            Schedule schedule;
            try {
                schedule = shaped(itineraryCategoryIds, Schedule.create(userId, input));
                // 근무 종류의 일정은 반복하지 않는다(ShiftTypes#requireNoRecurrence와 같은 규칙, 종류 id를 한 번만 읽는다).
                if (schedule.categoryId() != null
                        && schedule.recurrence() != ScheduleRecurrence.NONE
                        && shiftCategoryIds.contains(schedule.categoryId())) {
                    throw new ShiftRecurrenceNotAllowedException(schedule.categoryId());
                }
                // 근무 시간대 없이 근무 종류에 넣지 않는다(ShiftTypes#requireShiftType과 같은 규칙) — 이 길은 시간대를 싣지 못한다.
                if (schedule.categoryId() != null && shiftCategoryIds.contains(schedule.categoryId())) {
                    throw new ShiftTypeRequiredException(schedule.categoryId());
                }
            } catch (DomainException invalid) {
                // 시각·시간대·알림·반복 규칙은 모델이 만들며 확인한다. 하나 때문에 묶음 전체가 400이면 다음 맞추기도 같은
                // 자리에서 막혀 동기화가 영영 멈춘다 — 한 건 만들기처럼 그 항목만 거절한다.
                outcomes[i] = Outcome.rejected(invalid.getMessage());
                continue;
            }
            event.ifPresent(link -> firstInBatch.put(link, freshAt.size()));
            freshAt.add(i);
            fresh.add(schedule);
        }

        List<Schedule> saved = fresh.isEmpty() ? List.of() : saveNew.save(fresh);
        for (int k = 0; k < freshAt.size(); k++) {
            outcomes[freshAt.get(k)] = Outcome.created(saved.get(k));
        }
        sameAsEarlier.forEach((at, freshIndex) -> outcomes[at] = Outcome.created(saved.get(freshIndex)));
        return List.of(outcomes);
    }

    /** 고른 카테고리마다 한 번씩 확인한다. 내 것이 아닌 카테고리는 그 거절 사유를 돌려준다. */
    private Map<UUID, String> refusedCategories(UUID userId, List<NewSchedule> inputs) {
        Set<UUID> chosen = new LinkedHashSet<>();
        inputs.stream().map(NewSchedule::categoryId).filter(Objects::nonNull).forEach(chosen::add);
        Map<UUID, String> refused = new HashMap<>();
        for (UUID categoryId : chosen) {
            try {
                categories.requireOwned(userId, categoryId);
            } catch (DomainException notOwned) {
                refused.put(categoryId, notOwned.getMessage());
            }
        }
        return refused;
    }

    private Map<ExternalCalendarLink, Schedule> pairedByEvent(UUID userId, List<NewSchedule> inputs) {
        List<ExternalCalendarLink> links = inputs.stream()
                .map(CreateSchedules::eventOf)
                .flatMap(Optional::stream)
                .distinct()
                .toList();
        if (links.isEmpty()) {
            return Map.of();
        }
        // 동기화를 끄며 지운 사본은 되살려 같은 일정으로 받는다(CreateSchedule#create와 같다).
        schedules.reviveSyncDeleted(userId, links);
        Map<ExternalCalendarLink, Schedule> paired = new HashMap<>();
        for (Schedule schedule : schedules.findAllByExternalCalendar(userId, links)) {
            paired.putIfAbsent(schedule.externalCalendar().withImported(false), schedule);
        }
        return paired;
    }

    /** 같은 이벤트인지만 견주는 열쇠. 방향({@code imported})은 보지 않는다 — {@link ExternalCalendarLink#sameEventAs}와 같다. */
    private static Optional<ExternalCalendarLink> eventOf(NewSchedule input) {
        ExternalCalendarLink link = input.externalCalendar();
        return link.isPresent() ? Optional.of(link.withImported(false)) : Optional.empty();
    }

    /**
     * {@link ItineraryCategories#shaped}와 같되 여정 종류 id를 한 번만 읽는다. 갓 만든 일정은 모임 일정일 수 없어 모임 성격은 보지
     * 않는다 — 그 확인은 일정마다 질의 하나다.
     */
    private static Schedule shaped(Set<UUID> itineraryCategoryIds, Schedule schedule) {
        UUID categoryId = schedule.categoryId();
        return categoryId != null && itineraryCategoryIds.contains(categoryId) ? schedule.asItinerary() : schedule;
    }

    /** 만들었거나 이미 있던 일정({@code schedule}), 또는 거절 사유({@code rejection}). 둘 중 하나만 찬다. */
    public record Outcome(Optional<Schedule> schedule, Optional<String> rejection) {

        static Outcome created(Schedule schedule) {
            return new Outcome(Optional.of(schedule), Optional.empty());
        }

        static Outcome rejected(String reason) {
            return new Outcome(Optional.empty(), Optional.of(reason));
        }
    }
}

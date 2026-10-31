package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;

public class CreateSchedule {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryOwnership categories;
    private final ItineraryCategories itineraries;
    /** 수정 기록의 첫 줄("만들었다"). */
    private final RecordScheduleEdit edits;
    /** 근무 종류의 일정은 반복하지 않고 근무 시간대 없이 만들 수 없다. */
    private final ShiftTypes shiftTypes;

    public CreateSchedule(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            RecordScheduleEdit edits,
            ShiftTypes shiftTypes) {
        this.schedules = schedules;
        this.categories = categories;
        this.itineraries = itineraries;
        this.edits = edits;
        this.shiftTypes = shiftTypes;
    }

    /** 근무 종류를 모르는 조립. */
    public CreateSchedule(
            ScheduleRepository schedules,
            ScheduleCategoryOwnership categories,
            ItineraryCategories itineraries,
            RecordScheduleEdit edits) {
        this(schedules, categories, itineraries, edits, ShiftTypes.NONE);
    }

    /** 수정 기록을 모르는 조립. */
    public CreateSchedule(
            ScheduleRepository schedules, ScheduleCategoryOwnership categories, ItineraryCategories itineraries) {
        this(schedules, categories, itineraries, RecordScheduleEdit.none());
    }

    /** 여정 종류를 모르는 조립. */
    public CreateSchedule(ScheduleRepository schedules, ScheduleCategoryOwnership categories) {
        this(schedules, categories, ItineraryCategories.NONE);
    }

    /**
     * 외부 캘린더의 같은 이벤트로 이미 만든 일정이 있으면 <b>새로 만들지 않고 그것을 돌려준다.</b>
     *
     * <p>이 경로는 다시 보내지는 것이 정상이기 때문이다. 캘린더 동기화가 일정을 만들 때 서버는
     * 만들었는데 클라이언트가 응답을 못 받는 일이 있고, 그러면 다음 대조가 같은 이벤트를 아직 짝이
     * 없는 것으로 보고 다시 보낸다. 여기서 두 번째 행을 만들면 사용자 달력에 같은 약속이 두 벌로
     * 남는다. 409로 막는 것으로는 부족하다 — 클라이언트가 이미 만들어진 일정의 id를 알 길이 없어
     * 다음 대조에서도 같은 자리에 걸린다.
     *
     * <p>동기화가 지운 사본({@code SYNC}, 동기화를 껐다 켜기)도 같은 일정이다 — 되살려 돌려준다. 사람이 지운 일정은 짝이 풀려 있어
     * 새로 만든다(진짜 삭제였을 때와 같다).
     *
     * <p>기존 일정의 내용을 요청대로 덮지는 않는다. 재시도인지 사용자가 그 사이 고친 것인지 여기서는
     * 가를 수 없고, 고친 쪽을 지우는 것이 더 나쁘다. 내용은 뒤이은 수정 요청이 맞춘다.
     */
    public Schedule create(UUID userId, NewSchedule input) {
        requireOwnedCategory(userId, input);
        if (input.externalCalendar().isPresent()) {
            // 동기화를 끄며 지운 사본이면 그 행이 같은 id로 돌아와 아래에서 그대로 찾힌다.
            schedules.reviveSyncDeleted(userId, List.of(input.externalCalendar()));
            Optional<Schedule> paired = schedules.findByExternalCalendar(userId, input.externalCalendar());
            if (paired.isPresent()) {
                return paired.get();
            }
        }
        return created(schedules.save(itineraries.shaped(userId, shiftRules(userId, Schedule.create(userId, input)))));
    }

    /**
     * 사용자가 수락한 AI 제안으로 만든다. 출처는 {@link ScheduleSource#AI}이고 원본 해석 id를 남긴다.
     * {@code origin}은 메신저에서 온 제안일 때만 채워진다.
     */
    public Schedule createFromInterpretation(
            UUID userId, NewSchedule input, UUID interpretationId, ScheduleOrigin origin) {
        requireOwnedCategory(userId, input);
        return created(schedules.save(itineraries.shaped(
                userId,
                shiftRules(userId, Schedule.createFromInterpretation(userId, input, interpretationId, origin)))));
    }

    /** 근무 종류의 일정은 반복하지 않고, 근무 시간대 없이 만들 수 없다 — 이 길은 시간대를 싣지 못하므로 근무 종류면 막힌다. */
    private Schedule shiftRules(UUID userId, Schedule schedule) {
        return shiftTypes.requireShiftType(userId, shiftTypes.requireNoRecurrence(userId, schedule));
    }

    private Schedule created(Schedule schedule) {
        edits.created(schedule);
        return schedule;
    }

    /**
     * 카테고리를 고르지 않은 일정이 정상이므로 없을 때는 확인하지 않는다. 수락 경로도 한 번 더
     * 지나가는데, 그쪽 확인은 제안이 정한 카테고리를 보는 것이고 여기는 실제로 저장될 값을 본다 —
     * 확인을 거치지 않는 생성 경로가 하나도 없어야 이 규칙이 규칙이 된다.
     */
    private void requireOwnedCategory(UUID userId, NewSchedule input) {
        if (input.categoryId() != null) {
            categories.requireOwned(userId, input.categoryId());
        }
    }
}

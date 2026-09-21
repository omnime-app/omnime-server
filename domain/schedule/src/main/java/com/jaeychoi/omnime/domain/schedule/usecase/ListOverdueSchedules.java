package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.OverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.port.DeadlineCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 마감이 지났는데 아직 체크하지 않은 일정.
 *
 * <p>이것은 <b>조회 구간 밖</b>에 있다. 9월 10일 마감이 9월 18일 화면에 떠야 하는데, 달력이 묻는 구간은
 * 9월이라도 예정 탭이 묻는 구간은 오늘부터다 — 그래서 따로 묻는 길이 필요하다.
 *
 * <p><b>반복하는 일정은 세지 않는다.</b> 반복의 지난 회차는 챌린지의 놓친 회차와 같아서 오늘로 넘어오지
 * 않는다(설계 12-6). 그래서 회차가 하나뿐인 일정만 남고, "체크했나"는 완료 기록이 <b>하나라도</b>
 * 있는지로 판정된다.
 *
 * <p><b>오늘 마감은 아직 밀린 것이 아니다.</b> {@code asOf}는 사용자 시간대의 오늘 0시이고, 마감이 그보다
 * <b>앞</b>인 것만 민다.
 */
@RequiredArgsConstructor
public class ListOverdueSchedules {

    /**
     * 한 번에 돌려주는 수. 반년치가 밀린 사람에게 이백 건을 주면 예정 탭이 밀린 일로만 찬다 — 화면은
     * 묶음 하나를 그리는 것이지 목록을 그리는 것이 아니다. 전체 수는 따로 세어 함께 준다.
     */
    static final int MAX_ITEMS = 50;

    private final ScheduleRepository schedules;
    private final DeadlineCategories deadlineCategories;

    public OverdueSchedules list(UUID userId, OffsetDateTime asOf) {
        Set<UUID> categoryIds = deadlineCategories.idsFor(userId);
        if (categoryIds.isEmpty()) {
            return OverdueSchedules.none();
        }
        return new OverdueSchedules(
                schedules.findOverdue(userId, categoryIds, asOf, MAX_ITEMS),
                schedules.countOverdue(userId, categoryIds, asOf));
    }
}

package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.OverdueSchedules;
import com.jaeychoi.omnime.domain.schedule.port.DeadlineCategories;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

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
 *
 * <p><b>최근 것만 민다</b>({@code schedule.overdue.window-days}, 기본 {@value #DEFAULT_WINDOW_DAYS}일). 기간이 없으면 몇 년
 * 전에 체크하지 않은 할 일까지 영원히 "밀린 일"로 남아, 묶음이 쓸모를 잃고 그 수를 세는 일도 끝없이 커진다. 그보다
 * 오래된 것도 일정은 그대로 있고 달력과 검색에서 보인다 — 이 묶음에서만 빠진다.
 */
public class ListOverdueSchedules {

    /** 이 날수보다 오래 밀린 것은 묶음에 넣지 않는다. */
    public static final int DEFAULT_WINDOW_DAYS = 90;

    /**
     * 한 번에 돌려주는 수. 묶음이 예정 탭을 다 차지하지 않을 만큼 — 화면은 묶음 하나를 그리는 것이지 목록을 그리는
     * 것이 아니다. 전체 수는 따로 세어 함께 준다.
     */
    public static final int DEFAULT_MAX_ITEMS = 100;

    private final ScheduleRepository schedules;
    private final DeadlineCategories deadlineCategories;
    private final int windowDays;
    private final int maxItems;

    public ListOverdueSchedules(ScheduleRepository schedules, DeadlineCategories deadlineCategories) {
        this(schedules, deadlineCategories, DEFAULT_WINDOW_DAYS, DEFAULT_MAX_ITEMS);
    }

    public ListOverdueSchedules(
            ScheduleRepository schedules, DeadlineCategories deadlineCategories, int windowDays, int maxItems) {
        if (windowDays < 1 || maxItems < 1) {
            throw new IllegalArgumentException("windowDays and maxItems must be positive");
        }
        this.schedules = schedules;
        this.deadlineCategories = deadlineCategories;
        this.windowDays = windowDays;
        this.maxItems = maxItems;
    }

    public OverdueSchedules list(UUID userId, OffsetDateTime asOf) {
        Set<UUID> categoryIds = deadlineCategories.idsFor(userId);
        if (categoryIds.isEmpty()) {
            return OverdueSchedules.none();
        }
        // 날짜로 뺀다. asOf가 사용자 시간대의 0시라 결과도 그 시간대의 0시다.
        OffsetDateTime since = asOf.minusDays(windowDays);
        return new OverdueSchedules(
                schedules.findOverdue(userId, categoryIds, since, asOf, maxItems),
                schedules.countOverdue(userId, categoryIds, since, asOf));
    }
}

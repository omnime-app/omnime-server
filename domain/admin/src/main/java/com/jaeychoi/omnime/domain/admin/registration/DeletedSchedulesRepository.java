package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 지운 일정 집계. 모두 지움 표시가 기간 안인 일정만 센다. 뜻은 {@link DeletedSchedules}에 있다. */
public interface DeletedSchedulesRepository {

    /** 지운 길별. 한 건도 없는 길은 빠진다. */
    List<DeletedVia> byVia(MetricWindow window, boolean excludeTestUsers);

    /** 누가(OWNER·OTHER·SERVER)별. 한 건도 없는 것은 빠진다. */
    List<LabelCount> byActor(MetricWindow window, boolean excludeTestUsers);

    /** 만든 길(MANUAL·AI·CALENDAR_DEVICE·CALENDAR_SERVER)별. 한 건도 없는 것은 빠진다. */
    List<LabelCount> byOrigin(MetricWindow window, boolean excludeTestUsers);

    /** 만든 지 얼마 만인가의 칸({@link DeletionAge#BUCKETS} 이름)별. 한 건도 없는 칸은 빠진다. */
    List<DeletionAge> ages(MetricWindow window, boolean excludeTestUsers);

    /** 만든 때부터 지운 때까지의 가운데 값(분). {@code omniOnly}면 Omni가 만든 것만. 없으면 {@code null}. */
    Double medianAgeMinutes(MetricWindow window, boolean omniOnly, boolean excludeTestUsers);
}

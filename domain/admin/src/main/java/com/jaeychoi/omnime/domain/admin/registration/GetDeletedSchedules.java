package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.admin.metrics.LabelCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 지운 일정 지표(소프트 삭제 뒤 남은 요구, 2026-10-28) — 얼마 만에, 누가, Omni가 만든 것이 얼마나. 묶음 숫자만 낸다. 합계는 지운 길별
 * 수를 더해 셈한다 — 합계를 따로 세면 두 질의 사이에 지운 일정이 끼어 합이 어긋난다.
 */
@RequiredArgsConstructor
public class GetDeletedSchedules {

    static final List<String> ACTORS = List.of("OWNER", "OTHER", "SERVER");
    static final List<String> ORIGINS = List.of("MANUAL", "AI", "CALENDAR_DEVICE", "CALENDAR_SERVER");

    private final DeletedSchedulesRepository deleted;

    public DeletedSchedules of(MetricWindow window, boolean excludeTestUsers) {
        List<DeletedVia> byVia = deleted.byVia(window, excludeTestUsers);
        long total = byVia.stream().mapToLong(DeletedVia::total).sum();
        long omni = byVia.stream().mapToLong(DeletedVia::omni).sum();
        Map<String, DeletionAge> ages = deleted.ages(window, excludeTestUsers).stream()
                .collect(Collectors.toMap(DeletionAge::bucket, Function.identity()));
        return new DeletedSchedules(
                window,
                total,
                omni,
                total == 0 ? 0 : (double) omni / total,
                byVia,
                filled(ACTORS, deleted.byActor(window, excludeTestUsers)),
                filled(ORIGINS, deleted.byOrigin(window, excludeTestUsers)),
                DeletionAge.BUCKETS.stream()
                        .map(bucket -> ages.getOrDefault(bucket, new DeletionAge(bucket, 0, 0)))
                        .toList(),
                deleted.medianAgeMinutes(window, false, excludeTestUsers),
                deleted.medianAgeMinutes(window, true, excludeTestUsers));
    }

    /** 정해진 이름은 0이어도 자리를 지킨다 — 화면이 칸을 빼먹지 않게. */
    private static List<LabelCount> filled(List<String> labels, List<LabelCount> counted) {
        Map<String, Long> byLabel = counted.stream().collect(Collectors.toMap(LabelCount::label, LabelCount::count));
        return labels.stream()
                .map(label -> new LabelCount(label, byLabel.getOrDefault(label, 0L)))
                .toList();
    }
}

package com.jaeychoi.omnime.domain.admin.registration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 일정 등록 › 직접 등록. 여는 것은 앱 이벤트, 저장은 서버 기록이다. 숫자마다의 뜻은 {@link ManualRegistrations}에 있다.
 *
 * <p>이벤트는 퍼널과 같은 포트로 센다 — 같은 이벤트를 두 질의가 다르게 세면 두 화면의 숫자가 어긋난다.
 */
@RequiredArgsConstructor
public class GetManualRegistrations {

    public static final String OPENED = "event_form_opened";
    public static final String SAVED_EVENT = "manual_event_created";
    public static final String ENTRY_KEY = "entry";

    /** 서버 기록으로 센 저장 단계의 이름. 앱이 보내는 이벤트 이름이 아니다. */
    public static final String SAVED = "saved";

    private final FunnelRepository events;
    private final RegistrationMetricsRepository registrations;

    public ManualRegistrations of(MetricWindow window, EventFilter filter) {
        FunnelStep opened = events.countSteps(
                        List.of(FunnelStepDefinition.single(OPENED)), window, FunnelMode.INDEPENDENT, filter)
                .getFirst();
        FunnelStep saved = registrations.manualSchedules(SAVED, window, filter.excludeTestUsers());
        return new ManualRegistrations(
                window,
                filter,
                FunnelStep.withRates(List.of(new FunnelStep("opened", opened.users(), opened.events()), saved)),
                entries(
                        events.breakDownBy(OPENED, ENTRY_KEY, window, filter),
                        events.breakDownBy(SAVED_EVENT, ENTRY_KEY, window, filter)));
    }

    /** 연 것이 많은 곳부터, 연 것 없이 저장만 있는 곳은 그 뒤에. */
    static List<ManualEntry> entries(List<FunnelValueCount> opens, List<FunnelValueCount> saves) {
        Map<String, FunnelValueCount[]> byEntry = new LinkedHashMap<>();
        opens.forEach(open -> byEntry.computeIfAbsent(open.value(), ignored -> new FunnelValueCount[2])[0] = open);
        saves.forEach(save -> byEntry.computeIfAbsent(save.value(), ignored -> new FunnelValueCount[2])[1] = save);
        List<ManualEntry> entries = new ArrayList<>(byEntry.size());
        byEntry.forEach((entry, counts) -> entries.add(ManualEntry.of(
                entry,
                counts[0] == null ? 0 : counts[0].events(),
                counts[0] == null ? 0 : counts[0].users(),
                counts[1] == null ? 0 : counts[1].events(),
                counts[1] == null ? 0 : counts[1].users())));
        return List.copyOf(entries);
    }
}

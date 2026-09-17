package com.jaeychoi.omnime.domain.admin.usage;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * DAU/WAU/MAU와 활성 대비 참여.
 *
 * <p><b>활성은 인증된 API 요청</b>({@code user_daily_activity})이라 앱 버전과 무관하다. <b>참여는 이벤트</b>라
 * 계측된 빌드만 센다. 두 출처가 다르다는 것을 응답의 이름이 그대로 말한다.
 */
@RequiredArgsConstructor
public class GetUsage {

    /** 앱을 연 것이 아니라 일정을 넣었거나 제안을 처리했거나 일정을 고친 것. */
    public static final List<String> ENGAGED_EVENTS =
            List.of("import_submitted", "manual_event_created", "proposal_accepted", "event_edited");

    private final UsageMetricsRepository metrics;

    public Usage of(MetricWindow window, boolean excludeTestUsers) {
        LocalDate firstDay = firstDay(window);
        LocalDate lastDay = lastDay(window);
        return new Usage(
                window,
                ENGAGED_EVENTS,
                metrics.activeUsersByDay(firstDay, lastDay, excludeTestUsers),
                metrics.activeVersusEngaged(firstDay, lastDay, excludeTestUsers));
    }

    static LocalDate firstDay(MetricWindow window) {
        return LocalDate.ofInstant(window.from(), ZoneOffset.UTC);
    }

    /** 끝은 반쯤 열린 경계라 자정에 딱 떨어지면 그 날은 들어가지 않는다. */
    static LocalDate lastDay(MetricWindow window) {
        return LocalDate.ofInstant(window.to().minusNanos(1), ZoneOffset.UTC);
    }
}

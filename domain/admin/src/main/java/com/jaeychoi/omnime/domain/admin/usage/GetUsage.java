package com.jaeychoi.omnime.domain.admin.usage;

import java.time.LocalDate;
import java.time.ZoneOffset;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * DAU/WAU/MAU와 활성 대비 참여.
 *
 * <p><b>활성은 인증된 API 요청</b>({@code user_daily_activity})이고 <b>참여는 일정을 캘린더에 등록한 것</b>이다(2026-09-29
 * 새 어드민). 둘 다 서버 기록이라 앱 버전과 무관하다 — 예전에는 참여를 앱 이벤트로 세어 계측된 빌드만 잡혔다. 등록의 뜻은
 * {@link ActiveUsersDay}에 있다.
 */
@RequiredArgsConstructor
public class GetUsage {

    private final UsageMetricsRepository metrics;

    public Usage of(MetricWindow window, boolean excludeTestUsers) {
        LocalDate firstDay = firstDay(window);
        LocalDate lastDay = lastDay(window);
        return new Usage(
                window,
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

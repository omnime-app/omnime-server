package com.jaeychoi.omnime.domain.admin.screentime;

/**
 * 화면 머문 시간의 요약. "한 번 사용"은 앱이 앞에 나왔다가 배경으로 간 한 번이다({@code app_backgrounded} 하나). 하루는 UTC 날짜이고
 * "사람·하루"는 그날 앱 이벤트를 하나라도 보낸 사람 하나다. 분모가 0이면 0이다.
 *
 * <ul>
 *   <li>{@code activeUsers} — 기간 안에 앱 이벤트를 보낸 사람.
 *   <li>{@code avgDailyForegroundSeconds} — {@code foreground_seconds} 합 ÷ 사람·하루.
 *   <li>{@code medianSessionSeconds} — 한 번 사용의 {@code foreground_seconds} 중앙값.
 *   <li>{@code avgSessionsPerUserDay} — 한 번 사용 수 ÷ 사람·하루.
 *   <li>{@code avgTabMovesPerSession} — 탭 이동 수 ÷ 한 번 사용 수. 탭 이동은 앱을 켜서 처음 보인 탭({@code via=app_start})을 뺀
 *       {@code tab_viewed}다.
 * </ul>
 */
public record ScreenTimeSummary(
        long activeUsers,
        double avgDailyForegroundSeconds,
        double medianSessionSeconds,
        double avgSessionsPerUserDay,
        double avgTabMovesPerSession) {}

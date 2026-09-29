package com.jaeychoi.omnime.domain.admin.usage;

import java.time.LocalDate;

/**
 * UTC 하루의 활성 지표. WAU·MAU는 그날로 끝나는 7일·30일 이동 구간이다.
 *
 * <p>{@code engaged}는 그날(UTC) <b>일정을 캘린더에 등록한 사람</b>이다(서버 기록) — 손으로 일정을 만들었거나
 * ({@code schedules.source = MANUAL}, 만든 시각), AI 제안이 캘린더에 들어갔다(눌러서·자동·고쳐서, 메신저 자동 포함, 정해진
 * 시각). 활성과 따로 센다 — 앱을 열지 않은 날 메신저 자동 등록만 있었던 사람도 참여다.
 */
public record ActiveUsersDay(LocalDate day, long dau, long wau, long mau, long engaged, double wauOverMau) {

    public static ActiveUsersDay of(LocalDate day, long dau, long wau, long mau, long engaged) {
        return new ActiveUsersDay(day, dau, wau, mau, engaged, mau == 0 ? 0d : (double) wau / mau);
    }
}

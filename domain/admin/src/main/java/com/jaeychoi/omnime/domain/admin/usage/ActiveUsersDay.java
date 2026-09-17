package com.jaeychoi.omnime.domain.admin.usage;

import java.time.LocalDate;

/**
 * UTC 하루의 활성 지표. WAU·MAU는 그날로 끝나는 7일·30일 이동 구간이다.
 *
 * <p>{@code engaged}는 그날(기기 시각의 UTC 날짜) 참여 이벤트를 보낸 사람이다 — 앱을 연 사람이 아니라
 * 일정을 넣었거나 제안을 처리한 사람. 계측된 빌드만 보내므로 활성보다 늦게 차오른다.
 */
public record ActiveUsersDay(LocalDate day, long dau, long wau, long mau, long engaged, double wauOverMau) {

    public static ActiveUsersDay of(LocalDate day, long dau, long wau, long mau, long engaged) {
        return new ActiveUsersDay(day, dau, wau, mau, engaged, mau == 0 ? 0d : (double) wau / mau);
    }
}

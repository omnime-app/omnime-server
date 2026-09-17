package com.jaeychoi.omnime.domain.admin.usage;

import java.time.LocalDate;

/**
 * 가입 주 하나의 D1/D7/D30 리텐션.
 *
 * <p><b>DN은 가입일(UTC) + N일 그 하루에 활성이었는지다</b> — "N일 이후 언젠가"가 아니다. 대상
 * ({@code eligible})은 그 날이 이미 끝난 사람뿐이라, 최근 코호트의 비율이 아직 오지 않은 날 때문에
 * 낮아 보이지 않는다. 대상이 0이면 비율은 의미가 없다.
 */
public record RetentionCohort(LocalDate weekStart, long users, Point d1, Point d7, Point d30) {

    public record Point(long eligible, long retained, double rate) {

        public static Point of(long eligible, long retained) {
            return new Point(eligible, retained, eligible == 0 ? 0d : (double) retained / eligible);
        }
    }
}

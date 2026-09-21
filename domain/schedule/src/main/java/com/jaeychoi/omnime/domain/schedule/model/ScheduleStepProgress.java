package com.jaeychoi.omnime.domain.schedule.model;

/**
 * 달력 칸과 목록이 읽는 두 숫자. 칸에는 "2/5"만 뜨므로 단계의 제목까지 실어 보낼 까닭이 없다.
 *
 * @param total 단계 수
 * @param done 그중 체크한 수
 */
public record ScheduleStepProgress(int total, int done) {

    public static ScheduleStepProgress none() {
        return new ScheduleStepProgress(0, 0);
    }
}

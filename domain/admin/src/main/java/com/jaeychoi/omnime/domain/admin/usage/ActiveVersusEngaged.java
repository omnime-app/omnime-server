package com.jaeychoi.omnime.domain.admin.usage;

/**
 * 기간 안의 활성 사용자와 그중 일정을 캘린더에 등록한 사용자({@link ActiveUsersDay}의 참여와 같은 뜻). 참여는 활성의 부분집합으로 센다 — 그래야 비율이 1을 넘지
 * 않고 "연 사람 중 몇이 무언가를 했나"로 읽힌다.
 */
public record ActiveVersusEngaged(long activeUsers, long engagedUsers, double engagedRate) {

    public static ActiveVersusEngaged of(long activeUsers, long engagedUsers) {
        return new ActiveVersusEngaged(
                activeUsers, engagedUsers, activeUsers == 0 ? 0d : (double) engagedUsers / activeUsers);
    }
}

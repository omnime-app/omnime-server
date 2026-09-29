package com.jaeychoi.omnime.domain.admin.usage;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 사용량·리텐션 집계. 활성은 {@code user_daily_activity}, 참여(일정 등록)는 {@code schedules}·{@code interpretations}에서
 * 읽는다. 둘 다 서버 기록이라 앱 버전과 무관하다.
 */
public interface UsageMetricsRepository {

    /** {@code firstDay}부터 {@code lastDay}까지(둘 다 포함) UTC 날짜마다 DAU·WAU·MAU·참여(일정 등록) 사용자. */
    List<ActiveUsersDay> activeUsersByDay(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers);

    /** 날짜 범위의 활성 사용자와, 그중 같은 날짜 범위에 일정을 캘린더에 등록한 사용자. */
    ActiveVersusEngaged activeVersusEngaged(LocalDate firstDay, LocalDate lastDay, boolean excludeTestUsers);

    /**
     * {@code [signupFrom, signupTo)}에 가입한 사용자를 UTC 주(월요일 시작)로 묶는다. {@code today} 이전에
     * 끝난 날만 리텐션 대상(eligible)이다.
     */
    List<RetentionCohort> retentionCohorts(
            Instant signupFrom, Instant signupTo, LocalDate today, boolean excludeTestUsers);
}

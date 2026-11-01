package com.jaeychoi.omnime.infrastructure.persistence.team;

/**
 * <b>보이는 모임 조건 한 곳</b>(재설계 PR-D, 설계 6절·7절). 모임은 지우지 않고 지움 표시({@code teams.deleted_at})로 남고, 운영자가 숨긴 모임
 * ({@code moderated_hidden_at})도 앱과 Omni에는 없는 모임이다. 모임·멤버·초대·투표·연동·근무 종료 알림·되살리기·달력·Omni 가시성이 모두 이
 * 조건을 쓴다 — <b>정리 작업만 예외</b>다(숨긴 삭제 대기 모임도 정리한다, 설계 8절).
 *
 * <p>모임 일정은 일정 칸 대신 모임 상태를 조인해 숨는다 — 삭제 대기 · 지움 · 운영자 숨김인 모임의 일정은 모두에게서 빠진다(전에는 일정마다
 * {@code team_hidden_at}을 찍었다). JPQL 쪽 같은 조건은 {@code ScheduleJpaRepository.TEAM_SCHEDULE_SHOWN}이다(엔티티 이름으로 적어야 해서
 * 따로 둔다 — 둘을 함께 고친다. 일정 저장소 시험이 숨긴 모임의 일정을 두 길로 읽어 본다).
 */
public final class VisibleTeams {

    /** 별칭 {@code t}의 {@link #visible} — 주석(annotation)의 조회문처럼 상수가 필요한 자리가 쓴다. */
    public static final String VISIBLE_T = "(t.deleted_at IS NULL AND t.moderated_hidden_at IS NULL)";

    private VisibleTeams() {}

    /** 이 별칭의 {@code teams} 줄이 보이는 모임이다. */
    public static String visible(String team) {
        return "(" + team + ".deleted_at IS NULL AND " + team + ".moderated_hidden_at IS NULL)";
    }

    /** 이 별칭의 {@code teams} 줄이 그 모임 일정을 숨기는 모임이다 — 삭제 대기이거나 보이지 않는다. */
    public static String hidesSchedules(String team) {
        return "(" + team + ".status = 'PENDING_DELETE' OR NOT " + visible(team) + ")";
    }

    /**
     * 이 별칭의 {@code schedules} 줄이 숨은 모임의 일정이 아니다(개인 일정이거나 보이는 진행·끝난 모임의 일정). 일정 목록·달력이 붙인다.
     * {@code team_schedules}의 PK와 {@code teams}의 PK로 짚는 반조인이라 {@code (user_id, start_at)} 계획을 흔들지 않는다.
     */
    public static String scheduleShown(String schedule) {
        return "(NOT EXISTS (SELECT 1 FROM team_schedules hts JOIN teams ht ON ht.id = hts.team_id"
                + " WHERE hts.schedule_id = " + schedule + ".id AND " + hidesSchedules("ht") + "))";
    }
}

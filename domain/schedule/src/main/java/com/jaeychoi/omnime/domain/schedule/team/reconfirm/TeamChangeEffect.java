package com.jaeychoi.omnime.domain.schedule.team.reconfirm;

import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/**
 * 모임 일정이 바뀌었을 때 할 일. 성격마다 다르다(모임 일정 성격 설계 10/04 정함 Q2·Q3).
 *
 * <ul>
 *   <li>기본 — 날짜·시간·종일·반복이 바뀌면 다시 묻는다.
 *   <li>여정 — 기간(시작하는 날·끝나는 날)이 바뀔 때만 다시 묻는다. 코스는 이 길을 지나지 않는다(코스 시각은 묻지 않는다).
 *   <li>할 일 — 마감이 바뀌어도 묻지 않고 알리기만.
 *   <li>챌린지 — 하는 날(반복 규칙·요일·반복 끝·시작하는 날)이 바뀔 때만 다시 묻고, 시각만 바뀌면 알리기만.
 *   <li>기념일 — 묻지 않고 알리기만.
 * </ul>
 *
 * 장소만 바뀌면 알리기만, 제목·메모는 아무것도 하지 않는다.
 */
public enum TeamChangeEffect {
    /** 바꾼 사람·주인을 뺀 참여자에게 다시 묻는다(알림도 간다). */
    RECONFIRM,
    /** 알리기만 한다. */
    NOTIFY_ONLY,
    /** 아무것도 하지 않는다. */
    NONE;

    public static TeamChangeEffect decide(TeamCategoryType type, TeamScheduleChange change) {
        if (!change.touchesTime()) {
            return change.locationChanged() ? NOTIFY_ONLY : NONE;
        }
        return switch (type) {
            case PLAIN -> RECONFIRM;
            case ITINERARY -> change.startDayChanged() || change.endDayChanged() ? RECONFIRM : NOTIFY_ONLY;
            case TODO, ANNIVERSARY -> NOTIFY_ONLY;
            case CHALLENGE -> change.daysChanged() || change.startDayChanged() ? RECONFIRM : NOTIFY_ONLY;
        };
    }
}

package com.jaeychoi.omnime.domain.admin.feature;

/**
 * 서버 기록으로 세는 기능 항목. 모두 기간 안에 일어난 것이다.
 *
 * <ul>
 *   <li>{@code memo_requests} — 메모장 메모를 함께 보낸 요청(사용자가 보낸 요청, 다시 보내기 제외). 사람은 보낸 사람.
 *   <li>{@code share_links_created} — 새로 만든 공유 링크({@code schedule_share_links}). 사람은 만든 사람.
 *   <li>{@code share_joins} — 공유 링크로 일정에 들어온 것({@code schedule_members.joined_via}). 사람은 들어온 사람.
 *   <li>{@code calendar_accounts_connected} — 서버가 읽는 캘린더(네이버·CalDAV)를 연결한 것({@code calendar_import_accounts}).
 *   <li>{@code calendar_events_linked} — 바깥 캘린더 일정과 새로 이어진 우리 일정({@code calendar_sync_links}). 가져오기·
 *       내보내기 모두다.
 *   <li>{@code course_stops_added} — 여정에 더해진 코스({@code schedule_course_stops}). 사람은 여정의 주인.
 *   <li>{@code course_edits_registered} — 캘린더에 들어간 코스 고치기 제안({@code EDIT_COURSE}, 정해진 시각 기준).
 *   <li>{@code challenge_checks} — 챌린지 성격 일정의 체크({@code schedule_completions}). 사람은 일정의 주인.
 * </ul>
 */
public enum ServerFeature {
    MEMO_REQUESTS("memo_requests"),
    SHARE_LINKS_CREATED("share_links_created"),
    SHARE_JOINS("share_joins"),
    CALENDAR_ACCOUNTS_CONNECTED("calendar_accounts_connected"),
    CALENDAR_EVENTS_LINKED("calendar_events_linked"),
    COURSE_STOPS_ADDED("course_stops_added"),
    COURSE_EDITS_REGISTERED("course_edits_registered"),
    CHALLENGE_CHECKS("challenge_checks");

    private final String label;

    ServerFeature(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}

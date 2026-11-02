package com.jaeychoi.omnime.domain.admin.feature;

/**
 * 서버 기록으로 세는 기능 항목. 모두 기간 안에 일어난 것이다.
 *
 * <ul>
 *   <li>{@code memo_requests} — 메모장 메모를 함께 보낸 요청(사용자가 보낸 요청, 다시 보내기 제외). 사람은 보낸 사람.
 *   <li>{@code share_links_created} — 새로 만든 공유 링크({@code schedule_share_links}). 사람은 만든 사람.
 *   <li>{@code share_joins} — 공유 링크로 일정에 들어온 것({@code schedule_members.joined_via}). 사람은 들어온 사람.
 *   <li>{@code calendar_accounts_connected} — 서버가 읽는 캘린더(네이버·CalDAV)를 연결한 것({@code calendar_connections}의
 *       서버 연결).
 *   <li>{@code calendar_events_linked} — 서버가 읽는 캘린더의 일정과 새로 이어진 우리 일정({@code calendar_event_links}의 서버
 *       연결 이음). 기기 캘린더(아이폰)의 짝은 세지 않는다 — 지금까지 센 것과 같다.
 *   <li>{@code course_stops_saved} — 저장된 코스 줄({@code schedule_course_stops}, 만든 때). 사람은 여정의 주인. 앱 이벤트
 *       {@code course_stops_added}(코스를 더한 손짓)와 이름이 겹치지 않게 {@code saved}로 둔다 — 콘솔이 이름으로 항목을 찾는다.
 *   <li>{@code course_edits_registered} — 캘린더에 들어간 코스 고치기 제안({@code EDIT_COURSE}, 정해진 시각 기준).
 *   <li>{@code challenge_checks} — 챌린지 성격(모임 일정은 모임 성격, 아니면 종류) 일정의 체크({@code schedule_checks}, 사람마다 회차마다
 *       한 줄 — 함께하는 챌린지는 체크한 사람마다 센다). 사람은 체크한 사람. 재설계(2026-11-01) 전에는 완료 기록
 *       ({@code schedule_completions}) 한 줄을 일정의 주인으로 셌다.
 * </ul>
 */
public enum ServerFeature {
    MEMO_REQUESTS("memo_requests"),
    SHARE_LINKS_CREATED("share_links_created"),
    SHARE_JOINS("share_joins"),
    CALENDAR_ACCOUNTS_CONNECTED("calendar_accounts_connected"),
    CALENDAR_EVENTS_LINKED("calendar_events_linked"),
    COURSE_STOPS_SAVED("course_stops_saved"),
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

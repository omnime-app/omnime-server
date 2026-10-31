package com.jaeychoi.omnime.domain.user.notification;

/**
 * 알림 설정에서 <b>따로 쓸 수 있는 칸</b> 하나. {@link NotificationSettingsPatch}가 이번 요청이 실제로
 * 건드리는 칸을 이걸로 지목한다.
 *
 * <p>칸을 열거하는 이유는 부분 변경(PATCH)이 서로를 덮지 않게 하기 위해서다. 설정을 통째로 읽어
 * 통째로 쓰면, 알림 하나를 끄는 요청이 그 사이에 다른 요청이 끈 알림을 자기가 읽어 둔 <b>켜짐</b>으로
 * 되돌려 놓는다 — 사용자는 껐다고 들었는데 알림은 계속 온다.
 *
 * <p>{@code MARKETING_AGREED_AT}만 boolean이 아니다. 비어 있음이 "미동의"라는 값이라, "안 바꾼다"를
 * {@code null}로 나타낼 수 없어서 여기서 이름으로 구분한다.
 */
public enum NotificationSettingsField {
    PUSH_ENABLED,
    REQUESTED_ANALYSIS_ENABLED,
    EVENT_REMINDER_ENABLED,
    HELD_REQUEST_ENABLED,
    SHARED_CHALLENGE_ENABLED,
    TEAM_ENABLED,
    SHIFT_OVERTIME_ASK_ENABLED,
    MARKETING_PUSH_ENABLED,
    MARKETING_AGREED_AT
}

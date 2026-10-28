package com.jaeychoi.omnime.domain.support.investigate;

/**
 * 조사에서 사용자에게 안내할 것. 조사 결과의 글은 사용자에게 가지 않는다 — 이 코드값 하나만 넘어가고, 안내 문장은 미리 써 둔 것이다(기획 0절
 * ②). 받치는 근거가 없으면 {@link #NONE}이 된다.
 */
public enum UserGuidance {
    /** 다른 캘린더와의 연결이 끊겼다. */
    RECONNECT_CALENDAR,
    /** 메신저 연동이 끊겼다. */
    RECONNECT_MESSENGER,
    /** 알림이 꺼져 있거나 기기에서 막혔다. */
    CHECK_NOTIFICATIONS,
    /** 낡은 앱 버전이다. */
    UPDATE_APP,
    NONE;

    public static UserGuidance parse(String value) {
        if (value == null) {
            return NONE;
        }
        for (UserGuidance guidance : values()) {
            if (guidance.name().equalsIgnoreCase(value.strip())) {
                return guidance;
            }
        }
        return NONE;
    }
}

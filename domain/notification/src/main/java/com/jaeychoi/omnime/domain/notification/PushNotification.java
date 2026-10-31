package com.jaeychoi.omnime.domain.notification;

import java.util.Map;

/**
 * 보낼 내용. 제공자 중립이다 — APNs의 {@code aps}도 FCM의 {@code notification}도 여기 이름으로 들어오지
 * 않는다. 그 모양으로 옮기는 일은 어댑터가 한다.
 *
 * <p>{@code data}는 앱이 탭했을 때 어디로 갈지 정하는 값들이다(일정 id 등). 문자열만 담는 이유는 두
 * 제공자 모두 사용자 데이터를 문자열 맵으로만 실어 나르기 때문이다.
 *
 * <p>{@code actions}는 알림에 붙는 버튼 묶음의 이름이다(iOS 알림 카테고리, APNs {@code aps.category}). 버튼의 모양·이름은 앱이 그 이름으로
 * 미리 등록해 둔다 — 서버는 어느 묶음인지만 고른다. 버튼이 없는 알림은 비어 있다.
 */
public record PushNotification(String title, String body, Map<String, String> data, String actions) {

    public PushNotification {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Push notification title must not be blank");
        }
        data = data == null ? Map.of() : Map.copyOf(data);
        actions = actions == null || actions.isBlank() ? null : actions;
    }

    /** 버튼이 없는 알림. */
    public PushNotification(String title, String body, Map<String, String> data) {
        this(title, body, data, null);
    }

    public static PushNotification of(String title, String body) {
        return new PushNotification(title, body, Map.of());
    }
}

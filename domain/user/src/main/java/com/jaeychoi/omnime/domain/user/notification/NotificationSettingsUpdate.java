package com.jaeychoi.omnime.domain.user.notification;

/** 부분 변경 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다. */
public record NotificationSettingsUpdate(
        Boolean pushEnabled,
        Boolean requestedAnalysisEnabled,
        Boolean eventReminderEnabled,
        Boolean heldRequestEnabled,
        Boolean marketingPushEnabled,
        Boolean marketingEnabled,
        Boolean sharedChallengeEnabled,
        Boolean teamEnabled,
        Boolean shiftOvertimeAskEnabled) {

    /** 근무 연장 묻기 갈래가 생기기 전의 모양 — 그 갈래는 그대로 둔다. */
    public NotificationSettingsUpdate(
            Boolean pushEnabled,
            Boolean requestedAnalysisEnabled,
            Boolean eventReminderEnabled,
            Boolean heldRequestEnabled,
            Boolean marketingPushEnabled,
            Boolean marketingEnabled,
            Boolean sharedChallengeEnabled,
            Boolean teamEnabled) {
        this(
                pushEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingEnabled,
                sharedChallengeEnabled,
                teamEnabled,
                null);
    }

    /** 함께하는 챌린지·모임 갈래가 생기기 전의 모양 — 그 갈래들은 그대로 둔다. */
    public NotificationSettingsUpdate(
            Boolean pushEnabled,
            Boolean requestedAnalysisEnabled,
            Boolean eventReminderEnabled,
            Boolean heldRequestEnabled,
            Boolean marketingPushEnabled,
            Boolean marketingEnabled) {
        this(
                pushEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingEnabled,
                null,
                null,
                null);
    }

    /**
     * 마케팅 수신만 바꾼다. 약관 동의 경로가 쓰는 자리다 — 나머지를 {@code null}로 늘어놓으면 갈래가
     * 늘 때마다 이 줄이 함께 길어지고, 그중 하나를 잘못 적으면 사용자가 켜 둔 알림이 조용히 꺼진다.
     */
    public static NotificationSettingsUpdate marketingOnly(boolean agreed) {
        return new NotificationSettingsUpdate(null, null, null, null, null, agreed);
    }

    /** 마스터 스위치만 바꾼다. 갈래별 선택은 그대로 남아, 다시 켜면 끄기 전 상태로 돌아온다. */
    public static NotificationSettingsUpdate pushOnly(boolean enabled) {
        return new NotificationSettingsUpdate(enabled, null, null, null, null, null);
    }
}

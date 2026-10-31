package com.jaeychoi.omnime.domain.user.notification;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * 알림 수신 설정.
 *
 * <p>{@code pushEnabled}가 마스터 스위치고, 그 아래 갈래가 각자의 스위치를 갖는다. 갈래를 나눈
 * 기준은 사용자가 그 알림을 어떻게 만나는가다. 메신저 연동에서 찾은 일정은 모임에 올라와 "모임" 갈래로
 * 간다(2026-10-05, 옛 "연동 일정" 갈래는 지웠다). 마스터가 꺼져 있으면 아래 값이 무엇이든 아무것도 보내지 않는다.
 *
 * <p>마케팅 수신은 별도 동의 이력이 필요해서 갈래가 아니라 따로 둔다. 수신 여부는
 * {@code marketingAgreedAt} 하나가 진실이다 — 값이 있으면 동의, 비어 있으면 미동의다. 정보통신망법상
 * 남겨야 하는 것이 동의 시각이라, 같은 사실을 boolean으로 한 번 더 들고 있으면 둘이 어긋날 수 있고
 * 그때 어느 쪽이 맞는지 판단할 근거가 없다.
 */
public record NotificationSettings(
        UUID userId,
        boolean pushEnabled,
        boolean requestedAnalysisEnabled,
        boolean eventReminderEnabled,
        boolean heldRequestEnabled,
        boolean marketingPushEnabled,
        Instant marketingAgreedAt,
        boolean sharedChallengeEnabled,
        boolean teamEnabled,
        boolean shiftOvertimeAskEnabled) {

    /** 근무 연장 묻기 갈래가 생기기 전의 모양. 새 갈래는 켜진 채로 시작한다. */
    public NotificationSettings(
            UUID userId,
            boolean pushEnabled,
            boolean requestedAnalysisEnabled,
            boolean eventReminderEnabled,
            boolean heldRequestEnabled,
            boolean marketingPushEnabled,
            Instant marketingAgreedAt,
            boolean sharedChallengeEnabled,
            boolean teamEnabled) {
        this(
                userId,
                pushEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingAgreedAt,
                sharedChallengeEnabled,
                teamEnabled,
                true);
    }

    /** 함께하는 챌린지·모임 갈래가 생기기 전의 모양. 새 갈래는 켜진 채로 시작한다. */
    public NotificationSettings(
            UUID userId,
            boolean pushEnabled,
            boolean requestedAnalysisEnabled,
            boolean eventReminderEnabled,
            boolean heldRequestEnabled,
            boolean marketingPushEnabled,
            Instant marketingAgreedAt) {
        this(
                userId,
                pushEnabled,
                requestedAnalysisEnabled,
                eventReminderEnabled,
                heldRequestEnabled,
                marketingPushEnabled,
                marketingAgreedAt,
                true,
                true);
    }

    /**
     * 새 사용자는 모두 켜진 상태로 시작한다. 갈래를 나누기 전에 가입한 사용자도 마이그레이션이 같은
     * 값을 넣어 두므로, 이 배포가 켜져 있던 알림을 조용히 끄는 일은 없다.
     */
    public static NotificationSettings defaults(UUID userId) {
        return of(userId, true, null);
    }

    /** 갈래를 모두 켠 설정. 갈래별 선택이 없던 시절과 같은 상태다. */
    public static NotificationSettings of(UUID userId, boolean pushEnabled, Instant marketingAgreedAt) {
        return new NotificationSettings(userId, pushEnabled, true, true, true, true, marketingAgreedAt);
    }

    public boolean marketingEnabled() {
        return marketingAgreedAt != null;
    }

    /**
     * 이번 요청이 쓰려는 값과 <b>실제로 건드리는 칸</b>을 함께 만든다.
     *
     * <p>칸을 함께 넘기는 이유는 부분 변경이 서로를 덮지 않게 하기 위해서다. 설정을 통째로 쓰면,
     * 알림 하나를 끄는 요청이 그 사이에 다른 요청이 끈 알림을 자기가 읽어 둔 켜짐으로 되돌린다.
     *
     * <p>마스터를 다시 켜는 요청은 갈래를 지정하지 않아도 갈래 칸까지 쓴다 — 되돌림이 이 요청의
     * 뜻이기 때문이다({@link #applying} 참고). 동의 시각은 {@code marketingEnabled}를 말한 요청만 쓴다.
     */
    public NotificationSettingsPatch patching(NotificationSettingsUpdate update, Instant now) {
        boolean reopened = Boolean.TRUE.equals(update.pushEnabled()) && !pushEnabled;
        Set<NotificationSettingsField> changed = EnumSet.noneOf(NotificationSettingsField.class);
        addIf(changed, NotificationSettingsField.PUSH_ENABLED, update.pushEnabled() != null);
        addIf(
                changed,
                NotificationSettingsField.REQUESTED_ANALYSIS_ENABLED,
                reopened || update.requestedAnalysisEnabled() != null);
        addIf(
                changed,
                NotificationSettingsField.EVENT_REMINDER_ENABLED,
                reopened || update.eventReminderEnabled() != null);
        addIf(changed, NotificationSettingsField.HELD_REQUEST_ENABLED, reopened || update.heldRequestEnabled() != null);
        addIf(
                changed,
                NotificationSettingsField.SHARED_CHALLENGE_ENABLED,
                reopened || update.sharedChallengeEnabled() != null);
        addIf(changed, NotificationSettingsField.TEAM_ENABLED, reopened || update.teamEnabled() != null);
        addIf(
                changed,
                NotificationSettingsField.SHIFT_OVERTIME_ASK_ENABLED,
                reopened || update.shiftOvertimeAskEnabled() != null);
        addIf(changed, NotificationSettingsField.MARKETING_PUSH_ENABLED, update.marketingPushEnabled() != null);
        addIf(changed, NotificationSettingsField.MARKETING_AGREED_AT, update.marketingEnabled() != null);
        return new NotificationSettingsPatch(applying(update, now), changed);
    }

    private static void addIf(Set<NotificationSettingsField> changed, NotificationSettingsField field, boolean write) {
        if (write) {
            changed.add(field);
        }
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다.
     *
     * <p><b>마스터를 껐다 켜면 갈래가 모두 켜진 상태로 돌아온다.</b> 마스터를 끄는 것은 "당분간 전부
     * 그만"이고 다시 켜는 것은 "이제 받겠다"라, 그 사이에 무엇을 꺼 두었는지를 기억해 두면 사용자는
     * 다시 켰는데도 오지 않는 알림을 만난다 — 몇 달 전에 자기가 무엇을 껐는지 기억하는 사람은 없다.
     * 같은 요청이 갈래를 함께 지정했다면 그쪽이 우선이다.
     *
     * <p>광고성 푸시는 이 되돌림에서 빠진다. 꺼 두었던 것을 우리가 켜 주면 사용자가 명시적으로
     * 거절한 광고가 다시 나가는 것이고, 그것은 다른 갈래를 되살리는 것과 무게가 다르다.
     *
     * <p>마케팅 수신 동의는 켜는 순간의 시각을 기록하고 끄면 비운다. 이미 켜져 있는데 다시 켜면 처음
     * 동의한 시각을 그대로 둔다 — 동의 시각은 갱신 대상이 아니다.
     */
    private NotificationSettings applying(NotificationSettingsUpdate update, Instant now) {
        boolean newPushEnabled = applied(update.pushEnabled(), pushEnabled);
        boolean reopened = newPushEnabled && !pushEnabled;
        return new NotificationSettings(
                userId,
                newPushEnabled,
                applied(update.requestedAnalysisEnabled(), reopened || requestedAnalysisEnabled),
                applied(update.eventReminderEnabled(), reopened || eventReminderEnabled),
                applied(update.heldRequestEnabled(), reopened || heldRequestEnabled),
                applied(update.marketingPushEnabled(), marketingPushEnabled),
                marketingAgreedAtAfter(update.marketingEnabled(), now),
                applied(update.sharedChallengeEnabled(), reopened || sharedChallengeEnabled),
                applied(update.teamEnabled(), reopened || teamEnabled),
                applied(update.shiftOvertimeAskEnabled(), reopened || shiftOvertimeAskEnabled));
    }

    /**
     * 모든 채널을 끈 설정. 탈퇴 정리가 쓰는 자리다.
     *
     * <p><b>행을 지우지 않고 스위치만 내리는 이유는 {@code marketingAgreedAt} 때문이다.</b> 그것은
     * 설정이 아니라 광고성 정보 수신에 동의했다는 의사표시의 증거이고, 정보통신망법상 남겨야 하는
     * 것이 바로 그 시각이다. 행을 지우면 동의한 적이 있다는 사실 자체가 사라진다 —— 나중에 그
     * 발송이 문제가 됐을 때 근거를 댈 수 없게 된다.
     *
     * <p>동의 시각 칸은 아예 쓰지 않는다. 값을 그대로 옮겨 적는 것과 결과는 같아 보이지만, 쓰지
     * 않으면 정리가 도는 사이에 다른 경로가 남긴 동의 시각을 이 요청이 읽어 둔 옛 값으로 되돌릴 수
     * 없다.
     *
     * <p>마스터 하나만 내리지 않고 갈래까지 전부 내린다. 마스터를 다시 켜면 갈래가 함께 되살아나기
     * 때문인데({@link #applying} 참고), 탈퇴한 계정에는 그 되살아남이 일어날 이유가 없어야 한다.
     */
    public NotificationSettingsPatch silencing() {
        return new NotificationSettingsPatch(
                new NotificationSettings(
                        userId, false, false, false, false, false, marketingAgreedAt, false, false, false),
                EnumSet.complementOf(EnumSet.of(NotificationSettingsField.MARKETING_AGREED_AT)));
    }

    /**
     * 탈퇴 정리가 끈 채널을 되살린 설정. 탈퇴 유예 중인 계정을 복구하는 자리다.
     *
     * <p><b>광고성 푸시는 되살리지 않는다.</b> 사용자가 다시 켜기 전에는 광고가 나가지 않아야 한다 —
     * {@link #applying}이 마스터를 다시 켤 때 광고성 푸시를 빼는 것과 같은 이유다. 동의 시각 칸은
     * {@link #silencing}과 같은 이유로 쓰지 않는다.
     */
    public NotificationSettingsPatch reopening() {
        return new NotificationSettingsPatch(
                new NotificationSettings(userId, true, true, true, true, false, marketingAgreedAt, true, true, true),
                EnumSet.complementOf(EnumSet.of(NotificationSettingsField.MARKETING_AGREED_AT)));
    }

    private static boolean applied(Boolean requested, boolean current) {
        return requested != null ? requested : current;
    }

    private Instant marketingAgreedAtAfter(Boolean requested, Instant now) {
        if (Boolean.TRUE.equals(requested)) {
            return marketingEnabled() ? marketingAgreedAt : now;
        }
        if (Boolean.FALSE.equals(requested)) {
            return null;
        }
        return marketingAgreedAt;
    }
}

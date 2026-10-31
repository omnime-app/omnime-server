package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsField;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsPatch;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaNotificationSettingsRepository implements NotificationSettingsRepository {

    private final NotificationSettingsJpaRepository notificationSettings;

    @Override
    public Optional<NotificationSettings> findByUserId(UUID userId) {
        return notificationSettings.findById(userId).map(NotificationSettingsEntity::toDomain);
    }

    /**
     * 쓰고 나서 다시 읽는다. 조건부 upsert는 바뀐 행을 돌려주지 못하고, 이 요청이 쓰지 않은 칸은 다른
     * 요청이 바꿔 놓았을 수 있어 넘긴 값을 그대로 돌려주면 사실이 아니게 된다.
     *
     * <p>쓸 칸이 없는 패치("없으면 만들어라")는 <b>먼저 읽어 보고 있으면 거기서 끝낸다.</b> 설정 화면을
     * 여는 것이 그 경로인데, upsert로 보내면 읽기 하나가 매번 행을 잠그고 WAL을 남긴다. 없을 때만
     * upsert로 내려가므로 두 요청이 같은 사용자의 첫 설정을 동시에 만들어도 여전히 한쪽이 죽지 않는다.
     */
    @Override
    public NotificationSettings apply(NotificationSettingsPatch patch) {
        NotificationSettings values = patch.values();
        if (patch.changed().isEmpty()) {
            Optional<NotificationSettings> existing = findByUserId(values.userId());
            if (existing.isPresent()) {
                return existing.get();
            }
        }
        notificationSettings.upsert(
                values.userId(),
                values.pushEnabled(),
                values.requestedAnalysisEnabled(),
                values.eventReminderEnabled(),
                values.heldRequestEnabled(),
                values.marketingPushEnabled(),
                // DB 눈금은 마이크로초다. 그대로 두면 저장이 돌려준 값과 다시 읽은 값이 갈린다 —
                // 심는 쪽에서 접어 두 값을 같게 만든다. 내림인 이유는 동의 시각이 실제보다 뒤로
                // 밀려서는 안 되기 때문이다.
                values.marketingAgreedAt() == null
                        ? null
                        : values.marketingAgreedAt().truncatedTo(ChronoUnit.MICROS),
                values.sharedChallengeEnabled(),
                values.teamEnabled(),
                values.shiftOvertimeAskEnabled(),
                patch.writes(NotificationSettingsField.PUSH_ENABLED),
                patch.writes(NotificationSettingsField.REQUESTED_ANALYSIS_ENABLED),
                patch.writes(NotificationSettingsField.EVENT_REMINDER_ENABLED),
                patch.writes(NotificationSettingsField.HELD_REQUEST_ENABLED),
                patch.writes(NotificationSettingsField.MARKETING_PUSH_ENABLED),
                patch.writes(NotificationSettingsField.MARKETING_AGREED_AT),
                patch.writes(NotificationSettingsField.SHARED_CHALLENGE_ENABLED),
                patch.writes(NotificationSettingsField.TEAM_ENABLED),
                patch.writes(NotificationSettingsField.SHIFT_OVERTIME_ASK_ENABLED));
        return findByUserId(values.userId())
                .orElseThrow(() -> new IllegalStateException(
                        "notification settings vanished right after they were written: userId=" + values.userId()));
    }
}

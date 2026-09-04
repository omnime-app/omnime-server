package com.jaeychoi.omnime.domain.user.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;

import lombok.RequiredArgsConstructor;

/**
 * 알림 설정 부분 변경. 설정 행이 아직 없으면(최초 변경) 기본값에서 시작해 변경분을 적용한다.
 *
 * <p><b>요청이 말한 칸만 쓴다.</b> 읽어 둔 설정을 통째로 다시 쓰면, 알림 하나를 끄는 요청이 그 사이에
 * 다른 요청이 끈 알림을 켜짐으로 되돌린다 — 사용자는 껐다는 응답을 받고도 알림을 계속 받는다.
 * 어느 칸을 쓸지는 {@link NotificationSettings#patching}이 정하고, 저장은 그 칸만 건드린다.
 *
 * <p><b>설정과 동의 이력이 한 트랜잭션이다.</b> 마케팅 수신을 끄는 요청은 설정과 철회 이력 두 곳을
 * 쓰는데, 나뉘어 있으면 이력만 남고 설정은 안 바뀐 상태나 그 반대가 남는다. 동의·철회 시각은
 * 정보통신망법상 근거라 설정과 어긋나서는 안 된다.
 *
 * <p>시각은 {@link Clock}을 주입받아 얻는다. 도메인이 직접 {@code Instant.now()}를 부르면 테스트에서
 * 결과를 고정할 수 없다.
 */
@RequiredArgsConstructor
public class UpdateNotificationSettings {

    private final UserRepository users;
    private final NotificationSettingsRepository settings;
    private final UserConsentRepository consents;
    private final Clock clock;

    @Transactional
    public NotificationSettings update(UUID userId, NotificationSettingsUpdate update) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        NotificationSettings current =
                settings.findByUserId(userId).orElseGet(() -> NotificationSettings.defaults(userId));
        Instant now = clock.instant();
        NotificationSettings updated = settings.apply(current.patching(update, now));
        recordMarketingConsentChange(userId, current, updated, now);
        return updated;
    }

    /**
     * 설정 화면에서 켜고 끈 것도 동의 이력에 남긴다.
     *
     * <p>여기서 남기지 않으면 이력에는 가입 때의 동의만 있고 철회가 없다 — "이 사용자가 언제 수신을
     * 거부했는가"에 답할 수 없게 된다. 정보통신망법이 보관을 요구하는 것은 동의와 철회 양쪽이고,
     * {@code marketing_agreed_at}은 현재 상태 하나만 들고 있어 철회 시점을 남기지 못한다.
     *
     * <p>실제로 바뀐 때만 남긴다. 같은 값을 다시 보내는 것은 사용자가 한 선언이 아니라 요청이 겹친
     * 것이고, 그것까지 쌓으면 이력에서 진짜 철회 시점을 찾기 어려워진다.
     *
     * <p>버전은 항상 {@code null}이다. {@link ConsentType#MARKETING}에는 동의할 문서가 없다.
     */
    private void recordMarketingConsentChange(
            UUID userId, NotificationSettings before, NotificationSettings after, Instant now) {
        if (before.marketingEnabled() == after.marketingEnabled()) {
            return;
        }
        consents.saveAll(List.of(new UserConsent(userId, ConsentType.MARKETING, after.marketingEnabled(), null, now)));
    }
}

package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawnUser;
import com.jaeychoi.omnime.domain.user.auth.exception.InvalidRestoreTokenException;
import com.jaeychoi.omnime.domain.user.auth.model.SignInResult;
import com.jaeychoi.omnime.domain.user.auth.port.RestoreTokenService;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴 유예 중인 계정을 되살린다.
 *
 * <p><b>복구 토큰 하나만 믿는다.</b> 토큰은 소셜 인증을 막 마친 사람에게 로그인이 발급한 것이라, 이 토큰을
 * 들고 왔다는 것이 곧 그 계정의 주인이라는 뜻이다.
 *
 * <p>되살리는 것은 계정과 알림이다. 탈퇴 정리가 끊은 연동·기기 토큰은 되살리지 않는다 — 제공자 쪽 구독과
 * 자격증명은 이미 폐기됐고, 기기 토큰은 앱이 다음 실행에서 다시 올린다. 연동은 사용자가 다시 연결한다.
 *
 * <p>탈퇴할 때 사유를 남겼으면 그 줄에 복구 시각을 적는다(저장소가 되살리기와 한 트랜잭션에서). 줄은 지우지 않는다.
 *
 * <p>광고성 푸시는 되살리지 않는다. 사용자가 다시 켜기 전에는 광고가 나가지 않아야 한다.
 */
@RequiredArgsConstructor
public class RestoreWithdrawnUser {

    private final RestoreTokenService restoreTokens;
    private final UserRepository users;
    private final NotificationSettingsRepository notificationSettings;
    private final TokenPairIssuer tokenPairs;
    private final Duration withdrawalGracePeriod;
    private final Clock clock;

    public SignInResult.SignedIn restore(String restoreToken) {
        UUID userId = restoreTokens.verify(restoreToken);

        WithdrawnUser account = users.findWithdrawnById(userId)
                .filter(found -> found.isRestorable(clock.instant(), withdrawalGracePeriod))
                .orElseThrow(() -> new InvalidRestoreTokenException("The account is no longer restorable"));
        if (!users.restore(userId, clock.instant())) {
            // 토큰을 확인한 뒤 되살리기 전에 같은 계정이 먼저 복구됐거나 익명화됐다.
            throw new InvalidRestoreTokenException("The account is no longer restorable");
        }

        notificationSettings
                .findByUserId(userId)
                .map(NotificationSettings::reopening)
                .ifPresent(notificationSettings::apply);
        return new SignInResult.SignedIn(account.user(), tokenPairs.issueNewSession(userId));
    }
}

package com.jaeychoi.omnime.domain.user.consent;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsUpdate;

import lombok.RequiredArgsConstructor;

/**
 * 온보딩 동의를 일괄 기록한다. 동의 이력은 덮어쓰지 않고 append하므로, 철회했다가 다시 동의한 이력도
 * 그대로 남는다.
 *
 * <p>필수 3종({@link ConsentType#AGE_14_OVER}, {@link ConsentType#TERMS_OF_SERVICE},
 * {@link ConsentType#PRIVACY_POLICY})이 이번 요청에서 모두 {@code agreed=true}가 아니면 아무 것도
 * 저장하지 않고 거부한다. 온보딩을 통과할 수 없는 상태를 저장하지 않기 위해서다.
 *
 * <p>{@link ConsentType#MARKETING}은 이력만 남기면 실제 수신 여부가 따라오지 않아, 동의한 사용자가
 * 설정상 거부로 남는다. 그래서 {@link NotificationSettings}까지 함께 반영한다.
 *
 * <p><b>이력과 수신 설정이 한 트랜잭션이다.</b> 나뉘어 있으면 설정 쓰기가 실패한 요청도 이력은 이미
 * 커밋한 뒤라, 사용자는 실패를 보는데 기록에는 동의했다고 남는다. 동의 기록은 정보통신망법상 근거라
 * 사용자가 본 결과와 어긋나서는 안 된다. 이 저장소에서 유스케이스에 트랜잭션 경계를 두는 첫 자리다.
 *
 * <p>시각은 {@link Clock}을 주입받아 서버가 찍는다. 클라이언트가 보낸 시각을 믿지 않는다.
 */
@RequiredArgsConstructor
public class RecordConsents {

    private static final Set<ConsentType> REQUIRED =
            EnumSet.of(ConsentType.AGE_14_OVER, ConsentType.TERMS_OF_SERVICE, ConsentType.PRIVACY_POLICY);

    private final UserRepository users;
    private final UserConsentRepository consents;
    private final NotificationSettingsRepository notificationSettings;
    private final PolicyVersionResolver policyVersions;
    private final Clock clock;

    @Transactional
    public List<UserConsent> record(UUID userId, List<ConsentSubmission> submissions) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        requireAllMandatoryConsentsAgreed(submissions);

        Instant now = clock.instant();
        List<UserConsent> toSave = submissions.stream()
                .map(submission ->
                        new UserConsent(userId, submission.type(), submission.agreed(), versionOf(submission), now))
                .toList();
        List<UserConsent> recorded = consents.saveAll(toSave);
        applyMarketingConsent(userId, submissions, now);
        return recorded;
    }

    /**
     * 마케팅 수신 설정을 동의 이력과 같은 시각으로 맞춘다. 동의 시각({@code marketing_agreed_at})은
     * 정보통신망법상 근거로 쓰이므로, 이 경로와 {@code PATCH /v1/me/notification-settings}가 다른
     * 규칙으로 찍으면 안 된다 — 그래서 판단을 {@link NotificationSettings#applying}에 맡긴다.
     */
    private void applyMarketingConsent(UUID userId, List<ConsentSubmission> submissions, Instant now) {
        marketingAgreementIn(submissions).ifPresent(agreed -> {
            NotificationSettings current =
                    notificationSettings.findByUserId(userId).orElseGet(() -> NotificationSettings.defaults(userId));
            notificationSettings.apply(current.patching(NotificationSettingsUpdate.marketingOnly(agreed), now));
        });
    }

    /** 마케팅 항목이 이번 요청에 없으면 기존 수신 설정을 건드리지 않는다. */
    private static Optional<Boolean> marketingAgreementIn(List<ConsentSubmission> submissions) {
        return submissions.stream()
                .filter(submission -> submission.type() == ConsentType.MARKETING)
                .map(ConsentSubmission::agreed)
                .reduce(Boolean::logicalOr);
    }

    /** 동의한 버전은 서버가 정한다. 클라이언트에는 약관 조회 화면이 없고, 받더라도 위조할 수 있다. */
    private String versionOf(ConsentSubmission submission) {
        return policyVersions.currentVersionOf(submission.type()).orElse(null);
    }

    private static void requireAllMandatoryConsentsAgreed(List<ConsentSubmission> submissions) {
        Map<ConsentType, Boolean> agreedByType = submissions.stream()
                .collect(Collectors.toMap(
                        ConsentSubmission::type, ConsentSubmission::agreed, (first, second) -> first || second));
        boolean allMandatoryAgreed = REQUIRED.stream().allMatch(type -> Boolean.TRUE.equals(agreedByType.get(type)));
        if (!allMandatoryAgreed) {
            throw new RequiredConsentsNotAgreedException();
        }
    }
}

package com.jaeychoi.omnime.domain.user;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 온보딩 동의를 일괄 기록한다. 동의 이력은 덮어쓰지 않고 append하므로, 철회했다가 다시 동의한 이력도
 * 그대로 남는다.
 *
 * <p>필수 3종({@link ConsentType#AGE_14_OVER}, {@link ConsentType#TERMS_OF_SERVICE},
 * {@link ConsentType#PRIVACY_POLICY})이 이번 요청에서 모두 {@code agreed=true}가 아니면 아무 것도
 * 저장하지 않고 거부한다. 온보딩을 통과할 수 없는 상태를 저장하지 않기 위해서다.
 *
 * <p>시각은 {@link Clock}을 주입받아 서버가 찍는다. 클라이언트가 보낸 시각을 믿지 않는다.
 */
public class RecordConsents {

    private static final Set<ConsentType> REQUIRED =
            EnumSet.of(ConsentType.AGE_14_OVER, ConsentType.TERMS_OF_SERVICE, ConsentType.PRIVACY_POLICY);

    private final UserRepository users;
    private final UserConsentRepository consents;
    private final Clock clock;

    public RecordConsents(UserRepository users, UserConsentRepository consents, Clock clock) {
        this.users = users;
        this.consents = consents;
        this.clock = clock;
    }

    public List<UserConsent> record(UUID userId, List<ConsentSubmission> submissions) {
        users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        requireAllMandatoryConsentsAgreed(submissions);

        Instant now = clock.instant();
        List<UserConsent> toSave = submissions.stream()
                .map(submission ->
                        new UserConsent(userId, submission.type(), submission.agreed(), versionOf(submission), now))
                .toList();
        return consents.saveAll(toSave);
    }

    /** 버전이 없는 타입은 클라이언트가 뭘 보냈든 저장하지 않는다. */
    private static String versionOf(ConsentSubmission submission) {
        return switch (submission.type()) {
            case TERMS_OF_SERVICE, PRIVACY_POLICY -> submission.policyVersion();
            case AGE_14_OVER, MARKETING -> null;
        };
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

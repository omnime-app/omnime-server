package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RecordConsentsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-08-29T00:00:00Z");

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final InMemoryUserConsents consents = new InMemoryUserConsents();
    private final Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private final PolicyVersionResolver policyVersions = type -> switch (type) {
        case TERMS_OF_SERVICE -> Optional.of("1.1");
        case PRIVACY_POLICY -> Optional.of("1.0");
        case AGE_14_OVER, MARKETING -> Optional.empty();
    };
    private final RecordConsents recordConsents = new RecordConsents(users, consents, policyVersions, clock);

    private static List<ConsentSubmission> allMandatoryAgreed() {
        return List.of(
                new ConsentSubmission(ConsentType.AGE_14_OVER, true),
                new ConsentSubmission(ConsentType.TERMS_OF_SERVICE, true),
                new ConsentSubmission(ConsentType.PRIVACY_POLICY, true),
                new ConsentSubmission(ConsentType.MARKETING, false));
    }

    @Test
    void rejectsWithoutSavingAnythingWhenAMandatoryConsentIsMissing() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        List<ConsentSubmission> missingPrivacyPolicy = List.of(
                new ConsentSubmission(ConsentType.AGE_14_OVER, true),
                new ConsentSubmission(ConsentType.TERMS_OF_SERVICE, true));

        assertThatThrownBy(() -> recordConsents.record(user.id(), missingPrivacyPolicy))
                .isInstanceOf(RequiredConsentsNotAgreedException.class);
        assertThat(consents.saved).isEmpty();
    }

    @Test
    void rejectsWhenAMandatoryConsentIsPresentButNotAgreed() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        List<ConsentSubmission> ageNotAgreed = List.of(
                new ConsentSubmission(ConsentType.AGE_14_OVER, false),
                new ConsentSubmission(ConsentType.TERMS_OF_SERVICE, true),
                new ConsentSubmission(ConsentType.PRIVACY_POLICY, true));

        assertThatThrownBy(() -> recordConsents.record(user.id(), ageNotAgreed))
                .isInstanceOf(RequiredConsentsNotAgreedException.class);
        assertThat(consents.saved).isEmpty();
    }

    @Test
    void savesEachConsentWithTheServerClockTimeWhenAllMandatoryConsentsAreAgreed() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        List<UserConsent> result = recordConsents.record(user.id(), allMandatoryAgreed());

        assertThat(result).hasSize(4);
        assertThat(result).allSatisfy(consent -> assertThat(consent.agreedAt()).isEqualTo(FIXED_NOW));
        assertThat(consents.saved).hasSize(4);
    }

    @Test
    void storesThePolicyVersionTheServerResolvedForVersionedTypes() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        List<UserConsent> result = recordConsents.record(user.id(), allMandatoryAgreed());

        assertThat(byType(result, ConsentType.AGE_14_OVER).policyVersion()).isNull();
        assertThat(byType(result, ConsentType.TERMS_OF_SERVICE).policyVersion()).isEqualTo("1.1");
        assertThat(byType(result, ConsentType.PRIVACY_POLICY).policyVersion()).isEqualTo("1.0");
        assertThat(byType(result, ConsentType.MARKETING).policyVersion()).isNull();
    }

    @Test
    void recordsWithoutAVersionWhenNoPolicyDocumentIsEffectiveYet() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        RecordConsents withoutPolicies = new RecordConsents(users, consents, type -> Optional.empty(), clock);

        List<UserConsent> result = withoutPolicies.record(user.id(), allMandatoryAgreed());

        assertThat(result).allSatisfy(consent -> assertThat(consent.policyVersion())
                .as("약관 문서가 아직 없다고 해서 동의 기록 자체가 막히면 안 된다")
                .isNull());
    }

    @Test
    void appendsANewHistoryRowWhenMarketingIsWithdrawnAndReAgreedInSeparateCalls() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        recordConsents.record(user.id(), allMandatoryAgreed());

        List<ConsentSubmission> reAgreeToMarketing = List.of(
                new ConsentSubmission(ConsentType.AGE_14_OVER, true),
                new ConsentSubmission(ConsentType.TERMS_OF_SERVICE, true),
                new ConsentSubmission(ConsentType.PRIVACY_POLICY, true),
                new ConsentSubmission(ConsentType.MARKETING, true));
        recordConsents.record(user.id(), reAgreeToMarketing);

        List<UserConsent> marketingHistory = consents.saved.stream()
                .filter(consent -> consent.type() == ConsentType.MARKETING)
                .toList();
        assertThat(marketingHistory).hasSize(2);
        assertThat(marketingHistory.get(0).agreed()).isFalse();
        assertThat(marketingHistory.get(1).agreed()).isTrue();
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> recordConsents.record(gone, allMandatoryAgreed()))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
        assertThat(consents.saved).isEmpty();
    }

    private static UserConsent byType(List<UserConsent> consents, ConsentType type) {
        return consents.stream()
                .filter(consent -> consent.type() == type)
                .findFirst()
                .orElseThrow();
    }
}

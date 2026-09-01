package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;

/**
 * 확인이 필요한지에 더해 <b>왜</b> 필요한지를 가리는 자리. 두 사유는 사용자에게 같은 화면을 띄우더라도
 * 서로 다른 사실이고, 임계값을 실사용 위에서 다시 그으려면 어느 쪽이 몇 건을 붙잡고 있었는지가 남아야
 * 한다.
 *
 * <p>조치를 함께 넘기는 것도 여기서 고정한다. 예전에는 이 어댑터가 {@code CREATE}를 박아 넘겨, 반자동
 * 모드의 "변경·취소는 확인" 규칙이 동작할 수 없었다.
 */
class AutomationProposalReviewPolicyTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final InterpretationSource SLACK = InterpretationSource.of("slack");

    @Test
    void asksBecauseOfConfidenceWhenTheResultIsBelowTheMinimum() {
        ProposalReview review = policyFor(settings(AutomationMode.AUTOMATIC, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.4);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(review.requiresConfirmation()).isTrue();
    }

    /** 두 사유가 동시에 성립할 때 신뢰도가 이긴다. 모드는 사용자가 바꿀 수 있지만 미달은 해석 자체의 사실이다. */
    @Test
    void prefersConfidenceOverModeWhenBothWouldAsk() {
        ProposalReview review = policyFor(settings(AutomationMode.MANUAL, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.4);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
    }

    @Test
    void asksBecauseOfTheModeWhenConfidenceIsFineButTheModeConfirms() {
        ProposalReview review = policyFor(settings(AutomationMode.MANUAL, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.95);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    @Test
    void leavesNoReasonWhenNothingAsks() {
        ProposalReview review = policyFor(settings(AutomationMode.AUTOMATIC, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.95);

        assertThat(review.reason()).isNull();
        assertThat(review.requiresConfirmation()).isFalse();
    }

    /**
     * 반자동은 생성만 자동으로 넘긴다. 이 테스트가 깨지면 조치가 정책까지 닿지 않고 있다는 뜻이다 —
     * 예전에 어댑터가 {@code CREATE}를 박아 넘기던 상태로 돌아간 것이다.
     */
    @Test
    void carriesTheActionSoSemiAutomaticStillConfirmsMutations() {
        AutomationProposalReviewPolicy policy = policyFor(settings(AutomationMode.SEMI_AUTOMATIC, 0.85));

        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.95).reason())
                .isNull();
        assertThat(policy.review(USER_ID, SLACK, ProposalType.UPDATE, 0.95).reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CANCEL, 0.95).reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    private static AutomationProposalReviewPolicy policyFor(AutomationSettings settings) {
        return new AutomationProposalReviewPolicy(new GetAutomationSettings(new StubUsers(), new StoredSettings(settings)));
    }

    private static AutomationSettings settings(AutomationMode mode, double minimumConfidence) {
        return new AutomationSettings(USER_ID, mode, Map.of(), minimumConfidence);
    }

    /** 설정을 이미 들고 있는 저장소. 기본값 생성 경로는 {@code GetAutomationSettingsTest}가 본다. */
    private record StoredSettings(AutomationSettings stored) implements AutomationSettingsRepository {

        @Override
        public Optional<AutomationSettings> findByUserId(UUID userId) {
            return Optional.of(stored);
        }

        @Override
        public AutomationSettings save(AutomationSettings settings) {
            return settings;
        }
    }

    /** 사용자 존재 확인만 통과시키면 되는 자리. 나머지는 이 판정과 무관하다. */
    private static final class StubUsers implements UserRepository {

        @Override
        public Optional<User> findById(UUID userId) {
            return Optional.of(User.create("재영", ZoneId.of("Asia/Seoul")));
        }

        @Override
        public Optional<User> findBySocial(SocialProvider provider, String subject) {
            return Optional.empty();
        }

        @Override
        public boolean existsOtherUserWithNickname(Nickname nickname, UUID userId) {
            return false;
        }

        @Override
        public Optional<SocialIdentity> findIdentityByUserId(UUID userId) {
            return Optional.empty();
        }

        @Override
        public User register(User user, SocialIdentity identity) {
            return user;
        }

        @Override
        public User save(User user) {
            return user;
        }

        @Override
        public void deleteById(UUID userId) {}
    }
}

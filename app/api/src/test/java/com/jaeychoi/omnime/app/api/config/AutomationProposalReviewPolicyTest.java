package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationAutomationMode;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InMemoryAutomationSettings;

/**
 * 확인이 필요한지에 더해 <b>왜</b> 필요한지를 가리는 자리. 두 사유는 사용자에게 같은 화면을 띄우더라도
 * 서로 다른 사실이고, 임계값을 실사용 위에서 다시 그으려면 어느 쪽이 몇 건을 붙잡고 있었는지가 남아야
 * 한다.
 *
 * <p>조치를 함께 넘기는 것도 여기서 고정한다. 예전에는 이 어댑터가 {@code CREATE}를 박아 넘겨, 조치별
 * 규칙(취소는 늘 확인, 변경은 더 높은 하한)이 동작할 수 없었다.
 */
class AutomationProposalReviewPolicyTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final InterpretationSource SLACK = InterpretationSource.of("slack");

    @Test
    void asksBecauseOfConfidenceWhenTheResultIsBelowTheMinimum() {
        ProposalReview review = policyFor(settings(AutomationMode.AUTOMATIC, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.4, null);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(review.requiresConfirmation()).isTrue();
    }

    /** 두 사유가 동시에 성립할 때 신뢰도가 이긴다. 모드는 사용자가 바꿀 수 있지만 미달은 해석 자체의 사실이다. */
    @Test
    void prefersConfidenceOverModeWhenBothWouldAsk() {
        ProposalReview review =
                policyFor(settings(AutomationMode.MANUAL, 0.85)).review(USER_ID, SLACK, ProposalType.CREATE, 0.4, null);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
    }

    @Test
    void asksBecauseOfTheModeWhenConfidenceIsFineButTheModeConfirms() {
        ProposalReview review = policyFor(settings(AutomationMode.MANUAL, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.95, null);

        assertThat(review.reason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    @Test
    void leavesNoReasonWhenNothingAsks() {
        ProposalReview review = policyFor(settings(AutomationMode.AUTOMATIC, 0.85))
                .review(USER_ID, SLACK, ProposalType.CREATE, 0.95, null);

        assertThat(review.reason()).isNull();
        assertThat(review.requiresConfirmation()).isFalse();
    }

    /**
     * 같은 확신이라도 조치에 따라 판정이 갈린다. 이 테스트가 깨지면 조치가 정책까지 닿지 않고 있다는 뜻이다 —
     * 예전에 어댑터가 {@code CREATE}를 박아 넘기던 상태로 돌아간 것이다.
     */
    @Test
    void carriesTheActionSoTheSameConfidenceIsJudgedPerAction() {
        AutomationProposalReviewPolicy policy = policyFor(settings(AutomationMode.AUTOMATIC, 0.85));

        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.88, null)
                        .reason())
                .isNull();
        assertThat(policy.review(USER_ID, SLACK, ProposalType.UPDATE, 0.88, null)
                        .reason())
                .as("변경의 하한 0.9 아래")
                .isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CANCEL, 0.99, null)
                        .reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    /**
     * 말로 한 하위 작업 고치기는 있는 일정을 고치는 것이라 <b>변경의 규칙</b>을 따른다 — 자동 모드에서 변경의
     * 하한(0.9)을 넘으면 바로 반영하고, 확인 모드는 묻는다. 자동화 설정에 고를 것을 늘리지 않는다.
     */
    @Test
    void stepEditsFollowTheUpdateRule() {
        AutomationProposalReviewPolicy automatic = policyFor(settings(AutomationMode.AUTOMATIC, 0.85));
        AutomationProposalReviewPolicy manual = policyFor(settings(AutomationMode.MANUAL, 0.85));

        assertThat(automatic
                        .review(USER_ID, SLACK, ProposalType.ADD_STEPS, 0.95, null)
                        .requiresConfirmation())
                .isFalse();
        assertThat(automatic
                        .review(USER_ID, SLACK, ProposalType.EDIT_STEPS, 0.87, null)
                        .reason())
                .as("변경의 하한 0.9 아래")
                .isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(manual.review(USER_ID, SLACK, ProposalType.EDIT_STEPS, 0.95, null)
                        .reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        // 코스 고치기도 변경의 문턱을 쓴다. 자동 모드여도 반영하지 않는 것은 해석이 따로 정한다(D12).
        assertThat(automatic
                        .review(USER_ID, SLACK, ProposalType.EDIT_COURSE, 0.87, null)
                        .reason())
                .isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
    }

    /**
     * 취소는 자동 모드에서 하한(0.95)을 넘어도 묻고, 까닭은 모드({@code AUTOMATION_MODE})다 — 옛 앱이 이미 아는
     * 값이라 새 까닭을 만들지 않는다. 하한 미달이면 신뢰도가 먼저다. 변경은 그대로 자동이다.
     */
    @Test
    void asksForEveryCancellationEvenInAutomaticMode() {
        AutomationProposalReviewPolicy policy = policyFor(settings(AutomationMode.AUTOMATIC, 0.85));

        assertThat(policy.review(USER_ID, SLACK, ProposalType.CANCEL, 0.99, null)
                        .reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CANCEL, 0.9, null).reason())
                .isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.UPDATE, 0.99, null)
                        .requiresConfirmation())
                .isFalse();
    }

    private static final IntegrationFixture.InMemoryConnections connections =
            new IntegrationFixture.InMemoryConnections();

    private static AutomationProposalReviewPolicy policyFor(AutomationSettings settings) {
        InMemoryAutomationSettings stored = new InMemoryAutomationSettings();
        stored.save(settings);
        // 사용자 존재 확인만 통과시키면 되는 자리다. 나머지는 이 판정과 무관하다.
        InMemoryUsers users = InMemoryUsers.with(new User(USER_ID, Nickname.of("재영"), ZoneId.of("Asia/Seoul")));
        return new AutomationProposalReviewPolicy(new GetAutomationSettings(users, stored), connections);
    }

    /**
     * 연동에서 온 입력은 <b>연동 줄의 반영 방식</b>을 쓴다 — 모임장이 연동마다 고른다(기본 확인). 신뢰도 문턱은 연동한 사람의 설정이다.
     * 내 기본 반영 방식이 자동이어도 연동이 확인이면 묻고, 연동이 사라졌으면 확인으로 남는다.
     */
    @Test
    void usesTheConnectionModeForMessengerInput() {
        AutomationProposalReviewPolicy policy = policyFor(settings(AutomationMode.AUTOMATIC, 0.85));
        IntegrationConnection manual = connections.save(teamConnection("T1:U1"));
        IntegrationConnection automatic =
                connections.save(teamConnection("T2:U1").withAutomationMode(IntegrationAutomationMode.AUTOMATIC));

        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.95, manual.id())
                        .reason())
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.95, automatic.id())
                        .requiresConfirmation())
                .isFalse();
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.5, automatic.id())
                        .reason())
                .isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(policy.review(USER_ID, SLACK, ProposalType.CREATE, 0.95, UUID.randomUUID())
                        .reason())
                .as("지워진 연동")
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    private static IntegrationConnection teamConnection(String account) {
        return IntegrationConnection.connect(
                USER_ID,
                IntegrationFixture.TEAM_ID,
                "slack",
                new IntegrationIdentity(account, null, null),
                IntegrationFixture.tokens("a", "r"),
                java.time.Instant.parse("2026-10-05T00:00:00Z"));
    }

    private static AutomationSettings settings(AutomationMode mode, double minimumConfidence) {
        return new AutomationSettings(USER_ID, mode, Map.of(), minimumConfidence);
    }
}

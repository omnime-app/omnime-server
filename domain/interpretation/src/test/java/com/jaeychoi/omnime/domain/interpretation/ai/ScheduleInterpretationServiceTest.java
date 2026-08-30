package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 해석 결과가 인박스에 남는지, 자동 확정이 자동화 설정을 따르는지를 고정한다. 임계값 판정 자체는
 * {@code domain:user}의 {@code AutomationPolicyTest}가 고정하므로 여기서는 판정 결과만 흉내낸다.
 */
class ScheduleInterpretationServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final double MINIMUM_CONFIDENCE = 0.85;

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleProposal> created = new ArrayList<>();
    private final List<UUID> createdCategoryIds = new ArrayList<>();
    private final ConfirmedScheduleCreator schedules = (proposal, categoryId) -> {
        created.add(proposal);
        createdCategoryIds.add(categoryId);
        return UUID.randomUUID();
    };

    @Test
    void aBelowThresholdResultStaysPendingEvenInAutomaticMode() {
        ScheduleProposal proposal = automaticMode(0.4).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.type()).isEqualTo(ProposalType.NEEDS_REVIEW);
        assertThat(created).as("확인 대상은 자동으로 확정하지 않는다").isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .containsExactly(proposal);
    }

    @Test
    void anAboveThresholdResultIsAutoAcceptedInAutomaticMode() {
        ScheduleProposal proposal = automaticMode(0.92).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
        assertThat(created).containsExactly(proposal);
        assertThat(createdCategoryIds)
                .as("자동 확정은 사용자가 카테고리를 고를 기회가 없으므로 무카테고리다")
                .containsExactly((UUID) null);
    }

    @Test
    void manualModeLeavesEvenAConfidentResultInTheInbox() {
        ScheduleInterpretationService service =
                new ScheduleInterpretationService(gatewayReturning(0.99), proposals, alwaysConfirm(), schedules);

        ScheduleProposal proposal = service.interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
        assertThat(created).isEmpty();
    }

    @Test
    void keepsTheOriginalMessageAndTheWidenedDraft() {
        ScheduleProposal proposal = automaticMode(0.4).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.originalMessage()).isEqualTo("내일 3시에 강남에서 미팅");
        assertThat(proposal.proposedSchedule().title()).isEqualTo("미팅");
        assertThat(proposal.proposedSchedule().location()).isEqualTo("강남");
        assertThat(proposal.proposedSchedule().description()).isEqualTo("팀 미팅");
        assertThat(proposal.proposedSchedule().allDay()).isFalse();
        assertThat(proposal.proposedSchedule().categoryId())
                .as("AI는 사용자의 카테고리를 모른다")
                .isNull();
    }

    @Test
    void interpretsAnImageOnlyRequest() {
        ScheduleProposal proposal =
                automaticMode(0.4).interpret(USER_ID, null, List.of(URI.create("https://example.com/a.png")));

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.originalMessage()).isNull();
    }

    @Test
    void aResultWithoutATitleDoesNotBecomeAListableProposal() {
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                gatewayReturning("null", "\"2026-09-01T15:00:00+09:00\"", 0.9), proposals, alwaysConfirm(), schedules);

        assertThatThrownBy(() -> service.interpret(USER_ID, "오늘 뭐하지", List.of()))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("제목 없는 결과는 인박스에 쌓이지 않는다")
                .isEmpty();
        assertThat(created).isEmpty();
    }

    @Test
    void aResultWithoutAStartAtDoesNotBecomeAListableProposal() {
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                gatewayReturning("\"미팅\"", "null", 0.9), proposals, alwaysConfirm(), schedules);

        assertThatThrownBy(() -> service.interpret(USER_ID, "언젠가 미팅", List.of()))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
        assertThat(created).isEmpty();
    }

    @Test
    void rejectsARequestWithNeitherTextNorImages() {
        ScheduleInterpretationService service = automaticMode(0.9);

        assertThatThrownBy(() -> service.interpret(USER_ID, "   ", List.of()))
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThatThrownBy(() -> service.interpret(USER_ID, null, null))
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    @Test
    void derivesTheSourceFromTheModalityWhenTheCallerDoesNotGiveOne() {
        List<InterpretationSource> seen = new ArrayList<>();

        recordingSourceInto(seen).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());
        recordingSourceInto(seen).interpret(USER_ID, null, List.of(URI.create("https://example.com/a.png")));

        assertThat(seen)
                .as("출처를 넘기지 않은 호출은 예전처럼 모달리티로 판정한다")
                .containsExactly(InterpretationSource.of("text"), InterpretationSource.of("image"));
    }

    @Test
    void passesTheGivenSourceThroughInsteadOfTheModality() {
        List<InterpretationSource> seen = new ArrayList<>();

        recordingSourceInto(seen).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of(), InterpretationSource.of("SLACK"));

        assertThat(seen).as("메신저에서 온 텍스트는 직접 입력한 텍스트와 다른 출처다").containsExactly(InterpretationSource.of("slack"));
    }

    /** AUTOMATIC 모드: 최소 신뢰도를 넘긴 생성만 확인 없이 확정한다. */
    private ScheduleInterpretationService automaticMode(double confidence) {
        ProposalReviewPolicy policy = (userId, source, resultConfidence) -> {
            boolean belowMinimum = resultConfidence < MINIMUM_CONFIDENCE;
            return new ProposalReview(belowMinimum, belowMinimum);
        };
        return new ScheduleInterpretationService(gatewayReturning(confidence), proposals, policy, schedules);
    }

    private static ProposalReviewPolicy alwaysConfirm() {
        return (userId, source, confidence) -> new ProposalReview(false, true);
    }

    /** 판정에 넘어간 출처를 붙잡아 둔다. 확인 필요로 고정해 확정 흐름을 타지 않게 한다. */
    private ScheduleInterpretationService recordingSourceInto(List<InterpretationSource> seen) {
        ProposalReviewPolicy policy = (userId, source, confidence) -> {
            seen.add(source);
            return new ProposalReview(false, true);
        };
        return new ScheduleInterpretationService(gatewayReturning(0.9), proposals, policy, schedules);
    }

    private static AiGateway gatewayReturning(double confidence) {
        return gatewayReturning("\"미팅\"", "\"2026-09-01T15:00:00+09:00\"", confidence);
    }

    /** 모델이 못 찾은 값을 null로 돌려주는 경우까지 흉내내려고 제목과 시작 시각을 JSON 조각으로 받는다. */
    private static AiGateway gatewayReturning(String titleJson, String startAtJson, double confidence) {
        return request ->
                """
                ```json
                {
                  "title": %s,
                  "startAt": %s,
                  "endAt": "2026-09-01T16:00:00+09:00",
                  "allDay": false,
                  "location": "강남",
                  "description": "팀 미팅",
                  "confidence": %s
                }
                ```
                """
                        .formatted(titleJson, startAtJson, confidence);
    }
}

package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 해석 결과가 인박스에 남는지, 자동 확정이 자동화 설정을 따르는지, 그리고 <b>모델에 무엇을 보내고
 * 무엇을 읽어내는지</b>를 고정한다. 임계값 판정 자체는 {@code domain:user}의
 * {@code AutomationPolicyTest}가 고정하므로 여기서는 판정 결과만 흉내낸다.
 *
 * <p>모델은 흉내내지 않는다. 여기서 지키는 것은 지시문을 어떻게 만드는지와 응답을 어떻게 읽는지다 —
 * 모델이 실제로 날짜를 잘 푸는지는 이 저장소가 검증할 수 있는 대상이 아니다.
 */
class ScheduleInterpretationServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final double MINIMUM_CONFIDENCE = 0.85;

    /** 2026-08-31T09:00+09:00 (월요일). 서울에서는 월요일 아침이고 UTC로는 아직 일요일 자정이다. */
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final String MODEL = "openai/gpt-4.1-mini";

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleProposal> created = new ArrayList<>();
    private final List<UUID> createdCategoryIds = new ArrayList<>();
    private final ConfirmedScheduleCreator schedules = (proposal, categoryId) -> {
        created.add(proposal);
        createdCategoryIds.add(categoryId);
        return UUID.randomUUID();
    };

    /**
     * 기준 시각이 없으면 모델은 "다음 주 화요일"을 풀지 못하고 지어낸다 — 실제로 4월 16일이 돌아왔다.
     * 지시문에 지금이 언제이고 무슨 요일인지가 들어 있어야 한다.
     */
    @Test
    void putsTheUsersNowAndZoneIntoTheSystemPrompt() {
        List<String> prompts = new ArrayList<>();

        capturingPromptInto(prompts, SEOUL).interpret(USER_ID, "다음 주 화요일 3시 미팅", List.of());

        assertThat(prompts).singleElement().satisfies(prompt -> {
            assertThat(prompt).contains("Now: 2026-08-31T09:00+09:00 Mon.");
            assertThat(prompt).contains("Zone: Asia/Seoul.");
            assertThat(prompt).contains("Resolve relative dates against Now. Emit times with that offset.");
        });
    }

    /**
     * 기준 시각은 사용자의 시간대에서 만든다. 서버 시간대로 만들면 자정 근처의 "오늘"이 사용자와 하루
     * 어긋난다 — 같은 순간이 서울에서는 월요일 아침이고 UTC에서는 아직 일요일이다.
     */
    @Test
    void buildsTheReferenceInstantInTheUsersZoneNotTheServers() {
        List<String> prompts = new ArrayList<>();

        capturingPromptInto(prompts, ZoneOffset.UTC).interpret(USER_ID, "오늘 저녁 7시", List.of());

        assertThat(prompts).singleElement().satisfies(prompt -> {
            assertThat(prompt).contains("Now: 2026-08-31T00:00Z Mon.");
            assertThat(prompt).doesNotContain("Asia/Seoul");
        });
    }

    /** 저장된 제안은 자기를 만든 지시문을 알고 있어야 한다. 지시문이 바뀌면 같은 입력이 달리 읽힌다. */
    @Test
    void recordsWhichPromptProducedTheProposal() {
        ScheduleProposal proposal = automaticMode(0.4).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.trace().promptVersion()).isEqualTo("schedule-extraction-2026-08-31");
    }

    /**
     * 오독을 진단할 수 있는 유일한 증거다. 모델이 실제로 뭐라고 답했는지가 남아 있지 않아서,
     * NO_SCHEDULE로 끝난 잡의 원인을 추론으로만 좁혀야 했던 일이 실제로 있었다.
     */
    @Test
    void keepsTheRawModelResponseAndTheModelName() {
        ScheduleProposal proposal = automaticMode(0.4).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.trace().model()).isEqualTo(MODEL);
        assertThat(proposal.trace().rawResponse()).contains("\"title\": \"미팅\"");
    }

    /** 진단용 컬럼 하나가 테이블에서 가장 큰 컬럼이 되지 않게 한다. 폭주한 응답은 앞부분만 남긴다. */
    @Test
    void boundsARunawayModelResponse() {
        String runaway =
                """
                {"title":"미팅","startAt":"2026-09-01T09:00:00+09:00","confidence":0.9,"description":"%s"}
                """
                        .formatted("가".repeat(9000));
        ScheduleInterpretationService service =
                service(request -> new AiResponse(runaway, MODEL), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = service.interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

        assertThat(proposal.trace().rawResponse()).hasSizeLessThan(4100).endsWith("…[truncated]");
    }

    /**
     * 모델이 준 오프셋을 그대로 들고 있어야 한다. UTC로 정규화하면 Asia/Seoul의 09:00이 사용자에게
     * 전날 일정으로 보인다.
     */
    @Test
    void keepsTheOffsetTheModelEmitted() {
        ScheduleProposal proposal = automaticMode(0.4).interpret(USER_ID, "9월 1일 오전 9시 미팅", List.of());

        OffsetDateTime startAt = proposal.proposedSchedule().startAt();
        assertThat(startAt.getOffset()).isEqualTo(ZoneOffset.ofHours(9));
        assertThat(startAt.toString()).isEqualTo("2026-09-01T09:00+09:00");
    }

    /** {@code response_format}을 붙인 뒤로 응답에 펜스가 없다. 그래도 읽을 수 있어야 한다. */
    @Test
    void parsesABareJsonResponseWithoutACodeFence() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"title":"미팅","startAt":"2026-09-01T09:00:00+09:00","endAt":null,"allDay":false,
                         "location":null,"description":null,"recurrence":"NONE","recurrenceEndAt":null,
                         "confidence":0.9}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        ScheduleProposal proposal = service.interpret(USER_ID, "9월 1일 오전 9시 미팅", List.of());

        assertThat(proposal.proposedSchedule().title()).isEqualTo("미팅");
    }

    @Test
    void carriesTheRecurrenceTheModelFound() {
        ScheduleProposal proposal =
                recurring("WEEKLY", "\"2026-12-31T09:00:00+09:00\"").interpret(USER_ID, "매주 화요일 회의", List.of());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
        assertThat(proposal.proposedSchedule().recurrenceEndAt())
                .isEqualTo(OffsetDateTime.parse("2026-12-31T09:00:00+09:00"));
    }

    /**
     * 확정 일정의 반복은 다섯 값짜리 열거형이지 RRULE 문자열이 아니다. 모델이 그럴듯한 다른 표기를
     * 돌려줘도 그대로 저장하면 일정 목록 조회가 통째로 깨진다. 반복 하나 때문에 해석 전체를 버리지도
     * 않는다.
     */
    @Test
    void degradesAnUnknownRecurrenceToNoneInsteadOfFailing() {
        ScheduleProposal proposal = recurring("FREQ=WEEKLY;BYDAY=TU", "null").interpret(USER_ID, "매주 화요일", List.of());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.NONE);
    }

    /**
     * 반복 종료가 첫 회차보다 앞서면 확정 일정이 거부한다. 초안 단계에서 버리지 않으면 모델이 잘못
     * 읽은 날짜 하나가 수락 자체를 막는다.
     */
    @Test
    void dropsARecurrenceEndAtThatPrecedesTheStart() {
        ScheduleProposal proposal =
                recurring("DAILY", "\"2026-01-01T09:00:00+09:00\"").interpret(USER_ID, "매일 회의", List.of());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.DAILY);
        assertThat(proposal.proposedSchedule().recurrenceEndAt()).isNull();
    }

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
        ScheduleProposal proposal =
                service(gatewayReturning(0.99), alwaysConfirm(), SEOUL).interpret(USER_ID, "내일 3시에 강남에서 미팅", List.of());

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
        ScheduleInterpretationService service =
                service(gatewayReturning("null", "\"2026-09-01T15:00:00+09:00\"", 0.9), alwaysConfirm(), SEOUL);

        assertThatThrownBy(() -> service.interpret(USER_ID, "오늘 뭐하지", List.of()))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("제목 없는 결과는 인박스에 쌓이지 않는다")
                .isEmpty();
        assertThat(created).isEmpty();
    }

    @Test
    void aResultWithoutAStartAtDoesNotBecomeAListableProposal() {
        ScheduleInterpretationService service =
                service(gatewayReturning("\"미팅\"", "null", 0.9), alwaysConfirm(), SEOUL);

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

    private ScheduleInterpretationService service(AiGateway gateway, ProposalReviewPolicy policy, ZoneId timezone) {
        return new ScheduleInterpretationService(
                gateway, proposals, policy, schedules, userId -> timezone, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** AUTOMATIC 모드: 최소 신뢰도를 넘긴 생성만 확인 없이 확정한다. */
    private ScheduleInterpretationService automaticMode(double confidence) {
        ProposalReviewPolicy policy = (userId, source, resultConfidence) -> {
            boolean belowMinimum = resultConfidence < MINIMUM_CONFIDENCE;
            return new ProposalReview(belowMinimum, belowMinimum);
        };
        return service(gatewayReturning(confidence), policy, SEOUL);
    }

    private static ProposalReviewPolicy alwaysConfirm() {
        return (userId, source, confidence) -> new ProposalReview(false, true);
    }

    /** 모델에 실제로 나간 지시문을 붙잡아 둔다. */
    private ScheduleInterpretationService capturingPromptInto(List<String> prompts, ZoneId timezone) {
        AiGateway gateway = request -> {
            prompts.add(request.systemPrompt());
            return gatewayReturning(0.9).generate(request);
        };
        return service(gateway, alwaysConfirm(), timezone);
    }

    /** 판정에 넘어간 출처를 붙잡아 둔다. 확인 필요로 고정해 확정 흐름을 타지 않게 한다. */
    private ScheduleInterpretationService recordingSourceInto(List<InterpretationSource> seen) {
        ProposalReviewPolicy policy = (userId, source, confidence) -> {
            seen.add(source);
            return new ProposalReview(false, true);
        };
        return service(gatewayReturning(0.9), policy, SEOUL);
    }

    private ScheduleInterpretationService recurring(String recurrence, String recurrenceEndAtJson) {
        return service(
                gatewayReturning("\"미팅\"", "\"2026-09-01T09:00:00+09:00\"", recurrence, recurrenceEndAtJson, 0.9),
                alwaysConfirm(),
                SEOUL);
    }

    private static AiGateway gatewayReturning(double confidence) {
        return gatewayReturning("\"미팅\"", "\"2026-09-01T09:00:00+09:00\"", confidence);
    }

    /** 모델이 못 찾은 값을 null로 돌려주는 경우까지 흉내내려고 제목과 시작 시각을 JSON 조각으로 받는다. */
    private static AiGateway gatewayReturning(String titleJson, String startAtJson, double confidence) {
        return gatewayReturning(titleJson, startAtJson, "NONE", "null", confidence);
    }

    private static AiGateway gatewayReturning(
            String titleJson, String startAtJson, String recurrence, String recurrenceEndAtJson, double confidence) {
        return request -> new AiResponse(
                """
                ```json
                {
                  "title": %s,
                  "startAt": %s,
                  "endAt": "2026-09-01T16:00:00+09:00",
                  "allDay": false,
                  "location": "강남",
                  "description": "팀 미팅",
                  "recurrence": "%s",
                  "recurrenceEndAt": %s,
                  "confidence": %s
                }
                ```
                """
                        .formatted(titleJson, startAtJson, recurrence, recurrenceEndAtJson, confidence),
                MODEL);
    }
}

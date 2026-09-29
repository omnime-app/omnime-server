package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.split.SplitScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 해석 결과가 인박스에 남는지, 자동 확정이 자동화 설정을 따르는지, 그리고 <b>모델에 무엇을 보내고
 * 무엇을 읽어내는지</b>를 고정한다. 임계값 판정 자체는 {@code domain:user}의
 * {@code AutomationPolicyTest}가 고정하므로 여기서는 판정 결과만 흉내낸다.
 *
 * <p>모델은 흉내내지 않는다. 여기서 지키는 것은 지시문을 어떻게 만드는지와 응답을 어떻게 읽는지다 —
 * 모델이 실제로 날짜를 잘 푸는지는 이 저장소가 검증할 수 있는 대상이 아니다. 그래서 반복 일정처럼
 * 모델이 틀렸던 자리는 <b>지시문에 그 말이 들어 있는지</b>와 <b>모델이 제대로 답했을 때 파이프라인이
 * 그것을 온전히 옮기는지</b>를 나눠서 본다.
 */
class ScheduleInterpretationServiceTest {

    private final InMemoryCancelledScheduleArchive cancelledArchive = new InMemoryCancelledScheduleArchive();

    private static final UUID USER_ID = UUID.randomUUID();
    private static final double MINIMUM_CONFIDENCE = 0.85;
    private static final int MAX_EVENTS = 5;

    /** 2026-08-31T09:00+09:00 (월요일). 서울에서는 월요일 아침이고 UTC로는 아직 일요일 자정이다. */
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final String MODEL = "openai/gpt-4.1-mini";

    /** 앱이 올린 사진 한 장. 모델에게는 주소가, 제안에는 자산 id가 실린다. */
    private static final InterpretationImage IMAGE =
            new InterpretationImage(UUID.randomUUID(), URI.create("https://signed.example/a.png"));

    /**
     * 대상 찾기는 이 클래스의 관심이 아니다({@code ResolveScheduleTargetTest}가 본다). 후보가 없으면
     * 언제나 비므로 변경·취소는 {@code TARGET_NOT_FOUND}로 남는다.
     */
    /** 달력이 비어 있어 중복이 잡히지 않는다. 생성 경로가 이 판정에 걸리지 않는 상태다. */
    private static final DetectDuplicateSchedule NO_DUPLICATES =
            new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10);

    private static final ResolveScheduleTarget NO_TARGETS = new ResolveScheduleTarget(
            (userId, reference, limit) -> List.of(),
            new UnusedEmbeddings(),
            Duration.ofDays(7),
            0.6,
            0.7,
            0.1,
            20,
            5,
            5);

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryScheduleStepsLookup stepsLookup = new InMemoryScheduleStepsLookup();
    private final List<ScheduleProposal> mutated = new ArrayList<>();
    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            mutated.add(proposal);
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            mutated.add(proposal);
            return targetId;
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 시험은 하위 작업 제안을 만들지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("이 시험은 하위 작업을 고치지 않는다");
        }
    };
    private final List<ScheduleProposal> created = new ArrayList<>();
    private final List<UUID> createdCategoryIds = new ArrayList<>();
    private final ConfirmedScheduleCreator schedules = (proposal, choices) -> {
        created.add(proposal);
        createdCategoryIds.add(choices.categoryId());
        return UUID.randomUUID();
    };
    /** 새 일정을 자동으로 넣을 종류. 기본은 어느 성격이든 꼭 하나다 — 시험이 신경 쓰는 경우만 바꾼다. */
    private static final UUID SOLE_CATEGORY = UUID.fromString("0192a0b0-0000-7000-8000-00000000c0de");

    private final List<DraftCategoryKind> askedKinds = new ArrayList<>();
    private java.util.Optional<UUID> soleCategory = java.util.Optional.of(SOLE_CATEGORY);
    private final com.jaeychoi.omnime.domain.interpretation.proposal.SoleCategoryLookup soleCategories =
            (userId, kind) -> {
                askedKinds.add(kind);
                return soleCategory;
            };

    /**
     * 저장된 제안은 자기를 만든 지시문을 알고 있어야 한다. 지시문이 바뀌면 같은 입력이 달리 읽힌다. 판 이름은 읽은 쪽이
     * 알려 준 것을 그대로 남긴다(나눠 읽으면 부른 판들이 {@code +}로 이어진다).
     */
    @Test
    void recordsWhichPromptProducedTheProposal() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.trace().promptVersion()).isEqualTo("test");
    }

    /**
     * 오독을 진단할 수 있는 유일한 증거다. 모델이 실제로 뭐라고 답했는지가 남아 있지 않아서,
     * NO_SCHEDULE로 끝난 잡의 원인을 추론으로만 좁혀야 했던 일이 실제로 있었다.
     */
    @Test
    void keepsTheRawModelResponseAndTheModelName() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.trace().model()).isEqualTo(MODEL);
        assertThat(proposal.trace().rawResponse()).contains("\"title\": \"미팅\"");
    }

    /** 진단용 컬럼 하나가 테이블에서 가장 큰 컬럼이 되지 않게 한다. 폭주한 응답은 앞부분만 남긴다. */
    @Test
    void boundsARunawayModelResponse() {
        String runaway =
                """
                {"events":[{"confidence":0.9,"schedule":{"title":"미팅","startAt":"2026-09-01T09:00:00+09:00","description":"%s"}}]}
                """
                        .formatted("가".repeat(9000));
        ScheduleInterpretationService service =
                service(request -> new AiResponse(runaway, MODEL), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.trace().rawResponse()).hasSizeLessThan(4100).endsWith("…[truncated]");
    }

    /**
     * 모델이 준 오프셋을 그대로 들고 있어야 한다. UTC로 정규화하면 Asia/Seoul의 09:00이 사용자에게
     * 전날 일정으로 보인다.
     */
    @Test
    void keepsTheOffsetTheModelEmitted() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("9월 1일 오전 9시 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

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
                        {"events":[{"confidence":0.9,"schedule":{"title":"미팅","startAt":"2026-09-01T09:00:00+09:00"}}]}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("9월 1일 오전 9시 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().title()).isEqualTo("미팅");
    }

    /**
     * 지시문은 배열을 요구하지만 그것을 무시하고 일정 하나를 통째로 돌려주는 모델이 있을 수 있다 —
     * 응답 형식을 지원하지 않는 모델로 폴백할 수 있는 것과 같은 이유다. 반복 하나 때문에 해석 전체를
     * 버리지 않는 것과 같은 판단으로, 한 건짜리 배열로 읽는다.
     */
    @Test
    void readsASingleObjectFromAModelThatIgnoredTheArrayShape() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"confidence":0.9,"schedule":{"title":"미팅","startAt":"2026-09-01T09:00:00+09:00"}}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("9월 1일 오전 9시 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().title()).isEqualTo("미팅");
        assertThat(proposal.groupId()).isNull();
    }

    @Test
    void carriesTheRecurrenceTheModelFound() {
        ScheduleProposal proposal = only(recurring("WEEKLY", "\"2026-12-31T09:00:00+09:00\"")
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("매주 화요일 회의", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
        assertThat(proposal.proposedSchedule().recurrenceEndAt())
                .isEqualTo(OffsetDateTime.parse("2026-12-31T09:00:00+09:00"));
    }

    /**
     * 신고된 버그의 회귀 테스트. "오늘부터 오후 4시 스터디 매주"가 NO_SCHEDULE로 끝났었다 —
     * {@code startAt}이 비어 온 것이다. 반복 일정은 회차마다 한 건이 아니라 <b>한 건</b>이고, 시작
     * 시각은 <b>첫 회차</b>다. 모델이 그렇게 답하면 파이프라인이 그대로 옮겨야 한다.
     */
    @Test
    void aRepeatingInputBecomesOneProposalStartingAtTheFirstOccurrence() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"events":[{"confidence":0.8,"schedule":{"title":"스터디","startAt":"2026-08-31T16:00:00+09:00",
                        "endAt":"2026-08-31T18:00:00+09:00","recurrence":"WEEKLY"}}]}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage("오늘부터 오후 4시 스터디 매주", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).as("반복은 회차마다 한 건이 아니라 한 건이다").hasSize(1);
        ScheduleProposal proposal = results.getFirst();
        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
        assertThat(proposal.proposedSchedule().startAt())
                .as("시작 시각은 첫 회차다")
                .isEqualTo(OffsetDateTime.parse("2026-08-31T16:00:00+09:00"));
        assertThat(proposal.groupId()).isNull();
    }

    /**
     * 모델은 지시문에 "지금 이후 첫 회차"를 적어도 이미 지난 오늘 회차를 낸다(2026-09-28 시험). 받은 시각은
     * 월요일 09:00이라 오늘 07:00은 지났고, 첫 회차는 수요일 07:00이다.
     */
    @Test
    void movesARepeatThatWouldStartInThePastToItsNextOccurrence() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"events":[{"confidence":0.9,"schedule":{"title":"수영","startAt":"2026-08-31T07:00:00+09:00",
                        "recurrence":"WEEKLY","recurrenceWeekdays":[1,3]}}]}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("매주 월수 아침 7시 수영", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-02T07:00:00+09:00"));
    }

    /**
     * {@code DraftRecurrence}에는 요일 목록이 없다. "매주 월·수"는 한 건으로 표현할 수 없으므로 요일당
     * 하나씩 두 건이 되고, 둘은 같은 입력에서 나왔으니 한 묶음이다.
     */
    @Test
    void everyMondayAndWednesdayBecomesTwoWeeklyEventsInOneGroup() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"events":[
                          {"confidence":0.9,"schedule":{"title":"운동","startAt":"2026-08-31T07:00:00+09:00","recurrence":"WEEKLY"}},
                          {"confidence":0.9,"schedule":{"title":"운동","startAt":"2026-09-02T07:00:00+09:00","recurrence":"WEEKLY"}}
                        ]}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage("매주 월수 아침 7시 운동", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).hasSize(2);
        assertThat(results)
                .extracting(proposal -> proposal.proposedSchedule().recurrence())
                .containsExactly(DraftRecurrence.WEEKLY, DraftRecurrence.WEEKLY);
        assertThat(results)
                .extracting(ScheduleProposal::groupId)
                .containsOnly(results.getFirst().groupId());
        assertThat(results.getFirst().groupId()).isNotNull();
    }

    /**
     * 확정 일정의 반복은 다섯 값짜리 열거형이지 RRULE 문자열이 아니다. 모델이 그럴듯한 다른 표기를
     * 돌려줘도 그대로 저장하면 일정 목록 조회가 통째로 깨진다. 반복 하나 때문에 해석 전체를 버리지도
     * 않는다.
     */
    @Test
    void degradesAnUnknownRecurrenceToNoneInsteadOfFailing() {
        ScheduleProposal proposal = only(recurring("FREQ=WEEKLY;BYDAY=TU", "null")
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("매주 화요일", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.NONE);
    }

    /**
     * 반복 종료가 첫 회차보다 앞서면 확정 일정이 거부한다. 초안 단계에서 버리지 않으면 모델이 잘못
     * 읽은 날짜 하나가 수락 자체를 막는다.
     */
    @Test
    void dropsARecurrenceEndAtThatPrecedesTheStart() {
        ScheduleProposal proposal = only(recurring("DAILY", "\"2026-01-01T09:00:00+09:00\"")
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("매일 회의", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().recurrence()).isEqualTo(DraftRecurrence.DAILY);
        assertThat(proposal.proposedSchedule().recurrenceEndAt()).isNull();
    }

    /**
     * 시간표 사진 한 장에 일정이 여럿 들어 있으면 제안도 여럿이다. 예전에는 한 건만 남고 나머지는 아무
     * 신호 없이 사라졌다. 같은 입력에서 나온 것들은 묶음 id를 공유해야 함께 보여줄 수 있다.
     */
    @Test
    void severalEventsBecomeSeveralProposalsSharingOneGroup() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        event("국어", "2026-09-01T09:00:00+09:00", 0.9),
                        event("수학", "2026-09-01T10:00:00+09:00", 0.9),
                        event("영어", "2026-09-01T11:00:00+09:00", 0.9)),
                alwaysConfirm(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results)
                .extracting(proposal -> proposal.proposedSchedule().title())
                .containsExactly("국어", "수학", "영어");
        assertThat(results)
                .extracting(ScheduleProposal::groupId)
                .containsOnly(results.getFirst().groupId());
        assertThat(results.getFirst().groupId()).isNotNull();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("셋 다 인박스에 남는다")
                .hasSize(3);
    }

    /** 한 건짜리 해석은 예전 그대로다 — 묶을 것이 없으니 묶음 id가 없고, 잘린 것도 없다. */
    @Test
    void aSingleEventStillBecomesOneUngroupedProposal() {
        List<ScheduleProposal> results = automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).hasSize(1);
        assertThat(results.getFirst().groupId()).isNull();
        assertThat(results.getFirst().truncated()).isFalse();
    }

    /** 모델이 상한을 지키지 않아도 서버가 자른다. 자른 사실은 신호로 남는다. */
    @Test
    void capsTheEventsAndFlagsTheTruncation() {
        String[] events = new String[MAX_EVENTS + 2];
        for (int index = 0; index < events.length; index++) {
            events[index] = event("교시 " + index, "2026-09-01T0%d:00:00+09:00".formatted(index + 1), 0.9);
        }
        ScheduleInterpretationService service = service(gatewayReturning(events), alwaysConfirm(), SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).hasSize(MAX_EVENTS);
        assertThat(results).extracting(ScheduleProposal::truncated).containsOnly(true);
    }

    /** 상한은 상수가 아니라 설정값이다. 나중에 요금제 경계가 되므로 배포 없이 움직일 수 있어야 한다. */
    @Test
    void takesTheCapFromConfigurationRatherThanAConstant() {
        AiGateway gateway = gatewayReturning(
                event("국어", "2026-09-01T09:00:00+09:00", 0.9),
                event("수학", "2026-09-01T10:00:00+09:00", 0.9),
                event("영어", "2026-09-01T11:00:00+09:00", 0.9));
        List<ScheduleProposal> results = service(gateway, alwaysConfirm(), SEOUL, 2)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).hasSize(2);
        assertThat(results).extracting(ScheduleProposal::truncated).containsOnly(true);
    }

    /** 상한 안에 들어와도 모델이 "더 있었다"고 하면 그대로 신호로 남긴다. 판단은 사용자가 한다. */
    @Test
    void carriesTheModelsOwnTruncationFlag() {
        ScheduleInterpretationService service = service(
                request -> new AiResponse(
                        """
                        {"events":[{"confidence":0.9,"schedule":{"title":"국어","startAt":"2026-09-01T09:00:00+09:00"}}],
                         "truncated":true}
                        """,
                        MODEL),
                alwaysConfirm(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results).singleElement().satisfies(proposal -> assertThat(proposal.truncated())
                .isTrue());
    }

    /**
     * 신뢰도를 해석 전체에 한 번만 매기면 흐릿한 것이 확실한 것에 묻어 확정되거나, 확실한 것이 흐릿한
     * 것 때문에 붙잡힌다. 자동화 판정은 건마다 따로 선다.
     */
    @Test
    void routesEachEventThroughTheAutomationPolicyOnItsOwnConfidence() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        event("확실한 회의", "2026-09-01T09:00:00+09:00", 0.95),
                        event("흐릿한 약속", "2026-09-02T09:00:00+09:00", 0.3)),
                automaticPolicy(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results)
                .extracting(ScheduleProposal::status)
                .containsExactly(ProposalStatus.ACCEPTED, ProposalStatus.PENDING);
        assertThat(results)
                .as("붙잡힌 이유는 조치가 아니다 — 둘 다 생성 제안이다")
                .extracting(ScheduleProposal::type)
                .containsExactly(ProposalType.CREATE, ProposalType.CREATE);
        assertThat(results)
                .extracting(ScheduleProposal::reviewReason)
                .containsExactly(null, ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(created)
                .as("확정된 것은 임계값을 넘긴 하나뿐이다")
                .extracting(proposal -> proposal.proposedSchedule().title())
                .containsExactly("확실한 회의");
    }

    /** 여럿 중 일부가 반쪽짜리면 그것만 버린다. 하나가 못 쓴다고 나머지까지 버릴 이유가 없다. */
    @Test
    void dropsOnlyTheEntriesThatAreNotSchedules() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        event("국어", "2026-09-01T09:00:00+09:00", 0.9),
                        "{\"confidence\":0.4,\"schedule\":{\"title\":\"언젠가 회식\"}}",
                        event("영어", "2026-09-01T11:00:00+09:00", 0.9)),
                alwaysConfirm(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results)
                .extracting(proposal -> proposal.proposedSchedule().title())
                .containsExactly("국어", "영어");
    }

    @Test
    void aBelowThresholdResultStaysPendingEvenInAutomaticMode() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.type()).as("신뢰도가 낮다고 조치가 달라지지는 않는다").isEqualTo(ProposalType.CREATE);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(created).as("확인 대상은 자동으로 확정하지 않는다").isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .containsExactly(proposal);
    }

    @Test
    void anAboveThresholdResultIsAutoAcceptedInAutomaticMode() {
        ScheduleProposal proposal = only(automaticMode(0.92)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
        assertThat(proposal.reviewReason()).as("물을 이유가 없었으므로 비어 있다").isNull();
        assertThat(created).containsExactly(proposal);
        assertThat(createdCategoryIds).as("그 성격의 종류가 꼭 하나라 그 종류로 넣는다").containsExactly(SOLE_CATEGORY);
        assertThat(askedKinds).as("AI가 읽은 성격으로 묻는다").containsExactly(DraftCategoryKind.PLAIN);
    }

    /** 그 성격의 종류가 없거나 여럿이면 어느 종류로 넣을지 모른다 — 자동 모드여도 묻는다. 여럿에서 짐작해 고르지 않는다. */
    @Test
    void anAutomaticScheduleIsAskedWhenTheCategoryIsNotCertain() {
        soleCategory = java.util.Optional.empty();

        ScheduleProposal proposal = only(automaticMode(0.92)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.CATEGORY_UNCLEAR);
        assertThat(created).isEmpty();
    }

    /** 이미 물을 까닭이 있으면 그 까닭을 둔다 — 덮으면 카드가 왜 물었는지를 잃는다. 종류는 묻지도 않는다. */
    @Test
    void anUncertainCategoryDoesNotOverrideAnotherReason() {
        soleCategory = java.util.Optional.empty();

        ScheduleProposal belowConfidence = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());
        ScheduleProposal manual = only(service(gatewayReturning(0.99), alwaysConfirm(), SEOUL)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(belowConfidence.reviewReason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
        assertThat(manual.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(askedKinds).isEmpty();
    }

    @Test
    void manualModeLeavesEvenAConfidentResultInTheInbox() {
        ScheduleProposal proposal = only(service(gatewayReturning(0.99), alwaysConfirm(), SEOUL)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
        assertThat(created).isEmpty();
    }

    /** 말이 여럿이면 원문은 말마다 (메모, 글) 차례로 줄을 바꿔 잇는다. 무엇을 보고 만든 제안인지 전부 되짚을 수 있어야 한다. */
    @Test
    void joinsEveryMessageIntoTheOriginalMessage() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(
                                new SentMessage(
                                        "내일 3시에",
                                        List.of(new WrittenNote("팀 미팅 자료", NOW.minusSeconds(60))),
                                        NOW.minusSeconds(30)),
                                new SentMessage("강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.originalMessage()).isEqualTo("팀 미팅 자료\n내일 3시에\n강남에서 미팅");
    }

    @Test
    void keepsTheOriginalMessageAndTheWidenedDraft() {
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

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
        ScheduleProposal proposal = only(automaticMode(0.4)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.originalMessage()).isNull();
    }

    @Test
    void aResultWithoutATitleDoesNotBecomeAListableProposal() {
        ScheduleInterpretationService service =
                service(gatewayReturning("null", "\"2026-09-01T15:00:00+09:00\"", 0.9), alwaysConfirm(), SEOUL);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("오늘 뭐하지", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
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

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("언젠가 미팅", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
        assertThat(created).isEmpty();
    }

    /** 잡담 메시지에는 일정이 없다. 빈 배열은 실패가 아니라 "없다"는 정상 응답이다. */
    @Test
    void anEmptyEventsArrayIsNotASchedule() {
        ScheduleInterpretationService service =
                service(request -> new AiResponse("{\"events\":[]}", MODEL), alwaysConfirm(), SEOUL);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("오늘 점심 뭐 먹지", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    @Test
    void rejectsARequestWithNeitherTextNorImages() {
        ScheduleInterpretationService service = automaticMode(0.9);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("   ", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage(null, List.of(), NOW)),
                                null,
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(InterpretationInputRequiredException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    @Test
    void derivesTheSourceFromTheModalityWhenTheCallerDoesNotGiveOne() {
        List<InterpretationSource> seen = new ArrayList<>();

        recordingSourceInto(seen)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();
        recordingSourceInto(seen)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage(null, List.of(), NOW)),
                        List.of(IMAGE),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(seen)
                .as("출처를 넘기지 않은 호출은 예전처럼 모달리티로 판정한다")
                .containsExactly(InterpretationSource.of("text"), InterpretationSource.of("image"));
    }

    @Test
    void passesTheGivenSourceThroughInsteadOfTheModality() {
        List<InterpretationSource> seen = new ArrayList<>();

        recordingSourceInto(seen)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 3시에 강남에서 미팅", List.of(), NOW)),
                        List.of(),
                        InterpretationSource.of("SLACK"),
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(seen).as("메신저에서 온 텍스트는 직접 입력한 텍스트와 다른 출처다").containsExactly(InterpretationSource.of("slack"));
    }

    private static ScheduleProposal only(List<ScheduleProposal> results) {
        assertThat(results).hasSize(1);
        return results.getFirst();
    }

    /** 사용량 장부가 이 호출을 누구 몫·메신저인지로 가른다. 빈손으로 끝나도 부른 값은 든다. */
    @Test
    void tellsTheReaderWhoseCallItIsAndWhetherItCameOnItsOwn() {
        List<AiRequest> asked = new ArrayList<>();
        ScheduleInterpretationService service = service(
                request -> {
                    asked.add(request);
                    return new AiResponse("{\"events\":[]}", MODEL);
                },
                alwaysConfirm(),
                SEOUL);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("고마워", List.of(), NOW)),
                                List.of(),
                                InterpretationSource.of("slack"),
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(asked).singleElement().satisfies(request -> assertThat(request.caller())
                .contains(new AiCaller(USER_ID, "test", true)));
    }

    /**
     * 나눠 읽는 쪽(가르기 → 할 일별)도 뒤쪽은 같다. 새 일정 하나와 취소 하나가 한 말에 섞여 와도 제안 둘이 되고, 여정은
     * 종일 일정과 코스 메모로 들어간다.
     */
    @Test
    void theSplitReaderFeedsTheSamePipeline() {
        AiGateway gateway = request -> new AiResponse(
                switch (request.task()) {
                    case ROUTE -> """
                            {"pieces":[{"job":"CREATE","text":"토요일 강릉, 10시 안목 카페"},
                                       {"job":"MODIFY","text":"금요일 팀 회식 취소"}],"none":false}
                            """;
                    case CREATE -> """
                            {"items":[{"kind":"ITINERARY","confidence":0.9,"title":"강릉","startAt":"2026-09-05T00:00+09:00",
                              "endAt":"2026-09-06T00:00+09:00","allDay":true,
                              "stops":[{"at":"10:00","title":"안목 카페","place":"안목"},{"day":"2026-09-06","title":"경포대"}]}],
                             "truncated":false}
                            """;
                    case MODIFY -> """
                            {"changes":[{"action":"CANCEL","confidence":0.9,"target":{"scope":"ONE","query":"팀 회식",
                              "from":"2026-09-04T00:00+09:00","to":"2026-09-05T00:00+09:00"}}],"truncated":false}
                            """;
                    default -> throw new AssertionError("unexpected " + request.task());
                },
                MODEL);

        List<ScheduleProposal> results = splitService(gateway)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("토요일 강릉, 10시 안목 카페. 금요일 팀 회식 취소", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results)
                .extracting(ScheduleProposal::type)
                .containsExactly(ProposalType.CREATE, ProposalType.CANCEL);
        ScheduleDraft trip = results.getFirst().proposedSchedule();
        assertThat(trip.isAllDay()).isTrue();
        assertThat(trip.kind()).isEqualTo(DraftCategoryKind.ITINERARY);
        assertThat(trip.description()).isNull();
        assertThat(trip.course().stops())
                .as("날을 대지 않은 곳은 여정의 첫 날에 시각 없이 선다(어느 날의 10시인지 모른다). 기간 밖의 날(9월 6일)도 버리지 않는다")
                .containsExactly(
                        new DraftCourseStop(LocalDate.of(2026, 9, 5), null, "안목 카페", "안목"),
                        new DraftCourseStop(LocalDate.of(2026, 9, 6), null, "경포대", null));
        assertThat(trip.course().truncated()).isFalse();
    }

    /** 여정 종류가 꼭 하나면 자동 모드의 새 여정은 그대로, 그 여정 종류로 넣는다. */
    @Test
    void anAutomaticTripGoesInWithTheSoleItineraryCategory() {
        UUID itinerary = UUID.randomUUID();

        ScheduleProposal proposal = only(tripService(
                        "[{\"day\":\"2026-09-05\",\"at\":\"10:00\",\"title\":\"안목 카페\"}]",
                        java.util.Optional.of(itinerary))
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("토요일 강릉", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(createdCategoryIds).containsExactly(itinerary);
    }

    /** 여정 종류가 없거나 여럿이면 어느 종류로 넣을지 모른다 — 자동 모드여도 묻는다. */
    @Test
    void anAutomaticTripIsAskedWhenThereIsNoSoleItineraryCategory() {
        ScheduleProposal proposal =
                only(tripService("[{\"day\":\"2026-09-05\",\"title\":\"안목 카페\"}]", java.util.Optional.empty())
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("토요일 강릉", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.CATEGORY_UNCLEAR);
        assertThat(created).isEmpty();
    }

    /**
     * 날을 말하지 않은 곳(첫 날에 둔다)이나 기간 밖의 곳이 있으면 애매하다 — 여정 종류가 하나여도 묻는다. 여정 종류까지 하나가
     * 아니어도 사유는 코스 쪽이다.
     */
    @Test
    void anAutomaticTripIsAskedWhenItsCourseIsUnclear() {
        List<java.util.Optional<UUID>> soles =
                List.of(java.util.Optional.of(UUID.randomUUID()), java.util.Optional.empty());
        for (java.util.Optional<UUID> sole : soles) {
            for (String stops : List.of("[{\"title\":\"안목 카페\"}]", "[{\"day\":\"2026-09-09\",\"title\":\"경포대\"}]")) {
                ScheduleProposal proposal = only(tripService(stops, sole)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("토요일 강릉", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals());

                assertThat(proposal.reviewReason())
                        .as(stops + " / " + sole)
                        .isEqualTo(ProposalReviewReason.COURSE_UNCLEAR);
            }
        }
        assertThat(created).isEmpty();
    }

    /** 9월 5일(토) 하루 여정 하나를 내는 자동 모드 서비스. */
    private ScheduleInterpretationService tripService(String stops, java.util.Optional<UUID> soleItinerary) {
        AiGateway gateway = request -> new AiResponse(
                switch (request.task()) {
                    case ROUTE -> "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"토요일 강릉\"}],\"none\":false}";
                    case CREATE -> "{\"items\":[{\"kind\":\"ITINERARY\",\"confidence\":0.95,\"title\":\"강릉\","
                            + "\"startAt\":\"2026-09-05T00:00+09:00\",\"endAt\":\"2026-09-06T00:00+09:00\",\"allDay\":true,"
                            + "\"stops\":" + stops + "}],\"truncated\":false}";
                    default -> throw new AssertionError("unexpected " + request.task());
                },
                MODEL);
        return splitService(
                gateway,
                30,
                (userId, source, type, confidence, connectionId) -> ProposalReview.automatic(),
                (userId, kind) -> soleItinerary);
    }

    /** 상한보다 많은 곳은 앞의 것만 담고 제안에 잘렸다고 남긴다(D7). */
    @Test
    void aCourseOverTheLimitIsCutAndMarked() {
        AiGateway gateway = request -> new AiResponse(
                switch (request.task()) {
                    case ROUTE -> "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"토요일 강릉\"}],\"none\":false}";
                    case CREATE -> "{\"items\":[{\"kind\":\"ITINERARY\",\"confidence\":0.9,\"title\":\"강릉\","
                            + "\"startAt\":\"2026-09-05T00:00+09:00\",\"allDay\":true,"
                            + "\"stops\":[{\"title\":\"안목 카페\"},{\"title\":\"초당 순두부\"}]}],\"truncated\":false}";
                    default -> throw new AssertionError("unexpected " + request.task());
                },
                MODEL);

        ScheduleProposal proposal = only(splitService(gateway, 1)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("토요일 강릉", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().course().stops())
                .extracting(DraftCourseStop::title)
                .containsExactly("안목 카페");
        assertThat(proposal.proposedSchedule().course().truncated()).isTrue();
    }

    /** 할 일의 마감은 나눠 읽어도 지금처럼 종일의 시작 칸에 들어간다. */
    @Test
    void theSplitReaderKeepsATodoDeadline() {
        AiGateway gateway = request -> new AiResponse(
                switch (request.task()) {
                    case ROUTE -> "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"금요일까지 보고서\"}],\"none\":false}";
                    case CREATE -> """
                            {"items":[{"kind":"TODO","confidence":0.9,"title":"보고서","dueAt":"2026-09-04T23:59+09:00"}],
                             "truncated":false}
                            """;
                    default -> throw new AssertionError("unexpected " + request.task());
                },
                MODEL);

        ScheduleProposal proposal = only(splitService(gateway)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("금요일까지 보고서", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.proposedSchedule().kind()).isEqualTo(DraftCategoryKind.TODO);
        assertThat(proposal.proposedSchedule().startAt()).isEqualTo(OffsetDateTime.parse("2026-09-04T00:00+09:00"));
        assertThat(proposal.proposedSchedule().isAllDay()).isTrue();
    }

    private ScheduleInterpretationService splitService(AiGateway gateway) {
        return splitService(gateway, 30);
    }

    private ScheduleInterpretationService splitService(AiGateway gateway, int maxCourseStops) {
        return splitService(gateway, maxCourseStops, alwaysConfirm(), (userId, kind) -> java.util.Optional.empty());
    }

    private ScheduleInterpretationService splitService(
            AiGateway gateway,
            int maxCourseStops,
            ProposalReviewPolicy policy,
            com.jaeychoi.omnime.domain.interpretation.proposal.SoleCategoryLookup soleCategories) {
        return new ScheduleInterpretationService(
                new SplitScheduleReader(gateway, MAX_EVENTS, 10, 500, maxCourseStops),
                proposals,
                policy,
                schedules,
                mutations,
                NO_TARGETS,
                NO_DUPLICATES,
                userId -> SEOUL,
                stepsLookup,
                MAX_EVENTS,
                Clock.fixed(NOW, ZoneOffset.UTC),
                cancelledArchive,
                new UndoWindow(java.time.Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                soleCategories);
    }

    /** 리더는 입력을 말한 때를 기준 시각으로 받는다. 대상 찾기는 여전히 지금을 본다. */
    @Test
    void handsTheReaderTheTimeTheInputWasSaid() {
        List<ScheduleReader.Input> read = new ArrayList<>();
        Instant saidAt = NOW.minus(java.time.Duration.ofDays(2));

        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("내일 3시 치과", List.of(), saidAt)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.now().toInstant()).isEqualTo(saidAt);
            assertThat(input.now().getZone()).isEqualTo(SEOUL);
        });
    }

    /** 말한 때를 모르면 지금이다. 제공자 시계가 앞서 아직 오지 않은 때를 말해도 지금으로 둔다. */
    @Test
    void fallsBackToNowWhenTheTimeIsUnknownOrAhead() {
        List<ScheduleReader.Input> read = new ArrayList<>();

        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("내일 3시", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);
        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("내일 3시", List.of(), NOW.plus(java.time.Duration.ofMinutes(5)))),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);

        assertThat(read).extracting(input -> input.now().toInstant()).containsExactly(NOW, NOW);
    }

    /**
     * 8월 20일에 적은 "내일"은 8월 21일이다. 메모는 적은 때를 기준으로, 적은 차례로 먼저 읽히고 보낸 글이 마지막이다. 아직 오지
     * 않은 때에 적었다는 메모(기기 시계가 앞선 경우)는 지금으로 둔다.
     */
    @Test
    void readsEachMemoAtTheTimeItWasWrittenAndTheTypedTextLast() {
        List<ScheduleReader.Input> read = new ArrayList<>();
        Instant sept20 = Instant.parse("2026-08-20T04:05:00Z");
        Instant sept25 = Instant.parse("2026-08-25T01:00:00Z");
        Instant ahead = NOW.plus(java.time.Duration.ofHours(1));

        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage(
                                        "3시에",
                                        List.of(
                                                new WrittenNote("금요일 저녁 약속", sept25),
                                                new WrittenNote("내일 민지랑 저녁", sept20),
                                                new WrittenNote("시계가 앞선 메모", ahead)),
                                        NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);

        assertThat(read).singleElement().satisfies(input -> {
            assertThat(input.messages())
                    .extracting(ScheduleReader.Message::text)
                    .containsExactly("내일 민지랑 저녁", "금요일 저녁 약속", "시계가 앞선 메모", "3시에");
            assertThat(input.messages())
                    .extracting(ScheduleReader.Message::kind)
                    .containsExactly(
                            ScheduleReader.MessageKind.WRITTEN,
                            ScheduleReader.MessageKind.WRITTEN,
                            ScheduleReader.MessageKind.WRITTEN,
                            ScheduleReader.MessageKind.SENT);
            ScheduleReader.Message first = input.messages().getFirst();
            assertThat(first.saidAt().toLocalDate()).isEqualTo(java.time.LocalDate.of(2026, 8, 20));
            assertThat(first.saidAt().getZone()).isEqualTo(SEOUL);
            assertThat(input.messages().get(2).saidAt().toInstant()).isEqualTo(NOW);
            assertThat(input.messages().get(3).saidAt().toInstant()).isEqualTo(NOW);
        });
    }

    /** 메모만 보내도 읽는다. 글·사진·메모가 모두 비었을 때만 읽을 것이 없다. */
    @Test
    void readsMemosWithoutTypedText() {
        List<ScheduleReader.Input> read = new ArrayList<>();

        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("", List.of(new WrittenNote("내일 민지랑 저녁", NOW)), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class);
        assertThatThrownBy(() -> readingService(read)
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(InterpretationInputRequiredException.class);

        assertThat(read).singleElement().satisfies(input -> assertThat(input.messages())
                .singleElement()
                .satisfies(message -> assertThat(message.kind()).isEqualTo(ScheduleReader.MessageKind.WRITTEN)));
    }

    private ScheduleInterpretationService readingService(List<ScheduleReader.Input> read) {
        return new ScheduleInterpretationService(
                input -> {
                    read.add(input);
                    return new ScheduleReader.Reading("{\"events\":[]}", MODEL, "test");
                },
                proposals,
                alwaysConfirm(),
                schedules,
                mutations,
                NO_TARGETS,
                NO_DUPLICATES,
                userId -> SEOUL,
                stepsLookup,
                MAX_EVENTS,
                Clock.fixed(NOW, ZoneOffset.UTC),
                cancelledArchive,
                new UndoWindow(java.time.Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> java.util.Optional.empty());
    }

    private ScheduleInterpretationService service(AiGateway gateway, ProposalReviewPolicy policy, ZoneId timezone) {
        return service(gateway, policy, timezone, MAX_EVENTS);
    }

    private ScheduleInterpretationService service(
            AiGateway gateway, ProposalReviewPolicy policy, ZoneId timezone, int maxEvents) {
        return service(gateway, policy, timezone, maxEvents, NO_TARGETS);
    }

    private ScheduleInterpretationService service(
            AiGateway gateway,
            ProposalReviewPolicy policy,
            ZoneId timezone,
            int maxEvents,
            ResolveScheduleTarget targets) {
        return new ScheduleInterpretationService(
                AnsweringReader.of(gateway),
                proposals,
                policy,
                schedules,
                mutations,
                targets,
                NO_DUPLICATES,
                userId -> timezone,
                stepsLookup,
                maxEvents,
                Clock.fixed(NOW, ZoneOffset.UTC),
                cancelledArchive,
                new UndoWindow(java.time.Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                soleCategories);
    }

    @Test
    void readsTheActionTheModelAnswered() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        update("주간 회의", "2026-09-02", "{\"timeOfDay\":\"16:00\"}", 0.9),
                        cancel("워크샵", "2026-09-03", 0.9)),
                alwaysConfirm(),
                SEOUL);

        assertThat(service.interpret(
                                USER_ID,
                                List.of(new SentMessage("회의는 4시로 미뤄졌고 워크샵은 취소됐어요", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .extracting(ScheduleProposal::type)
                .containsExactly(ProposalType.UPDATE, ProposalType.CANCEL);
    }

    /**
     * 모르는 조치는 생성이다. 조치 하나 때문에 제목·시각까지 멀쩡한 해석을 버리지 않고, 기울이는 쪽도
     * 덜 위험한 쪽이다 — 생성으로 잘못 읽으면 일정이 하나 더 생길 뿐이지만 취소로 잘못 읽으면 있던
     * 일정이 사라진다.
     */
    @Test
    void readsAnUnknownOrMissingActionAsCreate() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        event("MOVE", "낯선 조치", "2026-09-01T09:00:00+09:00", 0.9),
                        event("조치 없음", "2026-09-02T09:00:00+09:00", 0.9)),
                alwaysConfirm(),
                SEOUL);

        assertThat(service.interpret(
                                USER_ID,
                                List.of(new SentMessage("무언가", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .extracting(ScheduleProposal::type)
                .containsExactly(ProposalType.CREATE, ProposalType.CREATE);
    }

    /**
     * 자동 모드에서도 변경·취소는 붙잡는다. 어느 일정을 가리키는지 정하는 단계가 아직 없어서, 반영하면
     * 사용자가 모르는 사이에 엉뚱한 일정이 바뀌거나 사라진다. 놓친 생성은 사용자가 다시 넣으면 되지만
     * 사라진 일정은 알아챌 방법이 없다.
     */
    @Test
    void holdsMutationsForTheUserEvenWhenAutomationWouldConfirm() {
        ScheduleInterpretationService service = service(
                gatewayReturning(
                        event("CREATE", "새 회의", "2026-09-01T09:00:00+09:00", 0.95),
                        update("주간 회의", "2026-09-02", "{\"timeOfDay\":\"16:00\"}", 0.95),
                        cancel("워크샵", "2026-09-03", 0.95)),
                automaticPolicy(),
                SEOUL);

        List<ScheduleProposal> results = service.interpret(
                        USER_ID,
                        List.of(new SentMessage("이것저것", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals();

        assertThat(results)
                .extracting(ScheduleProposal::status)
                .containsExactly(ProposalStatus.ACCEPTED, ProposalStatus.PENDING, ProposalStatus.PENDING);
        assertThat(results)
                .extracting(ScheduleProposal::reviewReason)
                .as("고를 후보가 없으면 고르라고 할 수 없다 — 사용자가 할 일은 다시 알려주는 것이다")
                .containsExactly(null, ProposalReviewReason.TARGET_NOT_FOUND, ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(created)
                .as("확정된 것은 생성뿐이다")
                .extracting(proposal -> proposal.proposedSchedule().title())
                .containsExactly("새 회의");
    }

    /**
     * 빈손으로 끝난 이유를 갈라 둔다. <b>사용자가 고쳐 말할 것이 다르기 때문이다</b> — 일정 얘기가
     * 아니었던 것과, 일정은 읽었는데 시각을 못 풀어 버린 것은 안내가 같을 수 없다. 이 판정은 해석하는
     * 순간에만 알 수 있어 예외에 실어 올린다.
     */
    @Test
    void tellsApartAnInputWithNoScheduleFromOneWhoseTimeCouldNotBeResolved() {
        ScheduleInterpretationService noSchedule = service(gatewayReturning(), alwaysConfirm(), SEOUL);
        ScheduleInterpretationService noTime = service(gatewayReturning("\"미팅\"", "null", 0.9), alwaysConfirm(), SEOUL);

        assertThatThrownBy(() -> noSchedule
                        .interpret(
                                USER_ID,
                                List.of(new SentMessage("ㅋㅋㅋ", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class)
                .extracting(failure -> ((NoScheduleFoundException) failure).reason())
                .isEqualTo(InterpretationFailureReason.NOT_SCHEDULE_TALK);

        assertThatThrownBy(() -> noTime.interpret(
                                USER_ID,
                                List.of(new SentMessage("언젠가 미팅하자", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOf(NoScheduleFoundException.class)
                .extracting(failure -> ((NoScheduleFoundException) failure).reason())
                .as("일정은 읽었다. 언제인지만 못 풀었다")
                .isEqualTo(InterpretationFailureReason.TIME_UNRESOLVED);
    }

    /**
     * 회귀 테스트. 날짜만 실은 변경은 예전이라면 {@code startAt}이 없어 걸러졌다. 이제는 제안이 되고,
     * 옮겨 갈 날짜가 초안에 실려 저장된다 — 그 값이 없으면 수락 시점에 무엇을 하려던 것인지 모른다.
     */
    @Test
    void anUpdateThatOnlyNamesADateBecomesAProposal() {
        ScheduleInterpretationService service = service(
                gatewayReturning(update("회의", "2026-09-01", "{\"date\":\"2026-09-13\"}", 0.9)), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("회의 9월 13일로 옮겨줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(proposal.proposedSchedule().date()).isEqualTo(LocalDate.of(2026, 9, 13));
        assertThat(proposal.proposedSchedule().startAt())
                .as("시각은 대상 일정의 것을 쓴다. 지어내지 않는다")
                .isNull();
    }

    /**
     * 바꿀 것이 하나도 없는 변경은 반영해도 아무 일이 일어나지 않으므로 제안이 되지 못한다. 사유가
     * {@code TIME_UNRESOLVED}가 아닌 이유는 안내가 다르기 때문이다 — 대상은 이미 말했고 비어 있는
     * 것은 "언제로 옮길지"뿐이다.
     */
    @Test
    void tellsApartAnUpdateThatSaysNothingToChange() {
        ScheduleInterpretationService service =
                service(gatewayReturning(update("회의", "2026-09-01", "{}", 0.9)), alwaysConfirm(), SEOUL);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("회의 옮겨줘", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    /** 취소는 새 시각이 있을 자리가 없다. 그것 때문에 버려지면 "회의 취소됐대"가 영영 안 읽힌다. */
    @Test
    void aCancelWithNoNewTimeBecomesAProposal() {
        ScheduleInterpretationService service =
                service(gatewayReturning(cancel("워크샵", "2026-09-03", 0.9)), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("워크샵 취소됐어요", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.type()).isEqualTo(ProposalType.CANCEL);
        assertThat(proposal.proposedSchedule().startAt()).isNull();
    }

    /**
     * 자동으로 반영한 취소도 되돌릴 수 있어야 한다. 지우기 직전의 사본과 기한(반영 시점 + 7일)을 제안에 남긴다.
     */
    @Test
    void keepsACopyOfWhatAnAutomaticCancelDeleted() {
        // 있는 일정을 고치는 제안은 종류를 새로 정하지 않는다 — 종류가 애매해도 지금처럼 반영한다.
        soleCategory = java.util.Optional.empty();
        UUID workshop = UUID.randomUUID();
        ResolveScheduleTarget onlyTheWorkshop = new ResolveScheduleTarget(
                (userId, reference, limit) -> List.of(new ScheduleTargetCandidate(
                        workshop,
                        "워크샵",
                        null,
                        OffsetDateTime.parse("2026-09-03T10:00:00+09:00"),
                        InterpretationOrigin.direct(),
                        false)),
                new SameEmbeddings(),
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5);
        ScheduleInterpretationService service = service(
                gatewayReturning(cancel("워크샵", "2026-09-03", 0.9)),
                automaticPolicy(),
                SEOUL,
                MAX_EVENTS,
                onlyTheWorkshop);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("워크샵 취소됐어요", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(mutated).hasSize(1);
        assertThat(askedKinds).isEmpty();
        ScheduleProposal stored =
                proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
        assertThat(stored.undo().cancelled())
                .extracting(copy -> copy.scheduleId())
                .containsExactly(workshop);
        assertThat(stored.undo().undoableUntil()).isEqualTo(NOW.plus(Duration.ofDays(7)));
    }

    /** 확인을 기다리는 취소는 아직 아무것도 지우지 않았다. 사본도 없다. */
    @Test
    void keepsNoCopyForACancelThatWaitsForTheUser() {
        ScheduleInterpretationService service =
                service(gatewayReturning(cancel("워크샵", "2026-09-03", 0.9)), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("워크샵 취소됐어요", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.undo().hasCopies()).isFalse();
    }

    /** 생성은 그대로다. 만들 일정의 시작을 모르면 만들 수 없어 여전히 버려진다. */
    @Test
    void aCreateWithoutAStartAtIsStillDropped() {
        ScheduleInterpretationService service = service(
                gatewayReturning("{\"action\":\"CREATE\",\"confidence\":0.9,\"schedule\":{\"title\":\"미팅\"}}"),
                alwaysConfirm(),
                SEOUL);

        assertThatThrownBy(() -> service.interpret(
                                USER_ID,
                                List.of(new SentMessage("언젠가 미팅하자", List.of(), NOW)),
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                false,
                                EarlierConversation.none(),
                                List.of())
                        .proposals())
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.TIME_UNRESOLVED));
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    /**
     * <b>"내일 일정 다음주로 옮겨줘"에 내일 일정이 셋 있으면 셋 다 조용히 옮겨졌다.</b>
     *
     * <p>예전 규칙은 다건 변경 중 <b>검색어가 있는 것만</b> 물었다. 근거는 "내일 일정 전부"라면 범위가
     * 곧 답이라는 것이었는데, 그 전제는 모델이 범위를 정확히 읽을 때만 성립한다. 한국어에서 저 문장은
     * 전부인지 그중 하나인지 모호하고 모델은 {@code ALL}로 읽는다 — 그러면 확인 한 번 없이 세 건이
     * 다음 주로 간다.
     *
     * <p>같은 문장을 취소로 말하면 고르는 화면이 나왔다. 그 비대칭이 사용자에게 보인 증상이다.
     */
    @Test
    void anUpdateThatCouldTouchSeveralSchedulesLetsTheUserPick() {
        ScheduleInterpretationService service = service(
                gatewayReturning(updateEverythingTomorrow(0.99)),
                automaticPolicy(),
                SEOUL,
                MAX_EVENTS,
                threeTomorrow());

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 일정 다음주로 옮겨줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(proposal.targetScheduleIds())
                .as("대상을 확정해 두면 사용자가 뒤늦게 좁힐 길이 없다 — targeting이 선택을 거절한다")
                .isEmpty();
        assertThat(proposal.targetCandidateIds()).as("셋을 후보로 내밀어 고르게 한다").hasSize(3);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_AMBIGUOUS);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(mutated).as("고르기 전에는 아무 일정도 건드리지 않는다").isEmpty();
    }

    /**
     * 반복 계열을 대상으로 정했으면 자동 모드여도 반영하지 않는다. 회차 하나만 바꾸는 길이 없어 "이번 주 회의
     * 4시로"가 매주 회의 전부를 옮긴다 — 사용자가 "모든 회차가 바뀌어요"를 보고 정해야 한다.
     */
    @Test
    void holdsAChangeToARecurringSeriesEvenInAutomaticMode() {
        ScheduleInterpretationService service = service(
                gatewayReturning(updateTheOnlyOneTomorrow(0.99)),
                automaticPolicy(),
                SEOUL,
                MAX_EVENTS,
                onlyTomorrow(true));

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 회의 4시로 옮겨줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.targetScheduleIds()).hasSize(1);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(mutated).isEmpty();
    }

    /** 반복이 아니면 그대로 자동 반영된다. 위 규칙이 모든 변경을 붙잡지 않는다는 것을 고정한다. */
    @Test
    void stillAppliesAChangeToAOneOffScheduleInAutomaticMode() {
        ScheduleInterpretationService service = service(
                gatewayReturning(updateTheOnlyOneTomorrow(0.99)),
                automaticPolicy(),
                SEOUL,
                MAX_EVENTS,
                onlyTomorrow(false));

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 회의 4시로 옮겨줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(mutated).hasSize(1);
    }

    /**
     * 반복 계열이어도 <b>이미 물을 까닭이 있으면 그 까닭을 그대로 둔다.</b> 덮으면 카드가 신뢰도가 낮아서
     * 묻는다는 사실을 잃는다.
     */
    @Test
    void keepsAnEarlierReasonForARecurringSeries() {
        ScheduleInterpretationService service = service(
                gatewayReturning(updateTheOnlyOneTomorrow(0.5)),
                automaticPolicy(),
                SEOUL,
                MAX_EVENTS,
                onlyTomorrow(true));

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("내일 회의 4시로 옮겨줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
    }

    /**
     * 못 찾은 제안은 <b>다시 찾을 재료와 까닭</b>을 든다. 조건이 남아 있어야 AI를 다시 부르지 않고 같은 조건으로
     * 다시 찾을 수 있고, 까닭이 있어야 앱이 "없어요"와 "비슷한 것 중에 고르세요"를 가른다.
     */
    @Test
    void keepsTheConditionAndTheReasonOnAProposalWhoseTargetWasNotFound() {
        ScheduleInterpretationService service =
                service(gatewayReturning(cancel("워크샵", "2026-09-03", 0.9)), alwaysConfirm(), SEOUL);

        ScheduleProposal proposal = only(service.interpret(
                        USER_ID,
                        List.of(new SentMessage("워크샵 취소됐어요", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(proposal.targetSearch().reference().query()).isEqualTo("워크샵");
        assertThat(proposal.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
        assertThat(proposal.targetSearch().canSearchAgain()).isTrue();
    }

    /** 생성에는 찾은 것이 없다. */
    @Test
    void aCreateCarriesNoTargetSearch() {
        ScheduleProposal proposal = only(service(gatewayReturning(0.9), alwaysConfirm(), SEOUL)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("미팅", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        EarlierConversation.none(),
                        List.of())
                .proposals());

        assertThat(proposal.targetSearch()).isEqualTo(TargetSearch.none());
    }

    /** 검색어 없이 내일의 일정 하나를 가리키는 변경. 조건을 통과한 것이 하나뿐이라 곧 대상이다. */
    private static String updateTheOnlyOneTomorrow(double confidence) {
        return ("{\"action\":\"UPDATE\",\"confidence\":%s,"
                        + "\"reference\":{\"scope\":\"ONE\","
                        + "\"from\":\"2026-09-01T00:00:00+09:00\",\"to\":\"2026-09-02T00:00:00+09:00\"},"
                        + "\"changes\":{\"timeOfDay\":\"16:00\"}}")
                .formatted(confidence);
    }

    private static ResolveScheduleTarget onlyTomorrow(boolean recurring) {
        ScheduleTargetCandidate only = new ScheduleTargetCandidate(
                UUID.randomUUID(), "주간 회의", null, OffsetDateTime.parse("2026-09-01T10:00:00+09:00"), null, recurring);
        return new ResolveScheduleTarget(
                (userId, reference, limit) -> List.of(only),
                new UnusedEmbeddings(),
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5);
    }

    /** 검색어 없는 "전부" 변경. 모델이 범위를 ALL로 읽은 상태를 그대로 흉내 낸다. */
    private static String updateEverythingTomorrow(double confidence) {
        return ("{\"action\":\"UPDATE\",\"confidence\":%s,"
                        + "\"reference\":{\"scope\":\"ALL\","
                        + "\"from\":\"2026-09-02T00:00:00+09:00\",\"to\":\"2026-09-03T00:00:00+09:00\"},"
                        + "\"changes\":{\"startAt\":\"2026-09-09T10:00:00+09:00\"}}")
                .formatted(confidence);
    }

    /** 내일 있는 일정 셋. 검색어가 없으므로 점수를 매길 것이 없고 조건을 통과한 것이 곧 대상이다. */
    private static ResolveScheduleTarget threeTomorrow() {
        List<ScheduleTargetCandidate> found = List.of(
                candidateAt("팀 회의", "2026-09-02T10:00:00+09:00"),
                candidateAt("치과 예약", "2026-09-02T14:00:00+09:00"),
                candidateAt("저녁 약속", "2026-09-02T19:00:00+09:00"));
        return new ResolveScheduleTarget(
                (userId, reference, limit) -> found,
                new UnusedEmbeddings(),
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5);
    }

    private static ScheduleTargetCandidate candidateAt(String title, String startAt) {
        return new ScheduleTargetCandidate(UUID.randomUUID(), title, null, OffsetDateTime.parse(startAt), null, false);
    }

    /** AUTOMATIC 모드: 최소 신뢰도를 넘긴 생성만 확인 없이 확정한다. */
    private ScheduleInterpretationService automaticMode(double confidence) {
        return service(gatewayReturning(confidence), automaticPolicy(), SEOUL);
    }

    private static ProposalReviewPolicy automaticPolicy() {
        return (userId, source, type, resultConfidence, connectionId) -> resultConfidence < MINIMUM_CONFIDENCE
                ? ProposalReview.requiring(ProposalReviewReason.BELOW_CONFIDENCE)
                : ProposalReview.automatic();
    }

    private static ProposalReviewPolicy alwaysConfirm() {
        return (userId, source, type, confidence, connectionId) ->
                ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
    }

    /** 판정에 넘어간 출처를 붙잡아 둔다. 확인 필요로 고정해 확정 흐름을 타지 않게 한다. */
    private ScheduleInterpretationService recordingSourceInto(List<InterpretationSource> seen) {
        ProposalReviewPolicy policy = (userId, source, type, confidence, connectionId) -> {
            seen.add(source);
            return ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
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
        return gatewayReturning(
                """
                {
                  "action": "CREATE",
                  "confidence": %s,
                  "schedule": {
                    "title": %s,
                    "startAt": %s,
                    "endAt": "2026-09-01T16:00:00+09:00",
                    "allDay": false,
                    "location": "강남",
                    "description": "팀 미팅",
                    "recurrence": "%s",
                    "recurrenceEndAt": %s
                  }
                }
                """
                        .formatted(confidence, titleJson, startAtJson, recurrence, recurrenceEndAtJson));
    }

    /** 모델은 펜스로 감싼 답을 줄 수도 있다. 벗기는 일은 도메인이 한다. */
    private static AiGateway gatewayReturning(String... events) {
        String body = "```json\n{\"events\":[%s]}\n```".formatted(String.join(",", events));
        return request -> new AiResponse(body, MODEL);
    }

    /**
     * 조치를 실은 이벤트 조각. 생성만 {@code schedule}을 채운다 — 변경·취소는 조치마다 담는 칸이 달라서
     * {@link #update}·{@link #cancel}이 따로 있다.
     */
    private static String event(String action, String title, String startAt, double confidence) {
        return "{\"action\":\"%s\",\"confidence\":%s,\"schedule\":{\"title\":\"%s\",\"startAt\":\"%s\"}}"
                .formatted(action, confidence, title, startAt);
    }

    /** 조치를 말하지 않는 응답. 모르는 조치는 생성으로 읽히므로 {@code schedule}을 채운다. */
    private static String event(String title, String startAt, double confidence) {
        return "{\"confidence\":%s,\"schedule\":{\"title\":\"%s\",\"startAt\":\"%s\"}}"
                .formatted(confidence, title, startAt);
    }

    /** 하루짜리 범위로 대상을 가리키는 변경. {@code changesJson}이 바꿀 값이다. */
    private static String update(String query, String day, String changesJson, double confidence) {
        return ("{\"action\":\"UPDATE\",\"confidence\":%s,"
                        + "\"reference\":{\"scope\":\"ONE\",\"query\":\"%s\","
                        + "\"from\":\"%sT00:00:00+09:00\",\"to\":\"%sT00:00:00+09:00\"},"
                        + "\"changes\":%s}")
                .formatted(confidence, query, day, nextDay(day), changesJson);
    }

    private static String cancel(String query, String day, double confidence) {
        return ("{\"action\":\"CANCEL\",\"confidence\":%s,"
                        + "\"reference\":{\"scope\":\"ONE\",\"query\":\"%s\","
                        + "\"from\":\"%sT00:00:00+09:00\",\"to\":\"%sT00:00:00+09:00\"}}")
                .formatted(confidence, query, day, nextDay(day));
    }

    private static String nextDay(String day) {
        return java.time.LocalDate.parse(day).plusDays(1).toString();
    }

    /** 사진만 올린 요청을 다시 보내면 원문이 없고 힌트만 남는다. 그때도 입력이 비어선 안 된다. */
    @Test
    void 원문이_없으면_힌트만_갈라진다() {
        UserCorrection.Split split = UserCorrection.split(UserCorrection.appendTo(null, "9월 시간표야"));

        assertThat(split.input()).isNull();
        assertThat(split.hint()).isEqualTo("9월 시간표야");
    }

    /** 후보가 없으면 벡터를 뜨지 않는다. 뜨려고 하면 여기서 걸린다. */
    /** 무엇이든 같은 방향. 후보가 하나면 질의와 완전히 닮아 문턱을 넘는다. */
    private static final class SameEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "same";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            return texts.stream().map(text -> List.of(1f, 0f)).toList();
        }
    }

    private static final class UnusedEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "unused";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("후보가 없는데 임베딩을 불렀다");
        }
    }
}

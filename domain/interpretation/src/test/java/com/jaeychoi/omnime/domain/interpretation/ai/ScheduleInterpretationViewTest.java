package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;

/**
 * 달력에 물은 말의 해석 — 모델이 준 조건({@code view})으로 서버가 찾은 답이 나오는지, 보기만 물은 요청이 빈손이 아닌지, 추가·변경과
 * 섞은 말이 둘 다 내는지.
 */
class ScheduleInterpretationViewTest {

    private static final UUID USER_ID = UUID.randomUUID();
    /** 2026-09-28(월) 12:00 서울. */
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();

    @Test
    void answersAViewOnlyRequestWithoutProposals() {
        calendar.with(entry("치과", "2026-10-06T10:00:00+09:00"));

        InterpretationAnswer answer = interpret(
                """
                {"events":[],"truncated":false,"view":{"from":"2026-10-06","to":"2026-10-07","query":"치과"}}
                """);

        assertThat(answer.proposals()).isEmpty();
        assertThat(answer.firstProposalId()).isEmpty();
        assertThat(answer.view().total()).isEqualTo(1);
        assertThat(answer.view().conditions().query()).isEqualTo("치과");
    }

    /** 맞은 일정이 없어도 답이다 — "비어 있어요"는 찾아 본 결과다. 일정 얘기가 아니었다는 빈손이 아니다. */
    @Test
    void answersEvenWhenNothingMatches() {
        InterpretationAnswer answer = interpret(
                """
                {"events":[],"view":{"from":"2026-10-06","to":"2026-10-07"}}
                """);

        assertThat(answer.view().total()).isZero();
        assertThat(answer.view().items()).isEmpty();
    }

    /** 조건 칸이 틀려도 물은 것은 분명하다 — 읽지 못한 날짜는 없는 것으로(오늘 하루), 모르는 성격은 거르지 않는 것으로. */
    @Test
    void readsBrokenConditionsLeniently() {
        InterpretationAnswer answer = interpret(
                """
                {"events":[],"view":{"from":"내일","kinds":["TODO","MEETING"],"status":"open","query":"  "}}
                """);

        assertThat(answer.view().conditions().from()).isEqualTo(LocalDate.of(2026, 9, 28));
        assertThat(answer.view().conditions().to()).isEqualTo(LocalDate.of(2026, 9, 29));
        assertThat(answer.view().conditions().kinds()).containsExactly(ViewKind.TODO);
        assertThat(answer.view().conditions().status()).isEqualTo(ViewStatus.OPEN);
        assertThat(answer.view().conditions().query()).isNull();
    }

    @Test
    void givesBothAProposalAndAViewForAMixedRequest() {
        calendar.with(entry("회의", "2026-10-06T15:00:00+09:00"));

        InterpretationAnswer answer = interpret(
                """
                {"events":[{"action":"CREATE","confidence":0.9,"schedule":{"title":"치과","startAt":"2026-09-29T15:00:00+09:00"}}],
                 "view":{"from":"2026-10-06","to":"2026-10-07"}}
                """);

        assertThat(answer.proposals()).extracting(ScheduleProposal::type).containsExactly(ProposalType.CREATE);
        assertThat(answer.view().total()).isEqualTo(1);
    }

    /** 섞어 말한 추가가 제안이 되지 못해도(시각을 풀지 못함) 보기의 답이 있으면 빈손이 아니다. */
    @Test
    void stillAnswersTheViewWhenTheMixedChangeCannotBecomeAProposal() {
        InterpretationAnswer answer = interpret(
                """
                {"events":[{"action":"CREATE","confidence":0.9,"schedule":{"title":"치과"}}],
                 "view":{"from":"2026-10-06","to":"2026-10-07"}}
                """);

        assertThat(answer.proposals()).isEmpty();
        assertThat(answer.view()).isNotNull();
    }

    /** 보기가 없고 제안도 없으면 지금처럼 빈손이다. */
    @Test
    void endsEmptyHandedWithoutAView() {
        assertThatThrownBy(() -> interpret("{\"events\":[]}"))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, empty -> assertThat(empty.reason())
                        .isEqualTo(InterpretationFailureReason.NOT_SCHEDULE_TALK));
    }

    /** 찾는 "오늘"은 사용자 시간대의 오늘이다 — 지시문이 푼 날과 같아야 한다. */
    @Test
    void searchesTodayInTheUsersTimezone() {
        interpret("{\"events\":[],\"view\":{}}");

        assertThat(calendar.searched()).singleElement().satisfies(range -> {
            assertThat(range[0]).isEqualTo(OffsetDateTime.parse("2026-09-28T00:00:00+09:00"));
            assertThat(range[1]).isEqualTo(OffsetDateTime.parse("2026-09-29T00:00:00+09:00"));
        });
    }

    private InterpretationAnswer interpret(String answer) {
        ScheduleInterpretationService service = new ScheduleInterpretationService(
                AnsweringReader.of(request -> new AiResponse(answer, "test-model")),
                proposals,
                (userId, source, type, confidence, connectionId) ->
                        ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE),
                (proposal, choices) -> UUID.randomUUID(),
                NO_MUTATIONS,
                new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(),
                        new EmbeddingGateway() {
                            @Override
                            public String model() {
                                return "unused";
                            }

                            @Override
                            public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                                throw new AssertionError("보기는 임베딩을 쓰지 않는다");
                            }
                        },
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        5),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                5,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(calendar),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> java.util.Optional.empty());
        return service.interpret(
                USER_ID,
                List.of(new SentMessage("물음", List.of(), NOW)),
                List.of(),
                null,
                null,
                null,
                true,
                true,
                EarlierConversation.none(),
                List.of());
    }

    private static CalendarEntry entry(String title, String startAt) {
        OffsetDateTime start = OffsetDateTime.parse(startAt);
        return new CalendarEntry(
                UUID.randomUUID(), null, title, start, start.plusHours(1), false, ViewKind.PLAIN, false, false);
    }

    private static final ConfirmedScheduleMutator NO_MUTATIONS = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("바꾸지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("지우지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 더하지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 고치지 않는다");
        }
    };
}

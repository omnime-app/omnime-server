package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierEntry;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierTurn;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseUnmatched;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 말로 있는 여정의 코스를 고치는 해석("강릉 여행 둘째 날 3시에 경포대 추가", "초당 순두부 빼줘"). 모델·여정·대상 찾기는 가짜이고, 보는
 * 것은 <b>모델의 답이 어떤 제안이 되는가</b>다 — 어느 여정을 가리키는지(D10), 코스의 어느 곳인지(D11), 언제나 묻는지(D12).
 *
 * <p>강릉 여정은 10월 3일(토) ~ 4일(일)이다.
 */
class ScheduleInterpretationCourseTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    private static final ProposalReviewPolicy AUTOMATIC =
            (userId, source, type, confidence, connectionId) -> ProposalReview.automatic();

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final Map<UUID, ItineraryCourse> itineraries = new LinkedHashMap<>();
    /** 여행 이름으로 찾을 때 걸리는 일정 — 여정이 아닌 것도 섞일 수 있다. */
    private final List<ScheduleTargetCandidate> named = new ArrayList<>();

    private final List<String> applied = new ArrayList<>();

    private final UUID gangneung = itinerary(
            "강릉 여행",
            stop("안목 카페", DAY1, "10:00", "안목"),
            stop("초당 순두부", DAY2, null, "초당"),
            stop("주문진 카페", DAY2, "15:00", null));

    /** 여행 이름을 말했으면 그 여정의 코스에서 곳을 찾아, 전·후를 담은 줄로 낸다. 자동 모드여도 묻는다(D12). */
    @Test
    void editsTheNamedTripsCourseAndAlwaysAsks() {
        named.add(candidateOf(gangneung));

        ScheduleProposal proposal = only(interpret(
                course(
                        "{\"query\":\"강릉 여행\"}",
                        "{\"add\":[{\"tripDay\":2,\"time\":\"15:00\",\"title\":\"경포대\"}],"
                                + "\"change\":[{\"stop\":{\"title\":\"안목 카페\"},\"set\":{\"time\":\"11:00\"}}],"
                                + "\"remove\":[{\"title\":\"초당 순두부\"}]}"),
                AUTOMATIC));

        assertThat(proposal.type()).isEqualTo(ProposalType.EDIT_COURSE);
        assertThat(proposal.status()).as("코스 고치기는 자동으로 반영하지 않는다").isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(proposal.targetScheduleIds()).containsExactly(gangneung);
        assertThat(applied).isEmpty();
        List<CourseEdit> lines = proposal.courseEdits().lines();
        assertThat(lines)
                .extracting(CourseEdit::kind)
                .containsExactly(CourseEdit.Kind.ADD, CourseEdit.Kind.CHANGE, CourseEdit.Kind.REMOVE);
        assertThat(lines.get(0).after())
                .as("둘째 날은 여정의 첫 날에서 센다")
                .isEqualTo(new DraftCourseStop(DAY2, LocalTime.of(15, 0), "경포대", null));
        assertThat(lines.get(1).stopId()).isEqualTo(stopIdOf(gangneung, "안목 카페"));
        assertThat(lines.get(1).before().time()).isEqualTo(LocalTime.of(10, 0));
        assertThat(lines.get(1).after()).isEqualTo(new DraftCourseStop(DAY1, LocalTime.of(11, 0), "안목 카페", "안목"));
        assertThat(lines.get(2).stopId()).isEqualTo(stopIdOf(gangneung, "초당 순두부"));
        assertThat(proposal.courseEdits().unmatched()).isEmpty();
    }

    /** 여행 이름 없이 곳만 말했으면 그 곳을 코스에 가진 여정 하나가 대상이다(D10). */
    @Test
    void findsTheOnlyTripThatHasTheStop() {
        itinerary("제주 여행", stop("협재", DAY1, null, null));

        ScheduleProposal proposal = only(interpret(course("{}", "{\"remove\":[{\"title\":\"초당 순두부\"}]}"), AUTOMATIC));

        assertThat(proposal.targetScheduleIds()).containsExactly(gangneung);
        assertThat(proposal.courseEdits().lines().getFirst().stopId()).isEqualTo(stopIdOf(gangneung, "초당 순두부"));
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
    }

    /** 그 곳을 가진 여정이 여럿이면 고르게 한다. 곳은 여정을 고른 뒤 수락할 때 그 코스에서 찾는다. */
    @Test
    void letsTheUserPickWhenSeveralTripsHaveTheStop() {
        UUID busan = itinerary("부산 여행", stop("초당 순두부", DAY1, null, null));

        ScheduleProposal proposal = only(interpret(course("{}", "{\"remove\":[{\"title\":\"초당 순두부\"}]}"), AUTOMATIC));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_AMBIGUOUS);
        assertThat(proposal.targetScheduleIds()).isEmpty();
        assertThat(proposal.targetCandidateIds()).containsExactly(gangneung, busan);
        assertThat(proposal.courseEdits().lines().getFirst().stopId())
                .as("아직 어느 코스인지 모른다")
                .isNull();
        assertThat(proposal.courseEdits().awaitsMatching()).isTrue();
    }

    /** 곳을 가진 여정이 없으면 찾지 못한 제안이다 — 다른 변경의 대상 찾기와 같다. */
    @Test
    void saysNothingIsThereWhenNoTripHasTheStop() {
        ScheduleProposal proposal = only(interpret(course("{}", "{\"remove\":[{\"title\":\"경포대\"}]}"), AUTOMATIC));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(proposal.targetSearch().notFoundReason())
                .isEqualTo(com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason.NOTHING_THERE);
    }

    /** 여행 이름으로 걸린 것 중 여정이 아닌 일정은 대상도 후보도 되지 않는다. 여정 하나로 줄면 그것이다. */
    @Test
    void keepsOnlyItinerariesAmongTheNamedCandidates() {
        named.add(candidateOf(gangneung));
        named.add(new ScheduleTargetCandidate(
                UUID.randomUUID(),
                "강릉 출장",
                null,
                OffsetDateTime.parse("2026-10-03T09:00+09:00"),
                OffsetDateTime.parse("2026-10-03T18:00+09:00"),
                false,
                InterpretationOrigin.direct(),
                false,
                false));

        ScheduleProposal proposal =
                only(interpret(course("{\"query\":\"강릉\"}", "{\"remove\":[{\"title\":\"초당 순두부\"}]}"), AUTOMATIC));

        assertThat(proposal.targetScheduleIds()).containsExactly(gangneung);
    }

    /** 말한 날·시각으로 좁힌다. "둘째 날 카페"는 주문진 카페 하나다(D11). */
    @Test
    void narrowsByTheSaidDay() {
        named.add(candidateOf(gangneung));

        ScheduleProposal proposal = only(interpret(
                course(
                        "{\"query\":\"강릉 여행\"}",
                        "{\"change\":[{\"stop\":{\"title\":\"카페\",\"tripDay\":2},\"set\":{\"time\":\"16:00\"}}]}"),
                AUTOMATIC));

        assertThat(proposal.courseEdits().lines().getFirst().stopId()).isEqualTo(stopIdOf(gangneung, "주문진 카페"));
    }

    /**
     * 좁혀도 둘이거나 없는 줄은 건너뛰고 까닭과 함께 남긴다 — "‘카페’가 둘이라 고르지 못했어요", "‘경포대’를 찾지 못했어요". 찾은 줄은
     * 그대로 담는다.
     */
    @Test
    void skipsLinesItCannotPinDownAndSaysWhy() {
        named.add(candidateOf(gangneung));

        ScheduleProposal proposal = only(interpret(
                course(
                        "{\"query\":\"강릉 여행\"}",
                        "{\"change\":[{\"stop\":{\"title\":\"카페\"},\"set\":{\"time\":\"16:00\"}}],"
                                + "\"remove\":[{\"title\":\"경포대\"},{\"title\":\"초당 순두부\"}]}"),
                AUTOMATIC));

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.COURSE_UNMATCHED);
        assertThat(proposal.courseEdits().lines())
                .extracting(CourseEdit::stopId)
                .containsExactly(stopIdOf(gangneung, "초당 순두부"));
        assertThat(proposal.courseEdits().unmatched())
                .extracting(missed -> missed.said().title(), CourseUnmatched::reason)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("카페", CourseUnmatched.Reason.MANY),
                        org.assertj.core.groups.Tuple.tuple("경포대", CourseUnmatched.Reason.NOT_FOUND));
    }

    /** 반영할 줄이 하나도 남지 않으면 제안이 되지 않는다 — 다른 빈손과 같이 바꿀 것이 없다. */
    @Test
    void makesNoProposalWhenNothingIsLeftToApply() {
        named.add(candidateOf(gangneung));

        assertThatThrownBy(() ->
                        interpret(course("{\"query\":\"강릉 여행\"}", "{\"remove\":[{\"title\":\"카페\"}]}"), AUTOMATIC))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, e -> assertThat(e.reason())
                        .isEqualTo(InterpretationFailureReason.NOTHING_TO_CHANGE));
    }

    /** 기간 밖의 날로 더해도 받는다(새 여정의 코스와 같다). 날을 말하지 않은 곳은 첫 날, 시각 없음이다. */
    @Test
    void keepsStopsOutsideTheTripAndPutsUndatedOnesOnTheFirstDay() {
        named.add(candidateOf(gangneung));

        ScheduleProposal proposal = only(interpret(
                course(
                        "{\"query\":\"강릉 여행\"}",
                        "{\"add\":[{\"day\":\"2026-10-07\",\"title\":\"속초\"},{\"time\":\"09:00\",\"title\":\"경포대\"}]}"),
                AUTOMATIC));

        assertThat(proposal.courseEdits().lines())
                .extracting(CourseEdit::after)
                .containsExactly(
                        new DraftCourseStop(LocalDate.of(2026, 10, 7), null, "속초", null),
                        new DraftCourseStop(DAY1, null, "경포대", null));
    }

    /**
     * 앞 턴의 대기 중인 새 여정을 가리켜 "경포대는 빼줘"라고 하면 찾을 확정 코스가 없다 — 초안의 코스를 고친 새 여정 제안을 내고 옛
     * 제안은 고쳐졌다고 남긴다(대기 제안을 고치는 길과 같다).
     */
    @Test
    void correctsAPendingItineraryProposalsCourse() {
        ScheduleProposal old = proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "토요일부터 1박 2일 강릉, 경포대, 안목 카페",
                List.of(),
                pendingTrip(
                        new DraftCourseStop(DAY1, null, "경포대", null),
                        new DraftCourseStop(DAY1, LocalTime.of(10, 0), "안목 카페", "안목")),
                InterpretationTrace.unknown(),
                List.of(),
                StepEdits.none(),
                null,
                0));

        List<ScheduleProposal> made = interpret(
                """
                {"events":[{"action":"COURSE","confidence":0.9,"ref":1,"reference":{"scope":"ONE"},
                            "courseChanges":{"remove":[{"title":"경포대"}],"change":[{"stop":{"title":"안목 카페"},"set":{"tripDay":2}}]}}]}
                """,
                AUTOMATIC,
                earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, old.id())));

        ScheduleProposal fresh = only(made);
        assertThat(fresh.type()).isEqualTo(ProposalType.CREATE);
        assertThat(fresh.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(fresh.proposedSchedule().course().stops())
                .containsExactly(new DraftCourseStop(DAY2, LocalTime.of(10, 0), "안목 카페", "안목"));
        assertThat(proposals.findByIdAndUserId(old.id(), USER_ID).orElseThrow().status())
                .isEqualTo(ProposalStatus.CORRECTED);
    }

    private List<ScheduleProposal> interpret(String answer, ProposalReviewPolicy policy) {
        return interpret(answer, policy, EarlierConversation.none());
    }

    private List<ScheduleProposal> interpret(String answer, ProposalReviewPolicy policy, EarlierConversation earlier) {
        return service(answer, policy)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("코스 고쳐줘", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        true,
                        true,
                        earlier,
                        List.of())
                .proposals();
    }

    private ScheduleInterpretationService service(String answer, ProposalReviewPolicy policy) {
        ScheduleTargetFinder finder = (userId, reference, limit) -> List.copyOf(named);
        ResolveScheduleTarget targets =
                new ResolveScheduleTarget(finder, new SameEmbeddings(), Duration.ofDays(7), 0.6, 0.7, 0.1, 20, 5, 5);
        ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
            @Override
            public UUID update(ScheduleProposal proposal, UUID targetId) {
                applied.add("update");
                return targetId;
            }

            @Override
            public UUID cancel(ScheduleProposal proposal, UUID targetId) {
                applied.add("cancel");
                return targetId;
            }

            @Override
            public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
                applied.add("addSteps");
                return targetId;
            }

            @Override
            public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
                applied.add("editSteps");
                return targetId;
            }

            @Override
            public UUID editCourse(ScheduleProposal proposal, UUID targetId) {
                applied.add("editCourse");
                return targetId;
            }
        };
        ItineraryCourses courses = new ItineraryCourses() {
            @Override
            public Optional<ItineraryCourse> courseOf(UUID userId, UUID scheduleId) {
                return Optional.ofNullable(itineraries.get(scheduleId));
            }

            @Override
            public List<ItineraryCourse> ongoingOrUpcoming(UUID userId, LocalDate today) {
                return itineraries.values().stream()
                        .filter(course -> !course.lastDay().isBefore(today))
                        .toList();
            }
        };
        return new ScheduleInterpretationService(
                AnsweringReader.of(request -> new AiResponse(answer, "test-model")),
                proposals,
                policy,
                (proposal, choices) -> UUID.randomUUID(),
                mutations,
                targets,
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                3,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> Optional.empty(),
                courses);
    }

    /** 변경 지시문의 답을 읽은 모양({@code courseChanges}는 읽는 쪽이 옮긴 이름이다). */
    private static String course(String reference, String courseChanges) {
        return "{\"events\":[{\"action\":\"COURSE\",\"confidence\":0.9,\"reference\":" + reference
                + ",\"courseChanges\":" + courseChanges + "}],\"truncated\":false}";
    }

    private UUID itinerary(String title, CourseStopLine... stops) {
        UUID id = UUID.randomUUID();
        List<CourseStopLine> lines = List.of(stops);
        itineraries.put(
                id,
                new ItineraryCourse(
                        id,
                        title,
                        OffsetDateTime.parse("2026-10-03T00:00+09:00"),
                        OffsetDateTime.parse("2026-10-05T00:00+09:00"),
                        DAY1,
                        DAY2,
                        lines));
        return id;
    }

    private ScheduleTargetCandidate candidateOf(UUID itinerary) {
        ItineraryCourse course = itineraries.get(itinerary);
        return new ScheduleTargetCandidate(
                itinerary,
                course.title(),
                null,
                course.startAt(),
                course.endAt(),
                true,
                InterpretationOrigin.direct(),
                false,
                false);
    }

    private UUID stopIdOf(UUID itinerary, String title) {
        return itineraries.get(itinerary).stops().stream()
                .filter(stop -> stop.title().equals(title))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static CourseStopLine stop(String title, LocalDate day, String time, String location) {
        return new CourseStopLine(UUID.randomUUID(), day, time == null ? null : LocalTime.parse(time), title, location);
    }

    private static ScheduleDraft pendingTrip(DraftCourseStop... stops) {
        return new ScheduleDraft(
                "강릉",
                OffsetDateTime.parse("2026-10-03T00:00+09:00"),
                null,
                null,
                null,
                OffsetDateTime.parse("2026-10-05T00:00+09:00"),
                true,
                null,
                null,
                null,
                DraftCategoryKind.ITINERARY,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                null,
                null,
                null,
                new DraftCourse(List.of(stops), false));
    }

    private static EarlierConversation earlier(EarlierItem... items) {
        return new EarlierConversation(List.of(new EarlierTurn(
                List.of("앞의 말"),
                List.of(items).stream().map(item -> new EarlierEntry(item, "줄")).toList())));
    }

    private static ScheduleProposal only(List<ScheduleProposal> results) {
        assertThat(results).hasSize(1);
        return results.getFirst();
    }

    /** 무엇이든 같은 방향. 여행 이름으로 찾은 후보가 하나면 질의와 완전히 닮아 대상이 된다. */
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
}

package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.TooManyCourseStopsException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 수락된 제안이 확정 일정이 될 때 무엇이 넘어가는지. 반복은 여기서 끊기기 쉬웠다 — 제안 테이블에
 * 자리가 없던 동안 이 매핑이 {@code NONE}을 상수로 넣고 있었다.
 */
class ProposalScheduleCreatorTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();

    /** 시간대만 있으면 되는 사용자 하나. */
    private final InMemoryUsers users =
            InMemoryUsers.with(new User(USER_ID, Nickname.of("오늘의나"), ZoneId.of("Asia/Seoul")));

    private final InMemoryCourseStops courseStops = new InMemoryCourseStops();
    private final RecordingTransactions transactions = new RecordingTransactions();
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-23T00:00:00Z"), ZoneOffset.UTC);
    /** 여정 종류를 물은 때마다 트랜잭션 안이었는지. 일정 만들기와 코스 더하기가 둘 다 묻는다. */
    private final List<Boolean> askedInsideTransaction = new ArrayList<>();

    private final ItineraryCategories itineraries = userId -> {
        askedInsideTransaction.add(TransactionSynchronizationManager.isActualTransactionActive());
        return new ItineraryCategoryIds(categories).idsFor(userId);
    };
    private final CreateSchedule createSchedule =
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll(), itineraries);

    /** 메모 한도는 무료 요금제와 같은 500자. */
    private ProposalScheduleCreator creator = creator(new CourseStopLimits(100, 40, 100, 200), 500);

    private ProposalScheduleCreator creator(CourseStopLimits limits, int maxNotes) {
        return new ProposalScheduleCreator(
                createSchedule,
                new GetUserProfile(users),
                noOrigin(),
                categories,
                new ReplaceScheduleSteps(schedules, steps, new InMemoryScheduleStepChecks(), userId -> 10, 40, clock),
                new CreateItinerary(
                        createSchedule,
                        new AddCourseStops(schedules, itineraries, courseStops, limits, clock),
                        new TransactionTemplate(transactions)),
                limits,
                ownerId -> maxNotes);
    }

    /** 이 테스트가 보는 것은 초안이 일정으로 옮겨지는 매핑이다. 출처 조회는 그 매핑에 관여하지 않는다. */
    private static ProposalOriginLookup noOrigin() {
        return new ProposalOriginLookup(null, null, null, null) {
            @Override
            ScheduleOrigin of(ScheduleProposal proposal) {
                return ScheduleOrigin.none();
            }
        };
    }

    @Test
    void carriesTheRecurrenceIntoTheConfirmedSchedule() {
        creator.createFrom(proposal(DraftRecurrence.WEEKLY, START_AT.plusMonths(3)), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
            assertThat(schedule.recurrenceEndAt()).isEqualTo(START_AT.plusMonths(3));
        });
    }

    /** 끝나지 않는 계열이다. 종료 시각을 지어내지 않는다. */
    @Test
    void leavesAnOpenEndedSeriesOpen() {
        creator.createFrom(proposal(DraftRecurrence.MONTHLY, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.MONTHLY);
            assertThat(schedule.recurrenceEndAt()).isNull();
        });
    }

    @Test
    void aNonRecurringDraftStaysNonRecurring() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
            assertThat(schedule.recurrenceEndAt()).isNull();
            assertThat(schedule.timezone()).as("AI는 시간대를 모르므로 사용자 프로필의 것을 쓴다").isEqualTo(ZoneId.of("Asia/Seoul"));
        });
    }

    /** 미리 알림은 초안에 없는 값이라 수락 화면에서 고른 것만 확정 일정에 실린다. */
    @Test
    void carriesTheChosenRemindersIntoTheConfirmedSchedule() {
        creator.createFrom(
                proposal(DraftRecurrence.NONE, null), new ScheduleAcceptChoices(null, List.of(0, 30, 1440), null));

        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of(0, 30, 1440));
    }

    /** 고르지 않으면 알림 없는 일정이다. 서버가 기본값을 끼워 넣지 않는다. */
    @Test
    void aScheduleAcceptedWithoutRemindersHasNone() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of());
    }

    /** 할 일 성격 종류를 고르면 함께 말한 하위 작업이 그 일정에 생긴다(작업은 할 일에 합쳤다). */
    @Test
    void aTodoCategoryKeepsTheSpokenSteps() {
        ScheduleCategory todo =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "할 일", "#21B273", CategoryType.TODO, 0));

        UUID created = creator.createFrom(withSteps("자료조사", "리허설"), ScheduleAcceptChoices.ofCategory(todo.id()));

        assertThat(steps.of(created)).extracting(ScheduleStep::title).containsExactly("자료조사", "리허설");
    }

    /**
     * AI는 작업이라고 봤어도 사용자가 다른 종류를 고르면 하위 작업이 보일 자리가 없다. 버리지 않고 메모로 보낸다 —
     * 성격을 할 일에서 딴 데로 바꿀 때와 같은 모양이다.
     */
    @Test
    void anotherCategoryNotesTheStepsInstead() {
        ScheduleCategory plain =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "회의", "#6366F2", CategoryType.PLAIN, 0));

        UUID created = creator.createFrom(withSteps("자료조사", "리허설"), ScheduleAcceptChoices.ofCategory(plain.id()));

        assertThat(steps.of(created)).isEmpty();
        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::description)
                .isEqualTo("—— 하위 작업\n☐ 자료조사\n☐ 리허설");
    }

    /**
     * 여정 종류를 고르면 일정과 코스가 <b>한 트랜잭션</b>으로 생긴다. 여정 기간(10월 3~4일) 밖의 날도 버리지 않고 넣는다 — 앱이
     * "기간 밖 코스"로 보여 준다. 앱의 코스 입력이라면 422였을 줄이다.
     */
    @Test
    void anItineraryCategoryCreatesTheTripAndItsCourseInOneTransaction() {
        ScheduleCategory trip = itineraryCategory();

        UUID created = creator.createFrom(
                itinerary(
                        stop(DAY1, "10:00", "안목 카페", "안목"),
                        stop(DAY2, null, "초당 순두부", "초당"),
                        stop(LocalDate.of(2026, 10, 7), null, "우도", null)),
                ScheduleAcceptChoices.ofCategory(trip.id()));

        assertThat(courseStops.of(created))
                .extracting(CourseStop::day, CourseStop::time, CourseStop::title, CourseStop::location)
                .containsExactly(
                        tuple(DAY1, LocalTime.of(10, 0), "안목 카페", "안목"),
                        tuple(DAY2, null, "초당 순두부", "초당"),
                        tuple(LocalDate.of(2026, 10, 7), null, "우도", null));
        assertThat(schedules.saved()).singleElement().satisfies(schedule -> {
            assertThat(schedule.description()).as("코스를 코스로 남겼으니 메모에 옮기지 않는다").isEqualTo("바다 보기");
            assertThat(schedule.categoryId()).isEqualTo(trip.id());
        });
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(askedInsideTransaction)
                .as("일정 만들기와 코스 더하기가 모두 트랜잭션 안이다")
                .hasSize(2)
                .containsOnly(true);
    }

    /** 코스를 넣지 못하면 트랜잭션이 되돌려진다 — 코스 없는 여정만 남지 않는다(제안은 대기로 돌아가 다시 수락할 수 있다). */
    @Test
    void aCourseThatCannotBeSavedRollsTheTripBack() {
        ScheduleCategory trip = itineraryCategory();
        creator = creator(new CourseStopLimits(1, 40, 100, 200), 500);

        assertThatThrownBy(() -> creator.createFrom(
                        itinerary(stop(DAY1, null, "안목 카페", null), stop(DAY2, null, "초당 순두부", null)),
                        ScheduleAcceptChoices.ofCategory(trip.id())))
                .isInstanceOf(TooManyCourseStopsException.class);
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
    }

    /** 이름·장소가 코스 한도보다 길면 잘라서 넣는다. 글자는 코드 포인트로 센다 — 이모지 하나가 한 글자다. */
    @Test
    void anOverlongStopIsCutToTheCourseLimitsInsteadOfFailing() {
        ScheduleCategory trip = itineraryCategory();
        String title = "🌊".repeat(45);

        UUID created = creator.createFrom(
                itinerary(stop(DAY1, null, title, "가".repeat(120))), ScheduleAcceptChoices.ofCategory(trip.id()));

        assertThat(courseStops.of(created)).singleElement().satisfies(stop -> {
            assertThat(stop.title().codePointCount(0, stop.title().length())).isEqualTo(40);
            assertThat(stop.location()).hasSize(100);
        });
    }

    /** 여정이 아닌 종류를 고르면 코스를 버리지 않고 메모 줄로 보낸다 — 날과 시각을 함께 적는다. */
    @Test
    void anotherCategoryNotesTheCourseWithItsDates() {
        ScheduleCategory plain =
                categories.save(ScheduleCategory.createUserCategory(USER_ID, "나들이", "#6366F2", CategoryType.PLAIN, 0));

        UUID created = creator.createFrom(
                itinerary(stop(DAY1, "10:00", "안목 카페", "안목"), stop(DAY2, null, "초당 순두부", null)),
                ScheduleAcceptChoices.ofCategory(plain.id()));

        assertThat(courseStops.of(created)).isEmpty();
        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::description)
                .isEqualTo("바다 보기\n\n10월 3일 10:00 · 안목 카페 · 안목\n10월 4일 · 초당 순두부");
    }

    /** 자동 반영은 종류를 고를 기회가 없다 — 사용자가 여정 종류 없이 수락한 것과 같게 메모로 보낸다. */
    @Test
    void anAutomaticApplyWithoutACategoryNotesTheCourse() {
        itineraryCategory();

        UUID created = creator.createFrom(itinerary(stop(DAY1, "10:00", "안목 카페", "안목")), ScheduleAcceptChoices.none());

        assertThat(courseStops.of(created)).isEmpty();
        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::description)
                .isEqualTo("바다 보기\n\n10월 3일 10:00 · 안목 카페 · 안목");
    }

    /** 메모로 보낼 때는 요금제 메모 한도를 넘기는 줄부터 싣지 않는다 — 넘친 메모는 앱에서 고치려 할 때 막힌다. */
    @Test
    void notedCourseStopsAtTheNotesLimit() {
        creator = creator(new CourseStopLimits(100, 40, 100, 200), 40);

        creator.createFrom(
                itinerary(stop(DAY1, "10:00", "안목 카페", "안목"), stop(DAY2, null, "초당 순두부", "초당")),
                ScheduleAcceptChoices.none());

        assertThat(schedules.saved())
                .singleElement()
                .extracting(Schedule::description)
                .isEqualTo("바다 보기\n\n10월 3일 10:00 · 안목 카페 · 안목");
    }

    private ScheduleCategory itineraryCategory() {
        return categories.save(
                ScheduleCategory.createUserCategory(USER_ID, "여행", "#F59E0B", CategoryType.ITINERARY, 0));
    }

    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    private static DraftCourseStop stop(LocalDate day, String time, String title, String location) {
        return new DraftCourseStop(day, time == null ? null : LocalTime.parse(time), title, location);
    }

    /** 10월 3일(토)~4일(일) 강릉 여정. */
    private static ScheduleProposal itinerary(DraftCourseStop... stops) {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-03T00:00+09:00");
        ScheduleDraft draft = new ScheduleDraft(
                "강릉",
                start,
                null,
                null,
                null,
                start.plusDays(2),
                true,
                null,
                "바다 보기",
                null,
                DraftCategoryKind.ITINERARY,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new DraftCourse(List.of(stops), false));
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.9,
                        false,
                        "토요일부터 1박 2일 강릉",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    /** 트랜잭션을 센다. 실제 되돌리기는 하지 않는다(메모리 저장소다). */
    private static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }

    private static ScheduleProposal withSteps(String... titles) {
        ScheduleDraft draft = new ScheduleDraft(
                "발표 준비", START_AT, null, null, null, null, true, null, null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.92,
                        false,
                        "금요일까지 발표 준비: 자료조사, 리허설",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown(),
                        List.of(titles),
                        StepEdits.none(),
                        null,
                        0)
                .accepted();
    }

    private static ScheduleProposal proposal(DraftRecurrence recurrence, OffsetDateTime recurrenceEndAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                recurrence,
                null,
                recurrenceEndAt,
                null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.92,
                        false,
                        "매주 화요일 회의",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}

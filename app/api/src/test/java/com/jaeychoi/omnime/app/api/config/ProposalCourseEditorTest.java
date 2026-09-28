package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.CourseEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.NotItineraryScheduleException;
import com.jaeychoi.omnime.domain.schedule.course.ReviseCourse;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 수락한 코스 고치기를 여정에 반영한다. 곳은 수락하는 순간의 코스에서 다시 찾고, 모든 줄을 한 번에 쓴다. 강릉 여정은 10월 3일 ~ 4일이고
 * 코스 한도는 이름 10자다.
 */
class ProposalCourseEditorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-28T00:00:00Z"), ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID TRIP_CATEGORY = UUID.randomUUID();
    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final InMemoryCourseStops stops = new InMemoryCourseStops();
    private final ItineraryCategories itineraries = userId -> OWNER.equals(userId) ? Set.of(TRIP_CATEGORY) : Set.of();
    private final CourseStopLimits limits = new CourseStopLimits(10, 10, 100, 200);
    private final ProposalItineraryCourses courses =
            new ProposalItineraryCourses(schedules, members, itineraries, stops);
    private final ProposalCourseEditor editor = new ProposalCourseEditor(
            access,
            courses,
            new ReviseCourse(schedules, itineraries, stops, limits, CLOCK),
            new EditSharedSchedule(access, members, CLOCK),
            limits,
            TransactionOperations.withoutTransaction());

    private final Schedule trip =
            schedules.save(Schedule.create(OWNER, schedule("강릉 여행", TRIP_CATEGORY, "2026-10-03", "2026-10-05"))
                    .asItinerary());
    private final List<CourseStop> course = new AddCourseStops(schedules, itineraries, stops, limits, CLOCK)
            .add(
                    OWNER,
                    trip.id(),
                    List.of(
                            new CourseStopDraft(DAY1, LocalTime.of(10, 0), "안목 카페", "안목", null),
                            new CourseStopDraft(DAY2, null, "초당 순두부", null, null)));

    /** 더하기·바꾸기·빼기가 한 번에 들어간다. 날을 대지 않은 더하기는 첫 날이고, 긴 이름은 코스 한도에서 자른다. */
    @Test
    void appliesEveryLineAtOnce() {
        editor.edit(
                proposal(
                        OWNER,
                        CourseEdit.add(new CourseStopSet(null, null, null, "경포대 해수욕장 산책로", null)),
                        CourseEdit.change(words("안목 카페"), new CourseStopSet(null, 2, LocalTime.of(11, 0), null, null)),
                        CourseEdit.remove(words("초당"))),
                trip.id());

        assertThat(stops.of(trip.id()))
                .extracting(CourseStop::day, CourseStop::time, CourseStop::title)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(DAY1, null, "경포대 해수욕장 산"),
                        org.assertj.core.groups.Tuple.tuple(DAY2, LocalTime.of(11, 0), "안목 카페"));
    }

    /** 곳을 못 찾은 줄만 있으면 아무것도 쓰지 않고 409다(그사이 지워졌거나, 고른 여정에 그 곳이 없다). */
    @Test
    void refusesWhenNothingIsLeftToApply() {
        assertThatThrownBy(() -> editor.edit(proposal(OWNER, CourseEdit.remove(words("경포대"))), trip.id()))
                .isInstanceOf(CourseEditsNothingToApplyException.class);
        assertThat(stops.of(trip.id())).hasSize(2);
    }

    /** 여정이 아닌 일정을 골랐으면 코스가 없다. */
    @Test
    void refusesAScheduleThatIsNotAnItinerary() {
        Schedule plain = schedules.save(Schedule.create(OWNER, schedule("강릉 출장", null, "2026-10-03", "2026-10-04")));

        assertThatThrownBy(() -> editor.edit(proposal(OWNER, CourseEdit.remove(words("초당"))), plain.id()))
                .isInstanceOf(NotItineraryScheduleException.class);
    }

    /** 함께 편집하는 사람은 소유자의 여정을 고치고 마지막 수정을 남긴다. 보기만 가능하면 403이다. */
    @Test
    void letsAnEditorEditTheOwnersCourseButNotAViewer() {
        members.join(trip.id(), EDITOR, ScheduleRole.EDITOR);

        editor.edit(proposal(EDITOR, CourseEdit.remove(words("초당 순두부"))), trip.id());

        assertThat(stops.of(trip.id())).extracting(CourseStop::title).containsExactly("안목 카페");
        assertThat(members.lastEditOf(trip.id()).orElseThrow().userId()).isEqualTo(EDITOR);

        members.changeRole(trip.id(), EDITOR, ScheduleRole.VIEWER);
        assertThatThrownBy(() -> editor.edit(proposal(EDITOR, CourseEdit.remove(words("안목"))), trip.id()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
    }

    /**
     * 곳만 말한 요청이 고르는 여정 — 진행 중이거나 다가올 것, 함께 편집하는 것 포함. 지난 여정·보기만 가능한 여정·여정이 아닌 일정은 없다.
     */
    @Test
    void listsOngoingAndUpcomingTripsTheUserCanEdit() {
        Schedule past =
                schedules.save(Schedule.create(OWNER, schedule("지난 여행", TRIP_CATEGORY, "2026-09-01", "2026-09-03"))
                        .asItinerary());
        Schedule viewed =
                schedules.save(Schedule.create(OWNER, schedule("보기만", TRIP_CATEGORY, "2026-10-10", "2026-10-11"))
                        .asItinerary());
        members.join(trip.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(viewed.id(), EDITOR, ScheduleRole.VIEWER);

        assertThat(courses.ongoingOrUpcoming(OWNER, LocalDate.of(2026, 9, 28)))
                .extracting(ItineraryCourse::scheduleId)
                .containsExactlyInAnyOrder(trip.id(), viewed.id())
                .doesNotContain(past.id());
        List<ItineraryCourse> shared = courses.ongoingOrUpcoming(EDITOR, LocalDate.of(2026, 9, 28));
        assertThat(shared).extracting(ItineraryCourse::scheduleId).containsExactly(trip.id());
        assertThat(shared.getFirst().stops()).hasSize(2);
        assertThat(shared.getFirst().firstDay()).isEqualTo(DAY1);
        assertThat(shared.getFirst().lastDay()).isEqualTo(DAY2);
    }

    private ScheduleProposal proposal(UUID userId, CourseEdit... lines) {
        return ScheduleProposal.pending(
                        userId,
                        null,
                        ProposalType.EDIT_COURSE,
                        List.of(trip.id()),
                        List.of(),
                        ProposalReviewReason.AUTOMATION_MODE,
                        0.9,
                        false,
                        "코스 고쳐줘",
                        List.of(),
                        ScheduleDraft.empty(),
                        InterpretationTrace.unknown(),
                        List.of(),
                        StepEdits.none(),
                        null,
                        0,
                        CourseEdits.said(List.of(lines)))
                .accepted();
    }

    private static CourseStopWords words(String title) {
        return new CourseStopWords(title, null, null, null);
    }

    private static NewSchedule schedule(String title, UUID categoryId, String from, String to) {
        return new NewSchedule(
                title,
                null,
                OffsetDateTime.parse(from + "T00:00:00+09:00"),
                OffsetDateTime.parse(to + "T00:00:00+09:00"),
                true,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                null,
                null);
    }
}

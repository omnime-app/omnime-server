package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 이름·때로 찾는 대상에 <b>편집자로 함께하는 일정</b>도 든다(2026-09-28 결정). 보기 전용은 들지 않고, 할 일인지는 소유자 종류로
 * 보며, 가린 장소로는 찾히지 않는다. 그런 후보에는 함께하는 일정이라는 표시가 붙는다(취소가 뺀다).
 */
class ReferenceScheduleTargetFinderSharedTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-30T15:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final ScheduleCategory ownerTodo =
            categories.save(ScheduleCategory.createUserCategory(OWNER, "할 일", "#000000", CategoryType.TODO, 0));
    private final ReferenceScheduleTargetFinder finder = new ReferenceScheduleTargetFinder(
            schedules,
            categories,
            new InMemoryScheduleCompletions(),
            userId -> SEOUL,
            Clock.fixed(Instant.parse("2026-09-28T01:00:00Z"), ZoneOffset.UTC),
            null,
            null,
            null,
            0,
            new InMemoryScheduleOccurrenceOverrides(schedules),
            new ResolveScheduleAccess(members),
            new MemberSharedTargetSchedules(members, schedules));

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, schedule("강남 회의", "강남역", null)));
    private final Schedule report = schedules.save(Schedule.create(OWNER, schedule("보고서", null, ownerTodo.id())));

    {
        members.categoryTypes.put(ownerTodo.id(), CategoryType.TODO.name());
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(report.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(meeting.id(), VIEWER, ScheduleRole.VIEWER);
    }

    @Test
    void findsASharedScheduleTheCallerEditsAndMarksIt() {
        List<ScheduleTargetCandidate> found = finder.findCandidates(EDITOR, thatDay(null), 20);

        assertThat(found).extracting(ScheduleTargetCandidate::scheduleId).contains(meeting.id(), report.id());
        assertThat(found).allMatch(ScheduleTargetCandidate::shared);
        assertThat(finder.findCandidates(VIEWER, thatDay(null), 20))
                .as("보기 전용 공유는 고칠 대상이 아니다")
                .isEmpty();
        assertThat(finder.findCandidates(OWNER, thatDay(null), 20)).noneMatch(ScheduleTargetCandidate::shared);
    }

    /** 할 일인지는 소유자 종류다 — 편집자에게 할 일 카테고리가 하나도 없어도 소유자의 할 일은 할 일이다. */
    @Test
    void readsWhetherItIsATodoFromTheOwnersKind() {
        assertThat(finder.findTodoCandidates(EDITOR, thatDay(null), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(report.id());
        assertThat(finder.findNonTodoCandidates(EDITOR, thatDay(null), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(meeting.id());
    }

    @Test
    void neverMatchesAHiddenLocation() {
        UUID hiding = UUID.randomUUID();
        members.join(meeting.id(), hiding, ScheduleRole.EDITOR, null, HiddenFields.of(List.of(HiddenField.LOCATION)));

        assertThat(finder.findCandidates(EDITOR, thatDay("강남"), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(meeting.id());
        assertThat(finder.findCandidates(hiding, thatDay("강남"), 20)).isEmpty();
    }

    @Test
    void readsSharedSchedulesByIdAndMarksAFixedSharedTarget() {
        assertThat(finder.findCandidatesByIds(EDITOR, thatDay(null), List.of(report.id(), meeting.id())))
                .extracting(ScheduleTargetCandidate::scheduleId, ScheduleTargetCandidate::shared)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(report.id(), true),
                        org.assertj.core.groups.Tuple.tuple(meeting.id(), true));
        assertThat(finder.findWritable(EDITOR, ScheduleReference.fixed(meeting.id())))
                .hasValueSatisfying(
                        target -> assertThat(target.candidate().shared()).isTrue());
        assertThat(finder.findWritable(OWNER, ScheduleReference.fixed(meeting.id())))
                .hasValueSatisfying(
                        target -> assertThat(target.candidate().shared()).isFalse());
    }

    /** 넣을 때 "그사이 바뀌었나"를 보려면 함께하는 일정의 지금 시각도 읽어야 한다. 보기 전용 자리에는 주지 않는다. */
    @Test
    void readsTheCurrentTimesOfASharedTargetWhenAccepting() {
        ScheduleTargetTimesLookup times = new ScheduleTargetTimesLookup(
                schedules,
                new InMemoryScheduleOccurrenceOverrides(schedules),
                userId -> SEOUL,
                new MemberSharedTargetSchedules(members, schedules));

        assertThat(times.timesOf(EDITOR, List.of(meeting.id()))).containsKey(meeting.id());
        assertThat(times.timesOf(VIEWER, List.of(meeting.id()))).isEmpty();
    }

    private static ScheduleReference thatDay(String location) {
        return new ScheduleReference(
                ReferenceScope.ONE, null, START.withHour(0), START.withHour(0).plusDays(1), location, null);
    }

    private static NewSchedule schedule(String title, String location, UUID categoryId) {
        return new NewSchedule(
                title,
                null,
                START,
                START.plusHours(1),
                false,
                "Asia/Seoul",
                location,
                null,
                categoryId,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }
}

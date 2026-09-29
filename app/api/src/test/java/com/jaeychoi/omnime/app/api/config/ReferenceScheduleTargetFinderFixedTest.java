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
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 서버가 정해 둔 대상(분석한 일정)을 이 사람이 <b>고칠 수 있을 때만</b> 대상으로 준다 — 소유자이거나 함께 편집하는 사람. 보기만
 * 가능한 자리·남의 일정·가져온 일정은 가르지 않고 빈 값이다.
 */
class ReferenceScheduleTargetFinderFixedTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final ScheduleCategory todo =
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

    private final Schedule report = schedules.save(Schedule.create(OWNER, schedule(todo.id())));

    {
        members.join(report.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(report.id(), VIEWER, ScheduleRole.VIEWER);
    }

    @Test
    void givesTheOwnerAndAnEditorTheScheduleWithItsKind() {
        assertThat(finder.findWritable(OWNER, ScheduleReference.fixed(report.id())))
                .hasValueSatisfying(target -> {
                    assertThat(target.candidate().scheduleId()).isEqualTo(report.id());
                    assertThat(target.todo()).isTrue();
                });
        assertThat(finder.findWritable(EDITOR, ScheduleReference.fixed(report.id())))
                .as("함께 편집하는 사람은 소유자의 일정을 소유자의 종류로 읽는다")
                .hasValueSatisfying(target -> assertThat(target.todo()).isTrue());
    }

    @Test
    void givesNothingToAViewerAStrangerOrForAnImportedSchedule() {
        Schedule imported = schedules.save(Schedule.imported(
                OWNER,
                new ImportedScheduleContent(
                        "예약",
                        null,
                        OffsetDateTime.parse("2026-09-29T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null),
                new ScheduleOrigin("naver", null, "캘린더", "event-1")));

        assertThat(finder.findWritable(VIEWER, ScheduleReference.fixed(report.id())))
                .isEmpty();
        assertThat(finder.findWritable(UUID.randomUUID(), ScheduleReference.fixed(report.id())))
                .isEmpty();
        assertThat(finder.findWritable(OWNER, ScheduleReference.fixed(imported.id())))
                .isEmpty();
        assertThat(finder.findWritable(OWNER, ScheduleReference.fixed(UUID.randomUUID())))
                .isEmpty();
    }

    @Test
    void saysWhenTheScheduleIsNotATodo() {
        Schedule meeting = schedules.save(Schedule.create(OWNER, schedule(null)));

        assertThat(finder.findWritable(OWNER, ScheduleReference.fixed(meeting.id())))
                .map(ScheduleTargetFinder.WritableTarget::todo)
                .contains(false);
    }

    private static NewSchedule schedule(UUID categoryId) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-30T15:00:00+09:00");
        return new NewSchedule(
                "보고서",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }
}

package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * AI 대화의 분석 턴이 보여 주는 일정 — 부른 사람이 지금 볼 수 있는 일정의 지금 모습. 소유자와 함께 편집하는 사람은 같은 제목을 보고,
 * 지워졌거나 볼 수 없게 된 일정은 없다.
 */
class AnalyzedScheduleViewsTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final AnalyzedScheduleViews views = new AnalyzedScheduleViews(schedules, members, schedules);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, schedule("고객사 미팅")));
    private final Schedule report = schedules.save(Schedule.create(OWNER, schedule("보고서 마감")));

    {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
    }

    @Test
    void givesTheOwnerTheCurrentTitles() {
        assertThat(titles(OWNER, List.of(meeting.id(), report.id())))
                .containsEntry(meeting.id(), "고객사 미팅")
                .containsEntry(report.id(), "보고서 마감")
                .hasSize(2);
        assertThat(views.seenBy(OWNER, List.of(meeting.id())).get(meeting.id()).startAt())
                .isEqualTo(meeting.startAt());
    }

    /** 함께 편집하는 사람은 소유자와 같은 제목을 본다. 함께하지 않는 일정은 없다. */
    @Test
    void givesASharedEditorTheTitleOfTheScheduleTheyJoined() {
        assertThat(titles(EDITOR, List.of(meeting.id(), report.id())))
                .containsExactlyEntriesOf(java.util.Map.of(meeting.id(), "고객사 미팅"));
    }

    @Test
    void leavesOutAScheduleThatIsGoneOrNeverVisible() {
        schedules.deleteById(meeting.id(), ScheduleDeletion.by(OWNER, ScheduleDeletedVia.APP));

        assertThat(titles(OWNER, List.of(meeting.id()))).isEmpty();
        assertThat(titles(EDITOR, List.of(meeting.id()))).isEmpty();
        assertThat(titles(STRANGER, List.of(report.id()))).isEmpty();
    }

    /** 함께하기에서 빠지면 더는 보이지 않는다. */
    @Test
    void leavesOutAScheduleTheEditorNoLongerJoins() {
        members.remove(meeting.id(), EDITOR);

        assertThat(titles(EDITOR, List.of(meeting.id()))).isEmpty();
    }

    private java.util.Map<UUID, String> titles(UUID userId, List<UUID> ids) {
        java.util.Map<UUID, String> titles = new java.util.HashMap<>();
        views.seenBy(userId, ids).forEach((id, schedule) -> titles.put(id, schedule.title()));
        return titles;
    }

    private static NewSchedule schedule(String title) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-29T15:00:00+09:00");
        return new NewSchedule(title, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

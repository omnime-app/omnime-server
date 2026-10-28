package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.calendarimport.ImportOrigin;
import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.SyncImportedSchedules;

/**
 * 가져온 이벤트가 일정이 되는 모양. 원본이 비워 둔 칸을 메우는 규칙을 고정한다 — 일정 모델이 거절할 값을
 * 그대로 넘기면 그 예약 하나가 계정의 동기화를 매번 같은 자리에서 멈춘다.
 */
class ImportedScheduleWriterTest {

    private static final UUID USER = UUID.randomUUID();
    private static final ImportOrigin ORIGIN = new ImportOrigin("naver_calendar", "/c/booking/", "네이버 예약");
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-27T14:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ImportedScheduleWriter writer =
            new ImportedScheduleWriter(new SyncImportedSchedules(schedules), ZoneId.of("Asia/Seoul"));

    @Test
    void recordsWhichCalendarAndEventTheScheduleCameFrom() {
        UUID id = writer.create(USER, event("uid-1", "OO헤어", "Asia/Seoul"), ORIGIN);

        Schedule schedule = schedules.findByIdAndUserId(id, USER).orElseThrow();
        assertThat(schedule.source()).isEqualTo(ScheduleSource.CALENDAR);
        assertThat(schedule.origin().platform()).isEqualTo("naver_calendar");
        assertThat(schedule.origin().roomId()).isEqualTo("/c/booking/");
        assertThat(schedule.origin().channelName()).isEqualTo("네이버 예약");
        assertThat(schedule.origin().externalMessageId()).isEqualTo("/c/booking/uid-1.ics");
    }

    @Test
    void fillsWhatTheOriginalLeftBlank() {
        UUID untitled = writer.create(USER, event("uid-1", " ", "Korea Standard Time"), ORIGIN);
        UUID longTitle = writer.create(USER, event("uid-2", "가".repeat(300), null), ORIGIN);

        Schedule first = schedules.findByIdAndUserId(untitled, USER).orElseThrow();
        assertThat(first.title()).isEqualTo("네이버 예약");
        assertThat(first.timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
        assertThat(schedules.findByIdAndUserId(longTitle, USER).orElseThrow().title())
                .hasSize(255);
    }

    /** 메모는 요금제 한도와 상관없이 받고, 저장 상한만 넘으면 앞에서부터 그만큼 남긴다. */
    @Test
    void keepsALongNoteAndCutsOnlyPastTheStorageCap() {
        String longNote = "가".repeat(3_000);
        UUID kept = writer.create(USER, event("uid-1", "OO헤어", longNote, "Asia/Seoul"), ORIGIN);
        UUID cut = writer.create(
                USER, event("uid-2", "OO헤어", "가".repeat(ScheduleNotes.MAX_STORED_LENGTH + 1), "Asia/Seoul"), ORIGIN);

        assertThat(schedules.findByIdAndUserId(kept, USER).orElseThrow().description())
                .isEqualTo(longNote);
        assertThat(schedules.findByIdAndUserId(cut, USER).orElseThrow().description())
                .hasSize(ScheduleNotes.MAX_STORED_LENGTH);
    }

    @Test
    void followsTheOriginalOnUpdate() {
        UUID id = writer.create(USER, event("uid-1", "OO헤어", "Asia/Seoul"), ORIGIN);

        writer.update(USER, id, event("uid-1", "OO헤어 (시간 변경)", "Asia/Seoul"), ORIGIN);

        assertThat(schedules.findByIdAndUserId(id, USER).orElseThrow().title()).isEqualTo("OO헤어 (시간 변경)");
    }

    private static RemoteEvent event(String uid, String title, String timezone) {
        return event(uid, title, null, timezone);
    }

    private static RemoteEvent event(String uid, String title, String description, String timezone) {
        return new RemoteEvent(
                "/c/booking/" + uid + ".ics",
                "v1",
                title,
                description,
                null,
                START,
                START.plusHours(1),
                false,
                timezone,
                false);
    }
}

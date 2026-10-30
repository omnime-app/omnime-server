package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.PreviewSeriesEdit;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 회차 하나를 다루는 API의 HTTP 계약 — 성공 모양과 오류 코드 전부. 규칙 자체는 도메인 시험이 본다. */
class ScheduleOccurrenceControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-24T00:00:00Z");
    private static final User USER = User.create("재영", ZoneId.of("Asia/Seoul"));
    private static final UUID CHALLENGE = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);

    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);

    private final ScheduleOccurrenceController controller = new ScheduleOccurrenceController(
            new ReviseOccurrence(overrides),
            new CancelOccurrence(overrides),
            new RestoreOccurrence(overrides),
            new SplitScheduleSeries(
                    schedules,
                    overrides,
                    new InMemoryScheduleSeriesSplits(schedules, overrides, completions, USER.timezone()),
                    InMemoryScheduleCategoryOwnership.allowingAll(),
                    (userId, categoryId) -> CHALLENGE.equals(categoryId)),
            new EditSharedSchedule(access, members, Clock.fixed(NOW, ZoneOffset.UTC)),
            new PreviewSeriesEdit(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(USER)),
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleSteps(new InMemoryScheduleSteps(), new InMemoryScheduleStepChecks()),
            new ListScheduleCompletions(completions),
            new ListScheduleOccurrences(schedules, overrides),
            new ScheduleNotes(ownerId -> 1500),
            Clock.fixed(NOW, ZoneOffset.UTC),
            TestGuards.allowing());

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER.id(), NOW))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void revisesOneOccurrenceAndAnswersItsShape() throws Exception {
        Schedule weekly = schedules.save(weekly(null));

        mockMvc.perform(
                        put("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"startAt": "2026-09-30T14:00:00+09:00", "endAt": "2026-09-30T15:00:00+09:00",
                                 "allDay": false, "title": "주간 회의 (장소 변경)", "location": "회의실 B"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(weekly.id().toString()))
                .andExpect(jsonPath("$.originalDate").value("2026-09-28"))
                // 요청 본문의 시각은 순간으로 읽혀 UTC로 돌아온다 — 다른 일정 칸과 같다.
                .andExpect(jsonPath("$.occurrenceStartAt").value("2026-09-30T05:00:00Z"))
                .andExpect(jsonPath("$.occurrenceEndAt").value("2026-09-30T06:00:00Z"))
                .andExpect(jsonPath("$.allDay").value(false))
                .andExpect(jsonPath("$.title").value("주간 회의 (장소 변경)"))
                .andExpect(jsonPath("$.location").value("회의실 B"))
                .andExpect(jsonPath("$.cancelled").value(false))
                .andExpect(jsonPath("$.overridden").value(true))
                .andExpect(jsonPath("$.override.date").value("2026-09-28"))
                .andExpect(jsonPath("$.override.startAt").value("2026-09-30T05:00:00Z"))
                .andExpect(jsonPath("$.override.title").value("주간 회의 (장소 변경)"));
    }

    /** 원래 회차와 같은 본문이면 예외가 없다(override가 비어 있다). */
    @Test
    void theOriginalShapeLeavesNoOverride() throws Exception {
        Schedule weekly = schedules.save(weekly(null));

        mockMvc.perform(
                        put("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"startAt": "2026-09-28T01:00:00Z", "endAt": "2026-09-28T02:00:00Z", "allDay": false,
                                 "title": "주간 회의", "location": "회의실 A"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overridden").value(false))
                .andExpect(jsonPath("$.override").doesNotExist());
    }

    @Test
    void answersEveryErrorWithItsCode() throws Exception {
        Schedule weekly = schedules.save(weekly(null));
        Schedule once = schedules.save(Schedule.create(USER.id(), input(ScheduleRecurrence.NONE, null)));
        Schedule imported = schedules.save(Schedule.imported(
                USER.id(),
                new ImportedScheduleContent(
                        "예약",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null),
                new ScheduleOrigin("naver", null, "캘린더", "event-1")));
        String move =
                """
                {"startAt": "2026-09-30T14:00:00+09:00", "endAt": "2026-09-30T15:00:00+09:00", "allDay": false}
                """;

        mockMvc.perform(put("/v1/schedules/{id}/occurrences/2026-09-28", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(move))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/v1/schedules/{id}/occurrences/2026-09-29", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(move))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_NOT_FOUND"));
        mockMvc.perform(put("/v1/schedules/{id}/occurrences/2026-09-28", imported.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(move))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_READ_ONLY"));
        mockMvc.perform(put("/v1/schedules/{id}/occurrences/2026-09-28", once.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(move))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOT_RECURRING"));
        mockMvc.perform(
                        put("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"startAt": "2027-10-30T14:00:00+09:00", "endAt": "2027-10-30T15:00:00+09:00"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_MOVE_TOO_FAR"));
        mockMvc.perform(
                        put("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"startAt": "2026-09-30T14:00:00+09:00", "endAt": "2026-09-30T13:00:00+09:00"}
                                """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refusesTheFiveHundredAndFirstOverride() throws Exception {
        Schedule daily = schedules.save(Schedule.create(USER.id(), input(ScheduleRecurrence.DAILY, null)));
        for (int offset = 0; offset < 500; offset++) {
            overrides.given(
                    daily.id(),
                    OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 21).plusDays(offset)));
        }

        mockMvc.perform(delete(
                        "/v1/schedules/{id}/occurrences/{date}",
                        daily.id(),
                        LocalDate.of(2026, 9, 21).plusDays(500)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TOO_MANY_OCCURRENCE_OVERRIDES"));
    }

    /** 지우기는 두 번 불러도 204, 원래대로도 없던 것이어도 204다. */
    @Test
    void cancelsAndRestoresIdempotently() throws Exception {
        Schedule weekly = schedules.save(weekly(null));

        mockMvc.perform(delete("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/v1/schedules/{id}/occurrences/2026-09-28", weekly.id()))
                .andExpect(status().isNoContent());
        org.assertj.core.api.Assertions.assertThat(overrides.of(weekly.id()).size())
                .isEqualTo(1);

        mockMvc.perform(delete("/v1/schedules/{id}/occurrences/2026-09-28/override", weekly.id()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/v1/schedules/{id}/occurrences/2026-09-28/override", weekly.id()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/v1/schedules/{id}/occurrences/2026-09-29/override", weekly.id()))
                .andExpect(status().isNoContent());
        org.assertj.core.api.Assertions.assertThat(overrides.of(weekly.id()).isEmpty())
                .isTrue();
    }

    @Test
    void splitsTheSeriesAndAnswersBothHalves() throws Exception {
        Schedule weekly = schedules.save(weekly(null));

        mockMvc.perform(post("/v1/schedules/{id}/occurrences/2026-10-05/split", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"주간 회의 (새 팀)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previous.id").value(weekly.id().toString()))
                .andExpect(jsonPath("$.previous.recurrenceEndAt").value("2026-10-04T23:59:59+09:00"))
                .andExpect(jsonPath("$.next.title").value("주간 회의 (새 팀)"))
                .andExpect(jsonPath("$.next.recurrence").value("WEEKLY"))
                .andExpect(jsonPath("$.next.occurrenceOverrides.length()").value(0));
    }

    @Test
    void refusesToSplitAChallenge() throws Exception {
        Schedule challenge = schedules.save(weekly(CHALLENGE));

        mockMvc.perform(post("/v1/schedules/{id}/occurrences/2026-10-05/split", challenge.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SPLIT_NOT_SUPPORTED"));
    }

    /** Q-A. 요일을 바꾸면 사라질 예외 수와 목록. 저장하지 않는다. */
    @Test
    void previewsWhatASeriesEditWouldDrop() throws Exception {
        Schedule weekly = schedules.save(weekly(null));
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 9, 28)));

        mockMvc.perform(post("/v1/schedules/{id}/series-edit-preview", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recurrenceWeekdays\": [3]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.droppedCount").value(1))
                .andExpect(jsonPath("$.dropped[0].date").value("2026-09-28"))
                .andExpect(jsonPath("$.dropped[0].cancelled").value(true));
        org.assertj.core.api.Assertions.assertThat(overrides.of(weekly.id()).size())
                .isEqualTo(1);
    }

    private static Schedule weekly(UUID categoryId) {
        return Schedule.create(USER.id(), input(ScheduleRecurrence.WEEKLY, categoryId));
    }

    private static NewSchedule input(ScheduleRecurrence recurrence, UUID categoryId) {
        return new NewSchedule(
                "주간 회의",
                null,
                OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                false,
                "Asia/Seoul",
                "회의실 A",
                null,
                categoryId,
                List.of(),
                recurrence,
                null);
    }
}

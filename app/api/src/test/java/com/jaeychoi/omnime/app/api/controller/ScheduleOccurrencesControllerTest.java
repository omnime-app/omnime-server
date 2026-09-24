package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleSteps;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 기간 안의 회차 조회의 HTTP 계약. 회차 규칙은 ScheduleOccurrencesTest가 본다. */
class ScheduleOccurrencesControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-24T00:00:00Z");
    private static final User USER = User.create("재영", ZoneId.of("Asia/Seoul"));

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();

    private final ScheduleController controller = new ScheduleController(
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            new ListScheduleCompletions(completions),
            null,
            null,
            new ListScheduleSteps(new InMemoryScheduleSteps()),
            null,
            null,
            null,
            new ListScheduleOccurrences(schedules),
            new GetUserProfile(InMemoryUsers.with(USER)),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER.id(), NOW))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void answersOneRowPerOccurrenceWithTheSeriesFieldsAndTheOccurrence() throws Exception {
        Schedule weekly = schedules.save(Schedule.create(
                USER.id(),
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        "3층 회의실",
                        null,
                        null,
                        List.of(10),
                        ScheduleRecurrence.WEEKLY,
                        null)));
        completions.complete(weekly.id(), java.time.LocalDate.of(2026, 9, 28), NOW);

        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-27T15:00:00Z")
                        .param("to", "2026-10-11T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(weekly.id().toString()))
                .andExpect(jsonPath("$[0].title").value("주간 회의"))
                .andExpect(jsonPath("$[0].startAt").value("2026-09-21T10:00:00+09:00"))
                .andExpect(jsonPath("$[0].recurrence").value("WEEKLY"))
                .andExpect(jsonPath("$[0].location").value("3층 회의실"))
                .andExpect(jsonPath("$[0].reminderMinutesBeforeList[0]").value(10))
                .andExpect(jsonPath("$[0].completedDates[0]").value("2026-09-28"))
                .andExpect(jsonPath("$[0].occurrenceStartAt").value("2026-09-28T10:00:00+09:00"))
                .andExpect(jsonPath("$[0].occurrenceEndAt").value("2026-09-28T11:00:00+09:00"))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-09-28"))
                .andExpect(jsonPath("$[0].schedule").doesNotExist())
                .andExpect(jsonPath("$[1].occurrenceDate").value("2026-10-05"));
    }

    /** 월요일에만 도는 회의는 수요일 하루에 없다. */
    @Test
    void leavesOutASeriesWithNoOccurrenceInThePeriod() throws Exception {
        schedules.save(Schedule.create(
                USER.id(),
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null)));

        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-22T15:00:00Z")
                        .param("to", "2026-09-23T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void refusesAPeriodLongerThanNinetyTwoDays() throws Exception {
        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-12-02T00:00:01Z"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-02T00:00:00Z")
                        .param("to", "2026-09-01T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }
}

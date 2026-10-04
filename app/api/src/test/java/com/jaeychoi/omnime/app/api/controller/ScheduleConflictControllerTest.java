package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** {@code POST /v1/me/schedule-conflicts}의 모양과 400. 규칙 자체는 {@code FindScheduleConflictsTest}가 본다. */
class ScheduleConflictControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");
    private static final User ME = User.create("현우", ZoneId.of("Asia/Seoul"));

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final SchedulesWithJoined visible =
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records);
    private final ScheduleConflictController controller = new ScheduleConflictController(
            new FindScheduleConflicts(
                    visible,
                    new ListScheduleOccurrences(visible, overrides, 92, records),
                    members,
                    92,
                    Clock.fixed(NOW, ZoneOffset.UTC)),
            new GetUserProfile(InMemoryUsers.with(ME)));

    @Test
    void returnsMyOverlappingSchedulesWithWhatWasChecked() throws Exception {
        Schedule dentist = schedules.save(Schedule.create(
                ME.id(),
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse("2026-10-16T10:30:00+09:00"),
                        OffsetDateTime.parse("2026-10-16T11:30:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));

        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "timezone": "Asia/Seoul"}
                        """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflicts", hasSize(1)))
                .andExpect(
                        jsonPath("$.conflicts[0].scheduleId").value(dentist.id().toString()))
                .andExpect(jsonPath("$.conflicts[0].title").value("치과"))
                .andExpect(jsonPath("$.conflicts[0].startAt").value("2026-10-16T10:30:00+09:00"))
                .andExpect(jsonPath("$.conflicts[0].endAt").value("2026-10-16T11:30:00+09:00"))
                .andExpect(jsonPath("$.conflicts[0].allDay").value(false))
                .andExpect(jsonPath("$.conflicts[0].at").value("2026-10-16"))
                .andExpect(jsonPath("$.conflicts[0].overlapMinutes").value(30))
                .andExpect(jsonPath("$.checkedUntil").value("2026-10-16T02:00:00Z"))
                .andExpect(jsonPath("$.truncated").value(false));
        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "excludeScheduleId": "%s"}
                        """
                        .formatted(dentist.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflicts", hasSize(0)));
    }

    @Test
    void refusesTimesThatDoNotMakeSense() throws Exception {
        find("{\"endAt\": \"2026-10-16T11:00:00+09:00\"}").andExpect(status().isBadRequest());
        find("{\"startAt\": \"2026-10-16T10:00:00+09:00\"}").andExpect(status().isBadRequest());
        find("""
                        {"startAt": "2026-10-16T11:00:00+09:00", "endAt": "2026-10-16T10:00:00+09:00"}
                        """)
                .andExpect(status().isBadRequest());
        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "recurrenceEndAt": "2026-12-01T00:00:00+09:00"}
                        """)
                .andExpect(status().isBadRequest());
        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "recurrence": "DAILY", "recurrenceWeekdays": [2]}
                        """)
                .andExpect(status().isBadRequest());
        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "recurrence": "WEEKLY", "recurrenceWeekdays": [8]}
                        """)
                .andExpect(status().isBadRequest());
        find("""
                        {"startAt": "2026-10-16T10:00:00+09:00", "endAt": "2026-10-16T11:00:00+09:00",
                         "timezone": "Mars/Base"}
                        """)
                .andExpect(status().isBadRequest());
    }

    private ResultActions find(String json) throws Exception {
        return mvc().perform(post("/v1/me/schedule-conflicts")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(ME.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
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
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.InMemoryTogetherLedger;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ReplaceScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.SetScheduleStepDone;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 반복 일정의 하위 작업 체크는 회차마다다 — 체크(PATCH)가 날짜를 받고, 상세·회차 목록·기간 목록이 그 회차의 체크를 그린다.
 * 날짜 없이 온 체크(옛 앱)는 "지금 회차"에 적힌다.
 */
class ScheduleStepChecksControllerTest {

    /** 2026-09-27 일요일 서울 정오. 매주 월요일 회의의 "지금 회차"는 9/28이다. */
    private static final Instant NOW = Instant.parse("2026-09-27T03:00:00Z");

    private static final User USER = User.create("재영", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 255, CLOCK);

    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);

    private final ScheduleController controller = new ScheduleController(
            null,
            null,
            null,
            null,
            new ListSchedulesInRange(schedules),
            null,
            access,
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
            null,
            null,
            new EditSharedSchedule(access, members, CLOCK),
            null,
            new TogetherChallenges(
                    new InMemoryTogetherLedger(members),
                    new InMemoryScheduleCompletions(),
                    members,
                    schedules,
                    TogetherEvents.none(),
                    CLOCK),
            new ListScheduleCompletions(new InMemoryScheduleCompletions()),
            replace,
            new SetScheduleStepDone(schedules, steps, checks, overrides, CLOCK),
            new ListScheduleSteps(steps, checks),
            null,
            new ListCourseStops(new InMemoryCourseStops()),
            null,
            null,
            null,
            null,
            ItineraryCategories.NONE,
            ShiftTypes.NONE,
            ShiftOvertimes.NONE,
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleOccurrences(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(USER)),
            new ScheduleNotes(ownerId -> 1500),
            TeamScheduleBadges.none(),
            NoPeoplePhotos.create(),
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER.id(), NOW))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void checksTheNamedOccurrenceAndDrawsEachOccurrenceOnItsOwn() throws Exception {
        Schedule weekly = weeklyWithSteps();
        UUID stepId = steps.of(weekly.id()).getFirst().id();

        mockMvc.perform(patch("/v1/schedules/{id}/steps/{stepId}", weekly.id(), stepId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true, \"occurrenceDate\": \"2026-10-05\"}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/schedules/{id}", weekly.id()).param("occurrenceDate", "2026-10-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].done").value(true))
                .andExpect(jsonPath("$.steps[1].done").value(false));
        mockMvc.perform(get("/v1/schedules/{id}", weekly.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].done").value(false));
        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-27T15:00:00Z")
                        .param("to", "2026-10-11T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].originalDate").value("2026-09-28"))
                .andExpect(jsonPath("$[0].stepTotal").value(2))
                .andExpect(jsonPath("$[0].stepDone").value(0))
                .andExpect(jsonPath("$[1].originalDate").value("2026-10-05"))
                .andExpect(jsonPath("$[1].stepDone").value(1));
    }

    /** Q-C. 옛 앱은 날짜 없이 보낸다 — 지금 회차(일요일에는 다음 날 월요일)에 적힌다. 기간 목록도 그 회차를 센다. */
    @Test
    void anOldAppCheckLandsOnTheCurrentOccurrence() throws Exception {
        Schedule weekly = weeklyWithSteps();
        UUID stepId = steps.of(weekly.id()).getFirst().id();

        mockMvc.perform(patch("/v1/schedules/{id}/steps/{stepId}", weekly.id(), stepId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true}"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/schedules/{id}", weekly.id()).param("occurrenceDate", "2026-09-28"))
                .andExpect(jsonPath("$.steps[0].done").value(true));
        mockMvc.perform(get("/v1/schedules/range")
                        .param("from", "2026-09-27T15:00:00Z")
                        .param("to", "2026-10-04T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stepTotal").value(2))
                .andExpect(jsonPath("$[0].stepDone").value(1));
    }

    @Test
    void refusesADateThatIsNotAnOccurrence() throws Exception {
        Schedule weekly = weeklyWithSteps();
        UUID stepId = steps.of(weekly.id()).getFirst().id();

        mockMvc.perform(patch("/v1/schedules/{id}/steps/{stepId}", weekly.id(), stepId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true, \"occurrenceDate\": \"2026-09-29\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_NOT_FOUND"));
    }

    private Schedule weeklyWithSteps() {
        Schedule weekly = schedules.save(Schedule.create(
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
        replace.replace(USER.id(), weekly.id(), List.of("안건 모으기", "회의록 보내기"));
        return weekly;
    }
}

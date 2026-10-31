package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/** 기간 안의 회차 조회의 HTTP 계약. 회차 규칙은 ScheduleOccurrencesTest가 본다. */
class ScheduleOccurrencesControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-24T00:00:00Z");
    private static final User USER = User.create("재영", ZoneId.of("Asia/Seoul"));

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);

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
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), Clock.systemUTC()),
            null,
            null,
            new EditSharedSchedule(access, members, Clock.fixed(NOW, ZoneOffset.UTC)),
            null,
            new TogetherChallenges(
                    new InMemoryTogetherLedger(members),
                    completions,
                    members,
                    schedules,
                    TogetherEvents.none(),
                    Clock.fixed(NOW, ZoneOffset.UTC)),
            new ListScheduleCompletions(completions),
            null,
            null,
            new ListScheduleSteps(new InMemoryScheduleSteps(), new InMemoryScheduleStepChecks()),
            null,
            new ListCourseStops(new InMemoryCourseStops()),
            null,
            null,
            null,
            null,
            ItineraryCategories.NONE,
            ShiftTypes.NONE,
            ShiftOvertimes.NONE,
            null,
            new ListScheduleOccurrences(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(USER)),
            new ScheduleNotes(ownerId -> 1500),
            TeamScheduleBadges.none(),
            NoPeoplePhotos.create(),
            Clock.fixed(NOW, ZoneOffset.UTC),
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

    /**
     * 회차 예외를 따른 회차 목록. 지운 회차는 줄이 없고, 옮긴 회차는 새 시각에 원래 날짜({@code originalDate})를 달고
     * 나온다. 완료 기록은 원래 날짜로 적혀 있어 기간 밖이어도 싣는다. 모든 줄에 계열의 예외 전부가 실린다.
     */
    @Test
    void followsOccurrenceOverridesAndCarriesTheNewFields() throws Exception {
        Schedule weekly = schedules.save(weeklyMeeting());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2026, 10, 5)));
        overrides.given(
                weekly.id(),
                OccurrenceOverride.of(
                        LocalDate.of(2026, 9, 28),
                        OffsetDateTime.parse("2026-10-07T14:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-07T15:00:00+09:00"),
                        false,
                        "주간 회의 (장소 변경)",
                        "회의실 B"));
        completions.complete(weekly.id(), LocalDate.of(2026, 9, 28), NOW);

        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-10-04T15:00:00Z")
                        .param("to", "2026-10-11T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].occurrenceStartAt").value("2026-10-07T14:00:00+09:00"))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-10-07"))
                .andExpect(jsonPath("$[0].originalDate").value("2026-09-28"))
                .andExpect(jsonPath("$[0].occurrenceTitle").value("주간 회의 (장소 변경)"))
                .andExpect(jsonPath("$[0].occurrenceLocation").value("회의실 B"))
                .andExpect(jsonPath("$[0].occurrenceAllDay").value(false))
                .andExpect(jsonPath("$[0].overridden").value(true))
                .andExpect(jsonPath("$[0].title").value("주간 회의"))
                .andExpect(jsonPath("$[0].completedDates[0]").value("2026-09-28"))
                .andExpect(jsonPath("$[0].occurrenceOverrides.length()").value(2))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].date").value("2026-09-28"))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].cancelled").value(false))
                .andExpect(jsonPath("$[0].occurrenceOverrides[1].date").value("2026-10-05"))
                .andExpect(jsonPath("$[0].occurrenceOverrides[1].cancelled").value(true));
    }

    /**
     * 회차 예외는 계열마다 응답의 첫 줄에만 싣는다. 다음 줄은 {@code null}("앞 줄을 보라")이고, 예외가 없는 계열의 첫 줄은
     * 빈 배열("예외 없음")이다 — 둘을 가르지 못하면 앱이 예외를 지운 것으로 읽는다.
     */
    @Test
    void carriesTheOverridesOnlyOnTheFirstRowOfEachSeries() throws Exception {
        Schedule weekly = schedules.save(weeklyMeeting());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2027, 1, 4)));
        schedules.save(Schedule.create(
                USER.id(),
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse("2026-10-01T09:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-01T10:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));

        mockMvc.perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-09-27T15:00:00Z")
                        .param("to", "2026-10-18T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-09-28"))
                .andExpect(jsonPath("$[0].occurrenceOverrides.length()").value(1))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].date").value("2027-01-04"))
                .andExpect(jsonPath("$[1].title").value("치과"))
                .andExpect(jsonPath("$[1].occurrenceOverrides").isArray())
                .andExpect(jsonPath("$[1].occurrenceOverrides.length()").value(0))
                .andExpect(jsonPath("$[2].occurrenceDate").value("2026-10-05"))
                .andExpect(jsonPath("$[2].occurrenceOverrides").value(nullValue()))
                .andExpect(jsonPath("$[3].occurrenceDate").value("2026-10-12"))
                .andExpect(jsonPath("$[3].occurrenceOverrides").value(nullValue()));
    }

    /** 기간 조회는 계열 행을 그대로 주고, 계열의 회차 예외를 기간과 상관없이 전부 싣는다. 반복이 아니면 빈 배열이다. */
    @Test
    void rangeCarriesEveryOverrideOfTheSeries() throws Exception {
        Schedule weekly = schedules.save(weeklyMeeting());
        overrides.given(weekly.id(), OccurrenceOverride.cancelled(LocalDate.of(2027, 1, 4)));

        mockMvc.perform(get("/v1/schedules/range")
                        .param("from", "2026-09-27T15:00:00Z")
                        .param("to", "2026-10-04T15:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].date").value("2027-01-04"))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].cancelled").value(true))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].startAt").doesNotExist());
    }

    private static Schedule weeklyMeeting() {
        return Schedule.create(
                USER.id(),
                new NewSchedule(
                        "주간 회의",
                        null,
                        OffsetDateTime.parse("2026-09-21T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-21T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        "회의실 A",
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null));
    }
}

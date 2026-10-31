package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ChangeCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.DeleteCourseStop;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 여정의 코스 — 더하기·고치기·지우기와, 상세·기간 목록에 싣기. 여정이 아니게 된 일정의 코스는 표에 남아도 싣지 않는다.
 */
class ScheduleCourseStopsControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-27T03:00:00Z");

    private static final User USER = User.create("재영", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID TRIP = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryCourseStops courseStops = new InMemoryCourseStops();
    private final Set<UUID> trips = new HashSet<>(Set.of(TRIP));
    private final ItineraryCategories itineraries = user -> trips;
    private final CourseStopLimits limits = new CourseStopLimits(100, 40, 100, 200);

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
            null,
            null,
            new ListScheduleSteps(steps, checks),
            null,
            new ListCourseStops(courseStops),
            new AddCourseStops(schedules, itineraries, courseStops, limits, CLOCK),
            new ChangeCourseStop(schedules, itineraries, courseStops, limits),
            new DeleteCourseStop(schedules, itineraries, courseStops),
            null,
            itineraries,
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
    void addedStopsComeBackInOrderAndRideOnTheDetailAndTheRange() throws Exception {
        Schedule trip = trip(TRIP);

        mockMvc.perform(
                        post("/v1/schedules/{id}/course-stops", trip.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"stops": [
                                  {"day": "2026-10-04", "time": "09:00", "title": "성산일출봉"},
                                  {"day": "2026-10-03", "title": "편의점"},
                                  {"day": "2026-10-03", "time": "11:00", "title": "새별오름", "location": "제주 애월읍"}
                                ]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].title").value("새별오름"))
                .andExpect(jsonPath("$[0].time").value("11:00"))
                .andExpect(jsonPath("$[0].location").value("제주 애월읍"))
                .andExpect(jsonPath("$[1].title").value("편의점"))
                .andExpect(jsonPath("$[1].time").doesNotExist())
                .andExpect(jsonPath("$[2].day").value("2026-10-04"));

        mockMvc.perform(get("/v1/schedules/{id}", trip.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseStops.length()").value(3));
        mockMvc.perform(get("/v1/schedules/range")
                        .param("from", "2026-10-01T00:00:00+09:00")
                        .param("to", "2026-10-10T00:00:00+09:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].courseStops.length()").value(3))
                .andExpect(jsonPath("$[0].courseStops[0].title").value("새별오름"));
    }

    @Test
    void theThreeUnprocessableCasesCarryTheirOwnCodes() throws Exception {
        Schedule trip = trip(TRIP);
        Schedule meeting = trip(UUID.randomUUID());

        mockMvc.perform(post("/v1/schedules/{id}/course-stops", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stops\": [{\"day\": \"2026-10-03\", \"title\": \"회의실\"}]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("NOT_ITINERARY"));
        mockMvc.perform(post("/v1/schedules/{id}/course-stops", trip.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stops\": [{\"day\": \"2026-10-09\", \"title\": \"우도\"}]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COURSE_STOP_OUT_OF_RANGE"));
    }

    /** 경계값 시험(2026-09-27)에서 찾은 것: 빈 줄은 500이었고, "24:00"은 그날 00:00으로, 빈 글은 시간 미정으로 조용히 읽혔다. */
    @Test
    void malformedLinesAndTimesAreRejected() throws Exception {
        Schedule trip = trip(TRIP);

        for (String body : List.of(
                "{\"stops\": [null]}",
                "{\"stops\": [{\"day\": \"2026-10-03\", \"time\": \"24:00\", \"title\": \"야시장\"}]}",
                "{\"stops\": [{\"day\": \"2026-10-03\", \"time\": \"\", \"title\": \"야시장\"}]}",
                "{\"stops\": [{\"day\": \"2026-10-03\", \"time\": \"9:00\", \"title\": \"야시장\"}]}")) {
            mockMvc.perform(post("/v1/schedules/{id}/course-stops", trip.id())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/v1/schedules/{id}/course-stops", trip.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stops\": [{\"day\": \"2026-10-03\", \"time\": \"23:59\", \"title\": \"야시장\"}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].time").value("23:59"));
    }

    @Test
    void aStopIsReplacedWholeAndCanLoseItsTime() throws Exception {
        Schedule trip = trip(TRIP);
        UUID stopId = addOne(trip);

        mockMvc.perform(put("/v1/schedules/{id}/course-stops/{stopId}", trip.id(), stopId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"day\": \"2026-10-03\", \"title\": \"협재해변\", \"memo\": \"노을\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].time").doesNotExist())
                .andExpect(jsonPath("$[0].memo").value("노을"));

        mockMvc.perform(delete("/v1/schedules/{id}/course-stops/{stopId}", trip.id(), stopId))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/v1/schedules/{id}/course-stops/{stopId}", trip.id(), stopId))
                .andExpect(status().isNotFound());
    }

    /** 여정에서 다른 성격으로 바꾸면 코스는 표에 남지만 싣지 않는다 — 다시 여정이면 그대로 보인다. */
    @Test
    void stopsOfAScheduleThatIsNoLongerAnItineraryAreNotShown() throws Exception {
        Schedule trip = trip(TRIP);
        addOne(trip);

        trips.clear();
        mockMvc.perform(get("/v1/schedules/{id}", trip.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseStops.length()").value(0));

        trips.add(TRIP);
        mockMvc.perform(get("/v1/schedules/{id}", trip.id()))
                .andExpect(jsonPath("$.courseStops.length()").value(1));
    }

    private UUID addOne(Schedule trip) throws Exception {
        mockMvc.perform(post("/v1/schedules/{id}/course-stops", trip.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stops\": [{\"day\": \"2026-10-03\", \"time\": \"15:30\", \"title\": \"협재해변\"}]}"))
                .andExpect(status().isCreated());
        return courseStops.of(trip.id()).getFirst().id();
    }

    private Schedule trip(UUID categoryId) {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-03T00:00:00+09:00");
        return schedules.save(Schedule.create(
                USER.id(),
                new NewSchedule(
                        "제주 여행",
                        null,
                        start,
                        start.plusDays(3),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        categoryId,
                        List.of(),
                        null,
                        null)));
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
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
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.PairExternalCalendars;
import com.jaeychoi.omnime.domain.schedule.usecase.SaveNewSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 동기화 묶음의 HTTP 계약. 항목마다 따로 처리해 하나가 거절돼도 나머지는 남고, 같은 짝으로 다시 보내도 두 벌이 되지 않는다.
 */
class ScheduleBatchControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-27T03:00:00Z");
    private static final User FREE = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final User PLUS = User.create("민수", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Map<UUID, Integer> PLAN_LIMITS = Map.of(FREE.id(), 500, PLUS.id(), 1500);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);

    private final UpdateSharedSchedule updateSharedSchedule = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            members,
            CLOCK);
    private final CreateSchedules createSchedules = new CreateSchedules(
            schedules,
            InMemoryScheduleCategoryOwnership.allowingAll(),
            ItineraryCategories.NONE,
            new SaveNewSchedules(schedules, RecordScheduleEdit.none()));
    /** 묶어 적기는 저장소 시험({@code JdbcExternalCalendarPairsTest})이 본다. 여기서는 모두 한 건 수정으로 간다. */
    private final PairExternalCalendars pairExternalCalendars =
            new PairExternalCalendars(new NoOwnedPairs(), updateSharedSchedule);

    private final ScheduleController controller = new ScheduleController(
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            createSchedules,
            pairExternalCalendars,
            null,
            null,
            null,
            access,
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
            updateSharedSchedule,
            null,
            null,
            null,
            new TogetherChallenges(
                    new InMemoryTogetherLedger(members), completions, members, schedules, TogetherEvents.none(), CLOCK),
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
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleOccurrences(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(FREE, PLUS)),
            new ScheduleNotes(PLAN_LIMITS::get),
            TeamScheduleBadges.none(),
            NoPeoplePhotos.create(),
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    @Test
    void createsEachItemAndRejectsOnlyTheBadOnes() throws Exception {
        as(FREE).perform(post("/v1/schedules/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch(
                                item("치과", "ext-1", "", true),
                                item("", "ext-2", "", true),
                                item("회의", "ext-3", "가".repeat(501), false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(3))
                .andExpect(jsonPath("$.results[0].schedule.title").value("치과"))
                .andExpect(jsonPath("$.results[0].rejection").doesNotExist())
                .andExpect(jsonPath("$.results[1].schedule").doesNotExist())
                .andExpect(jsonPath("$.results[1].rejection").value("invalid fields: title"))
                .andExpect(jsonPath("$.results[2].rejection").value("메모는 500자까지 적을 수 있어요."));

        assertThat(schedules.saved()).extracting(Schedule::title).containsExactly("치과");
    }

    @Test
    void sendingTheSamePairAgainReturnsTheSameSchedule() throws Exception {
        String request = batch(item("치과", "ext-1", "", true));
        as(FREE).perform(post("/v1/schedules/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk());
        as(FREE).perform(post("/v1/schedules/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].schedule.id")
                        .value(onlyScheduleOf(FREE).id().toString()));

        assertThat(schedules.saved()).hasSize(1);
    }

    @Test
    void refusesMoreThanTheBatchLimit() throws Exception {
        String[] items = new String[ScheduleController.MAX_BATCH + 1];
        for (int i = 0; i < items.length; i++) {
            items[i] = item("일정 " + i, "ext-" + i, "", true);
        }

        as(FREE).perform(post("/v1/schedules/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch(items)))
                .andExpect(status().isBadRequest());

        assertThat(schedules.saved()).isEmpty();
    }

    @Test
    void looksUpOnlyTheSchedulesTheUserCanSee() throws Exception {
        Schedule mine = schedules.save(Schedule.create(FREE.id(), meeting("준비물")));
        Schedule theirs = schedules.save(Schedule.create(PLUS.id(), meeting(null)));

        as(FREE).perform(post("/v1/schedules/lookup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": [\"%s\", \"%s\", \"%s\"]}"
                                .formatted(mine.id(), theirs.id(), UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules.length()").value(1))
                .andExpect(jsonPath("$.schedules[0].id").value(mine.id().toString()))
                .andExpect(jsonPath("$.schedules[0].description").value("준비물"));
    }

    @Test
    void pairsEachScheduleAndRejectsOnesTheUserCannotEdit() throws Exception {
        Schedule mine = schedules.save(Schedule.create(FREE.id(), meeting(null)));
        Schedule theirs = schedules.save(Schedule.create(PLUS.id(), meeting(null)));

        as(FREE).perform(post("/v1/schedules/external-calendar-pairs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairs\": [%s, %s]}"
                                .formatted(pair(mine.id(), "ext-1"), pair(theirs.id(), "ext-2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].scheduleId").value(mine.id().toString()))
                .andExpect(jsonPath("$.results[0].rejection").doesNotExist())
                .andExpect(jsonPath("$.results[1].rejection").exists());

        assertThat(schedules
                        .findById(mine.id())
                        .orElseThrow()
                        .externalCalendar()
                        .eventId())
                .isEqualTo("ext-1");
        assertThat(schedules
                        .findById(theirs.id())
                        .orElseThrow()
                        .externalCalendar()
                        .isPresent())
                .isFalse();
    }

    /** 형식이 틀린 짝은 그 항목만 거절한다 — 만들기 묶음과 같다. 하나 때문에 200개가 다시 와야 하지 않게. */
    @Test
    void rejectsOnlyTheMalformedPair() throws Exception {
        Schedule mine = schedules.save(Schedule.create(FREE.id(), meeting(null)));

        as(FREE).perform(post("/v1/schedules/external-calendar-pairs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pairs\": [%s, %s]}"
                                .formatted(pair(UUID.randomUUID(), ""), pair(mine.id(), "ext-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].rejection").value("invalid fields: externalCalendarEventId"))
                .andExpect(jsonPath("$.results[1].rejection").doesNotExist());

        assertThat(schedules
                        .findById(mine.id())
                        .orElseThrow()
                        .externalCalendar()
                        .eventId())
                .isEqualTo("ext-1");
    }

    private Schedule onlyScheduleOf(User user) {
        List<Schedule> found = schedules.saved().stream()
                .filter(schedule -> schedule.userId().equals(user.id()))
                .toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    private MockMvc as(User user) {
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(user.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static String batch(String... items) {
        return "{\"schedules\": [" + String.join(",", items) + "]}";
    }

    private static String item(String title, String externalEventId, String description, boolean fromCalendarSync) {
        return """
                {"title": "%s", "description": "%s", "startAt": "2026-09-28T15:00:00+09:00", "endAt": "2026-09-28T16:00:00+09:00",
                 "timezone": "Asia/Seoul", "externalCalendarProvider": "apple_local", "externalCalendarEventId": "%s",
                 "fromCalendarSync": %s}
                """
                .formatted(title, description, externalEventId, fromCalendarSync);
    }

    private static String pair(UUID scheduleId, String externalEventId) {
        return """
                {"scheduleId": "%s", "externalCalendarProvider": "apple_local", "externalCalendarEventId": "%s"}
                """
                .formatted(scheduleId, externalEventId);
    }

    private static NewSchedule meeting(String description) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의", description, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static final class NoOwnedPairs implements ExternalCalendarPairs {

        @Override
        public List<Pair> page(UUID userId, String provider, Optional<UUID> after, int limit) {
            return List.of();
        }

        @Override
        public Release release(UUID userId, String provider, Collection<UUID> importedScheduleIds) {
            return new Release(0, 0, 0, List.of());
        }

        @Override
        public List<PairWrite> pairOwned(UUID userId, List<PairRequest> pairs) {
            return pairs.stream().map(pair -> PairWrite.NOT_OWNED).toList();
        }
    }
}

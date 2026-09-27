package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.InMemoryTogetherLedger;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 메모 한도의 HTTP 계약. 사용자가 적은 메모는 소유자의 요금제(무료 500·Plus 1,500)로 402 {@code SCHEDULE_NOTES_LIMIT}이고,
 * 캘린더 동기화({@code fromCalendarSync})로 들어온 메모는 받는다 — 고정 1,000자를 400으로 거절하던 때는 애플 캘린더의 긴 메모
 * 하나가 앱의 동기화를 매번 같은 자리에서 멈췄다.
 */
class ScheduleNotesControllerTest {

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

    private final ScheduleController controller = new ScheduleController(
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new GetSchedule(schedules),
            null,
            null,
            null,
            access,
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
            new UpdateSharedSchedule(
                    access,
                    schedules,
                    new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
                    members,
                    CLOCK),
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
            null,
            new ListCourseStops(new InMemoryCourseStops()),
            null,
            null,
            null,
            null,
            ItineraryCategories.NONE,
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleOccurrences(schedules, overrides),
            new GetUserProfile(InMemoryUsers.with(FREE, PLUS)),
            new ScheduleNotes(PLAN_LIMITS::get),
            CLOCK);

    @Test
    void refusesAUserNoteOverTheFreePlan() throws Exception {
        as(FREE).perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create("가".repeat(501), false)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOTES_LIMIT"))
                .andExpect(jsonPath("$.message").value("메모는 500자까지 적을 수 있어요."));
    }

    @Test
    void acceptsAPlusNoteUpToItsPlanAndRefusesPastIt() throws Exception {
        as(PLUS).perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create("가".repeat(1500), false)))
                .andExpect(status().isCreated());

        as(PLUS).perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create("가".repeat(1501), false)))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOTES_LIMIT"));
    }

    /** 동기화로 들어온 메모는 요금제 한도와 상관없이 전부 받는다. */
    @Test
    void acceptsASyncedNoteOverThePlanInFull() throws Exception {
        String synced = "가".repeat(5_000);

        as(FREE).perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create(synced, true)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").value(synced));
    }

    @Test
    void cutsASyncedNoteAtTheStorageCap() throws Exception {
        as(FREE).perform(post("/v1/schedules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create("가".repeat(ScheduleNotes.MAX_STORED_LENGTH + 100), true)))
                .andExpect(status().isCreated());

        assertThat(onlyScheduleOf(FREE).description()).hasSize(ScheduleNotes.MAX_STORED_LENGTH);
    }

    @Test
    void refusesAUserEditOverThePlanAndAcceptsASyncedOne() throws Exception {
        Schedule meeting = schedules.save(Schedule.create(FREE.id(), meeting(null)));

        as(FREE).perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"%s\"}".formatted("가".repeat(501))))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOTES_LIMIT"));

        as(FREE).perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"%s\", \"fromCalendarSync\": true}".formatted("가".repeat(3_000))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("가".repeat(3_000)));
    }

    /** 메모를 싣지 않은 수정은 "그대로 두기"라 잴 것이 없다. 동기화로 받은 긴 메모가 있어도 다른 칸은 고칠 수 있다. */
    @Test
    void letsAnEditWithoutNotesThroughEvenWhenTheStoredNoteIsOverThePlan() throws Exception {
        Schedule meeting = schedules.save(Schedule.create(FREE.id(), meeting("가".repeat(3_000))));

        as(FREE).perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"주간 회의 4시로\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("주간 회의 4시로"))
                .andExpect(jsonPath("$.description").value("가".repeat(3_000)));
    }

    /** 공유 일정은 소유자의 요금제로 잰다. Plus인 함께하는 사람이 적어도 무료 소유자의 500자에서 막힌다. */
    @Test
    void measuresASharedScheduleByTheOwnersPlan() throws Exception {
        Schedule meeting = schedules.save(Schedule.create(FREE.id(), meeting(null)));
        members.join(meeting.id(), PLUS.id(), ScheduleRole.EDITOR);

        as(PLUS).perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"%s\"}".formatted("가".repeat(501))))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOTES_LIMIT"));
    }

    /** 한도보다 긴 메모는 저장되어 있어도 모델에게 넘기지 않는다. 잡을 만들기 전에 막는다. */
    @Test
    void refusesToSplitANoteOverThePlanBeforeCallingTheModel() throws Exception {
        Schedule meeting = schedules.save(Schedule.create(FREE.id(), meeting("가".repeat(501))));

        as(FREE).perform(post("/v1/schedules/{id}/steps/suggestions", meeting.id()))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SCHEDULE_NOTES_LIMIT"));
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

    private static String create(String description, boolean fromCalendarSync) {
        return """
                {"title": "주간 회의", "description": "%s", "startAt": "2026-09-28T15:00:00+09:00", "endAt": "2026-09-28T16:00:00+09:00",
                 "timezone": "Asia/Seoul", "fromCalendarSync": %s}
                """
                .formatted(description, fromCalendarSync);
    }

    private static NewSchedule meeting(String description) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의", description, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

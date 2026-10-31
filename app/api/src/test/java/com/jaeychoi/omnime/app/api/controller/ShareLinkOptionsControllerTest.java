package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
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
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.ListSchedulesInRange;
import com.jaeychoi.omnime.domain.schedule.usecase.SearchSchedules;
import com.jaeychoi.omnime.domain.schedule.usecase.UncompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 링크 옵션이 일정 읽기·쓰기에 닿는 자리 — 가린 칸(메모·장소·하위 작업)이 상세·목록·회차·검색 어디에서도 새지 않는지, 가린 칸을
 * 모르는 사람의 수정이 소유자의 값을 지우지 않는지, 체크만 가능한 자리가 체크만 하는지, 사람 없이 링크만 켜진 일정도 소유자에게
 * "공유 중"인지.
 */
class ShareLinkOptionsControllerTest {

    /** 2026-09-27 일요일 서울 정오. 매주 월요일 모임의 "지금 회차"는 9/28이다. */
    private static final Instant NOW = Instant.parse("2026-09-27T03:00:00Z");

    private static final User OWNER = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final User HIDDEN_FROM = User.create("민수", ZoneId.of("Asia/Seoul"));
    private static final User CHECKER = User.create("수진", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleStepChecks checks = new InMemoryScheduleStepChecks();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ReplaceScheduleSteps replace =
            new ReplaceScheduleSteps(schedules, steps, checks, userId -> 10, 255, CLOCK);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final SchedulesWithJoined visible = new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"));

    private final ScheduleController controller = new ScheduleController(
            null,
            null,
            null,
            new ListSchedules(visible, CLOCK),
            new ListSchedulesInRange(visible),
            new SearchSchedules(visible, CLOCK),
            access,
            new ViewSchedule(access, schedules, members, links, CLOCK),
            new UpdateSharedSchedule(
                    access,
                    schedules,
                    new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
                    members,
                    CLOCK),
            new DeleteOrLeaveSchedule(access, new DeleteSchedule(schedules), members),
            new EditSharedSchedule(access, members, CLOCK),
            new CheckOccurrence(
                    schedules,
                    overrides,
                    new CompleteScheduleOccurrence(schedules, completions, steps, checks, overrides, CLOCK),
                    new UncompleteScheduleOccurrence(schedules, completions, overrides),
                    new TogetherChallenges(
                            new InMemoryTogetherLedger(members),
                            completions,
                            members,
                            schedules,
                            TogetherEvents.none(),
                            CLOCK)),
            new TogetherChallenges(
                    new InMemoryTogetherLedger(members), completions, members, schedules, TogetherEvents.none(), CLOCK),
            new ListScheduleCompletions(completions),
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
            new ListScheduleOccurrences(visible, overrides),
            new GetUserProfile(InMemoryUsers.with(OWNER, HIDDEN_FROM, CHECKER)),
            new ScheduleNotes(ownerId -> 1500),
            TeamScheduleBadges.none(),
            NoPeoplePhotos.create(),
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    private final Schedule weekly = weeklyWithStepsAndAMovedPlace();

    {
        members.join(
                weekly.id(),
                HIDDEN_FROM.id(),
                ScheduleRole.EDITOR,
                null,
                HiddenFields.of(List.of(HiddenField.MEMO, HiddenField.LOCATION, HiddenField.STEPS)));
        members.join(weekly.id(), CHECKER.id(), ScheduleRole.CHECKER);
    }

    /** 가린 칸은 상세·기간 목록·회차 목록·예정 목록 어디에도 없다. 소유자와 가리지 않은 사람에게는 그대로다. */
    @Test
    void leavesTheHiddenFieldsOutOfEveryRead() throws Exception {
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/{id}", weekly.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(nullValue()))
                .andExpect(jsonPath("$.location").value(nullValue()))
                .andExpect(jsonPath("$.steps.length()").value(0))
                .andExpect(jsonPath("$.occurrenceOverrides.length()").value(0))
                .andExpect(jsonPath("$.sharing.role").value("EDITOR"))
                .andExpect(jsonPath("$.sharing.hasLiveLink").value(false));
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/range").param("from", FROM).param("to", TO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].location").value(nullValue()))
                .andExpect(jsonPath("$[0].stepTotal").value(0))
                .andExpect(jsonPath("$[0].occurrenceOverrides.length()").value(0));
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/occurrences").param("from", FROM).param("to", TO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].originalDate").value("2026-10-05"))
                .andExpect(jsonPath("$[1].location").value(nullValue()))
                .andExpect(jsonPath("$[1].occurrenceLocation").value(nullValue()))
                .andExpect(jsonPath("$[1].overridden").value(false))
                .andExpect(jsonPath("$[1].stepTotal").value(0));
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].location").value(nullValue()))
                .andExpect(jsonPath("$.content[0].occurrenceOverrides.length()").value(0));

        as(CHECKER)
                .perform(get("/v1/schedules/{id}", weekly.id()))
                .andExpect(jsonPath("$.description").value("계좌 1234"))
                .andExpect(jsonPath("$.location").value("강남역"))
                .andExpect(jsonPath("$.steps.length()").value(2));
        as(CHECKER)
                .perform(get("/v1/schedules/occurrences").param("from", FROM).param("to", TO))
                .andExpect(jsonPath("$[1].occurrenceLocation").value("다른 곳"));
    }

    /** 가린 메모·장소의 말로는 찾아지지 않는다. 보이는 제목으로는 찾아진다. */
    @Test
    void doesNotFindTheScheduleByAHiddenMemoOrPlace() throws Exception {
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/search").param("q", "계좌"))
                .andExpect(jsonPath("$.content.length()").value(0));
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/search").param("q", "강남"))
                .andExpect(jsonPath("$.content.length()").value(0));
        as(HIDDEN_FROM)
                .perform(get("/v1/schedules/search").param("q", "모임"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].location").value(nullValue()));
        as(CHECKER)
                .perform(get("/v1/schedules/search").param("q", "계좌"))
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    /** 가린 칸을 모르는 앱이 빈 글을 보내도 소유자의 메모·장소는 그대로다. 가린 하위 작업은 바꾸지도 체크하지도 못한다. */
    @Test
    void keepsTheOwnersHiddenValuesWhenTheMemberEditsAndRefusesHiddenSteps() throws Exception {
        as(HIDDEN_FROM)
                .perform(patch("/v1/schedules/{id}", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"모임 장소 바뀜\", \"description\": \"\", \"location\": \"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("모임 장소 바뀜"))
                .andExpect(jsonPath("$.description").value(nullValue()));
        as(HIDDEN_FROM)
                .perform(put("/v1/schedules/{id}/steps", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titles\": []}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_FIELD_HIDDEN"));
        UUID stepId = steps.of(weekly.id()).getFirst().id();
        as(HIDDEN_FROM)
                .perform(patch("/v1/schedules/{id}/steps/{stepId}", weekly.id(), stepId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_FIELD_HIDDEN"));

        as(OWNER)
                .perform(get("/v1/schedules/{id}", weekly.id()))
                .andExpect(jsonPath("$.title").value("모임 장소 바뀜"))
                .andExpect(jsonPath("$.description").value("계좌 1234"))
                .andExpect(jsonPath("$.location").value("강남역"))
                .andExpect(jsonPath("$.steps.length()").value(2));
    }

    /** 체크만 가능한 사람은 완료와 하위 작업을 체크하고, 그것이 마지막 수정이 된다. 내용은 바꾸지 못한다. */
    @Test
    void letsACheckerCheckButNotEdit() throws Exception {
        UUID stepId = steps.of(weekly.id()).getFirst().id();

        as(CHECKER)
                .perform(put("/v1/schedules/{id}/completions/{date}", weekly.id(), "2026-09-28"))
                .andExpect(status().isNoContent());
        as(CHECKER)
                .perform(patch("/v1/schedules/{id}/steps/{stepId}", weekly.id(), stepId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\": true, \"occurrenceDate\": \"2026-09-28\"}"))
                .andExpect(status().isNoContent());
        as(CHECKER)
                .perform(patch("/v1/schedules/{id}", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"몰래\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_CHECK_ONLY"));
        as(CHECKER)
                .perform(put("/v1/schedules/{id}/steps", weekly.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"titles\": [\"새 줄\"]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_CHECK_ONLY"));

        as(OWNER)
                .perform(get("/v1/schedules/{id}", weekly.id()).param("occurrenceDate", "2026-09-28"))
                .andExpect(jsonPath("$.steps[0].done").value(true))
                .andExpect(jsonPath("$.lastEdit.byMe").value(false))
                .andExpect(jsonPath("$.sharing.role").value("OWNER"));
    }

    /** 함께하는 사람이 없어도 켜진 링크가 있으면 소유자에게는 "공유 중"이고, 링크가 언제까지인지 붙는다. */
    @Test
    void marksTheOwnersScheduleSharedWhileOnlyALinkIsLive() throws Exception {
        Schedule solo = schedules.save(Schedule.create(
                OWNER.id(),
                new NewSchedule(
                        "혼자",
                        null,
                        OffsetDateTime.parse("2026-09-28T09:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-28T10:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of())));
        Instant until = NOW.plusSeconds(3600);
        links.locked(solo.id(), locked -> {
            locked.insertLink(
                    new ShareLink(UUID.randomUUID(), solo.id(), ScheduleRole.VIEWER, OWNER.id(), NOW, until, null),
                    "token");
            return null;
        });

        as(OWNER)
                .perform(get("/v1/schedules/range").param("from", FROM).param("to", TO))
                .andExpect(
                        jsonPath("$[?(@.id == '%s')].sharing.role", solo.id()).value("OWNER"))
                .andExpect(jsonPath("$[?(@.id == '%s')].sharing.memberCount", solo.id())
                        .value(0))
                .andExpect(jsonPath("$[?(@.id == '%s')].sharing.hasLiveLink", solo.id())
                        .value(true))
                .andExpect(jsonPath("$[?(@.id == '%s')].sharing.liveLinkUntil", solo.id())
                        .value("2026-09-27T04:00:00Z"));
        as(OWNER)
                .perform(get("/v1/schedules/{id}", solo.id()))
                .andExpect(jsonPath("$.sharing.role").value("OWNER"))
                .andExpect(jsonPath("$.sharing.memberCount").value(0))
                .andExpect(jsonPath("$.sharing.hasLiveLink").value(true))
                .andExpect(jsonPath("$.sharing.liveLinkUntil").value("2026-09-27T04:00:00Z"));
    }

    private static final String FROM = "2026-09-27T15:00:00Z";
    private static final String TO = "2026-10-11T15:00:00Z";

    /** 매주 월요일 모임. 메모·장소·하위 작업 둘, 그리고 10/5 회차에만 다른 장소. */
    private Schedule weeklyWithStepsAndAMovedPlace() {
        Schedule saved = schedules.save(Schedule.create(
                OWNER.id(),
                new NewSchedule(
                        "모임",
                        "계좌 1234",
                        OffsetDateTime.parse("2026-09-28T19:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-28T21:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        "강남역",
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null)));
        replace.replace(OWNER.id(), saved.id(), List.of("장소 예약", "회비 걷기"));
        new ReviseOccurrence(overrides)
                .revise(
                        OWNER.id(),
                        saved.id(),
                        LocalDate.parse("2026-10-05"),
                        new ReviseOccurrence.Change(null, null, null, null, "다른 곳"),
                        SEOUL);
        return saved;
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
}

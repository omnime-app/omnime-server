package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.ListCourseStops;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.overtime.ShiftOvertimes;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ManageScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.StopSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.together.CheckOccurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.together.InMemoryTogetherLedger;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftTypes;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ListScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListOverdueSchedules;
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
 * 함께 보는 일정의 HTTP 계약 — 상세에 실리는 자리·마지막 수정, 보기만 가능한 사람의 403 코드, 멤버의 삭제가 나가기인 것, 소유자의
 * 나가기가 409인 것. 규칙 자체는 {@code SharedScheduleTest}가 본다.
 */
class ScheduleSharingControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-26T04:42:00Z");
    private static final User OWNER = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final User EDITOR = User.create("민수", ZoneId.of("Asia/Seoul"));
    private static final User VIEWER = User.create("수진", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryAssetRepository photoAssets = new InMemoryAssetRepository();
    private final PeoplePhotos photos = new PeoplePhotos(
            InMemoryUsers.with(EDITOR.withProfilePhoto(photoOf(photoAssets, EDITOR.id()))),
            new GetAssetReadUrl(photoAssets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()));
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    /** 목록 유스케이스가 받는 저장소 — 소유한 일정에 함께하는 일정을 더한다. */
    private final SchedulesWithJoined visible = new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"));

    private final ScheduleController controller = new ScheduleController(
            null,
            null,
            null,
            new ListSchedules(visible, CLOCK),
            new ListSchedulesInRange(visible),
            new SearchSchedules(visible, CLOCK),
            access,
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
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
                    new CompleteScheduleOccurrence(
                            schedules,
                            completions,
                            new InMemoryScheduleSteps(),
                            new InMemoryScheduleStepChecks(),
                            overrides,
                            CLOCK),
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
            null,
            null,
            new ListScheduleSteps(new InMemoryScheduleSteps(), new InMemoryScheduleStepChecks()),
            new ListOverdueSchedules(visible, userId -> Set.of()),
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
            new GetUserProfile(InMemoryUsers.with(OWNER, EDITOR, VIEWER)),
            new ScheduleNotes(ownerId -> 1500),
            TeamScheduleBadges.none(),
            photos,
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    /** 사람 관리는 다른 컨트롤러다. {@code DELETE …/members/me}가 이쪽의 {@code …/members/{userId}}로 새지 않는지 함께 띄워 본다. */
    private final SharingManagementController management = new SharingManagementController(
            new ManageScheduleMembers(
                    access, links, ownerId -> new SharingAllowance(10, 3, List.of(Duration.ofHours(1)), 1)),
            new StopSharing(access, links),
            null,
            TestLenses.none());

    private final Schedule meeting = schedules.save(Schedule.create(OWNER.id(), meeting()));

    {
        members.join(meeting.id(), EDITOR.id(), ScheduleRole.EDITOR);
        members.join(meeting.id(), VIEWER.id(), ScheduleRole.VIEWER);
        members.nicknames.put(OWNER.id(), "재용");
        members.nicknames.put(EDITOR.id(), "민수");
    }

    @Test
    void describesTheViewersPlaceAndTheLastEditInTheDetail() throws Exception {
        as(EDITOR)
                .perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"회의 4시로\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastEdit.byMe").value(true));

        as(VIEWER)
                .perform(get("/v1/schedules/{id}", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("회의 4시로"))
                .andExpect(jsonPath("$.sharing.role").value("VIEWER"))
                .andExpect(jsonPath("$.sharing.memberCount").value(2))
                .andExpect(jsonPath("$.sharing.ownerName").value("재용"))
                .andExpect(jsonPath("$.lastEdit.name").value("민수"))
                .andExpect(jsonPath("$.lastEdit.photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.lastEdit.photoUrlExpiresAt").doesNotExist())
                .andExpect(jsonPath("$.lastEdit.byMe").value(false))
                .andExpect(jsonPath("$.lastEdit.at").value("2026-09-26T04:42:00Z"));
    }

    /** 공유하지 않는 일정의 응답은 지금 그대로다. */
    @Test
    void leavesAnUnsharedScheduleAsItWas() throws Exception {
        Schedule mine = schedules.save(Schedule.create(OWNER.id(), meeting()));

        as(OWNER)
                .perform(get("/v1/schedules/{id}", mine.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sharing").value(nullValue()))
                .andExpect(jsonPath("$.lastEdit").value(nullValue()));
    }

    @Test
    void refusesAViewersEditWithTheViewOnlyCode() throws Exception {
        as(VIEWER)
                .perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"몰래\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_VIEW_ONLY"));
        as(VIEWER)
                .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                        "/v1/schedules/{id}/completions/{date}", meeting.id(), "2026-09-28"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_VIEW_ONLY"));
    }

    @Test
    void hidesTheScheduleFromSomeoneOutsideIt() throws Exception {
        User stranger = User.create("남", ZoneId.of("Asia/Seoul"));
        as(stranger).perform(get("/v1/schedules/{id}", meeting.id())).andExpect(status().isNotFound());
    }

    /** 옛 앱의 삭제는 나가기다. 다른 사람에게는 그대로 남는다. */
    @Test
    void treatsAMembersDeleteAsLeaving() throws Exception {
        as(EDITOR).perform(delete("/v1/schedules/{id}", meeting.id())).andExpect(status().isNoContent());

        as(EDITOR).perform(get("/v1/schedules/{id}", meeting.id())).andExpect(status().isNotFound());
        as(OWNER).perform(get("/v1/schedules/{id}", meeting.id())).andExpect(status().isOk());
    }

    @Test
    void refusesTheOwnerLeavingWithAConflictCode() throws Exception {
        as(OWNER)
                .perform(delete("/v1/schedules/{id}/members/me", meeting.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SCHEDULE_OWNER_CANNOT_LEAVE"));
        as(VIEWER)
                .perform(delete("/v1/schedules/{id}/members/me", meeting.id()))
                .andExpect(status().isNoContent());
    }

    /** 함께하는 일정은 달력에 내 일정과 나란히 오고, 한 줄마다 내 자리와 사람 수가 붙는다. 혼자 쓰는 일정에는 없다. */
    @Test
    void listsTheSharedScheduleInEveryonesCalendarWithTheSharedMark() throws Exception {
        Schedule alone = schedules.save(Schedule.create(OWNER.id(), meeting()));
        String from = "2026-09-28T00:00:00+09:00";
        String to = "2026-09-29T00:00:00+09:00";

        as(VIEWER)
                .perform(get("/v1/schedules/range").param("from", from).param("to", to))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(meeting.id().toString()))
                .andExpect(jsonPath("$[0].sharing.role").value("VIEWER"))
                .andExpect(jsonPath("$[0].sharing.memberCount").value(2));
        as(OWNER)
                .perform(get("/v1/schedules/range").param("from", from).param("to", to))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '%s')].sharing.role", meeting.id())
                        .value("OWNER"))
                .andExpect(jsonPath("$[?(@.id == '%s')].sharing", alone.id()).value(contains(nullValue())));
        as(EDITOR)
                .perform(get("/v1/schedules/occurrences").param("from", from).param("to", to))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(meeting.id().toString()))
                .andExpect(jsonPath("$[0].sharing.role").value("EDITOR"));
    }

    @Test
    void findsTheSharedScheduleInSearchAndTheUpcomingList() throws Exception {
        as(VIEWER)
                .perform(get("/v1/schedules/search").param("q", "회의"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(meeting.id().toString()))
                .andExpect(jsonPath("$.content[0].sharing.role").value("VIEWER"));
        as(VIEWER)
                .perform(get("/v1/schedules"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(meeting.id().toString()));
    }

    /** 먼저 바꾼 사람이 있으면 옛 버전으로 보낸 수정은 409이고 누가 바꿨는지 실린다. 상세에 버전이 있다. */
    @Test
    void refusesAnEditOnAStaleVersionNamingWhoChangedItFirst() throws Exception {
        String seen = as(OWNER)
                .perform(get("/v1/schedules/{id}", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").isNumber())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long version = new ObjectMapper().readTree(seen).get("version").asLong();
        as(EDITOR)
                .perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"민수가 먼저\", \"version\": " + version + "}"))
                .andExpect(status().isOk());

        as(OWNER)
                .perform(patch("/v1/schedules/{id}", meeting.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"내가 나중\", \"version\": " + version + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SCHEDULE_CHANGED"))
                .andExpect(jsonPath("$.details[0].name").value("민수"))
                .andExpect(jsonPath("$.details[0].at").value("2026-09-26T04:42:00Z"));
    }

    @Test
    void letsTheOwnerManagePeopleWhileMembersStillLeaveThroughMe() throws Exception {
        as(OWNER)
                .perform(patch("/v1/schedules/{id}/members/{userId}", meeting.id(), VIEWER.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"EDITOR\"}"))
                .andExpect(status().isNoContent());
        as(OWNER)
                .perform(patch("/v1/schedules/{id}/members/{userId}", meeting.id(), OWNER.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"EDITOR\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SCHEDULE_MEMBER_NOT_FOUND"));
        as(EDITOR)
                .perform(delete("/v1/schedules/{id}/members/{userId}", meeting.id(), VIEWER.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_OWNER_ONLY"));
        as(EDITOR)
                .perform(delete("/v1/schedules/{id}/members/me", meeting.id()))
                .andExpect(status().isNoContent());

        as(OWNER).perform(delete("/v1/schedules/{id}/sharing", meeting.id())).andExpect(status().isNoContent());
        as(VIEWER).perform(get("/v1/schedules/{id}", meeting.id())).andExpect(status().isNotFound());
    }

    private MockMvc as(User user) {
        return MockMvcBuilders.standaloneSetup(controller, management)
                .setCustomArgumentResolvers(new FixedAccessToken(user.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static UUID photoOf(InMemoryAssetRepository assets, UUID ownerId) {
        UUID id = UUID.randomUUID();
        assets.save(Asset.pending(
                        id,
                        ownerId,
                        AssetType.PROFILE_PHOTO,
                        "public/" + ownerId + "/" + id + ".jpg",
                        "image/jpeg",
                        2048)
                .markUploaded());
        return id;
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.CreateTeamItinerary;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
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
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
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
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleBadges;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.handover.InMemoryTeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.ListMyTeamRequests;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.RejoinTeamAnniversary;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListMyTimePollRequests;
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
 * 모임 일정 API의 HTTP 계약 — 만들기·목록·내가 답할 것·답하기·신청·받기·답 현황·기념일 다시 넣기의 모양과 주요 오류 코드, 그리고
 * 기존 일정 응답(목록·기간·회차·상세)에 실리는 {@code team} 칸과 공유 멈추기의 409. 규칙 자체는 {@code domain:schedule}의 시험이 본다.
 */
class TeamScheduleControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final User LEADER = User.create("모임장", SEOUL);
    private static final User CREATOR = User.create("민지", SEOUL);
    private static final User AMY = User.create("현우", SEOUL);
    private static final User BEN = User.create("서연", SEOUL);
    private static final User STRANGER = User.create("남", SEOUL);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryAssetRepository photoAssets = new InMemoryAssetRepository();
    private final InMemoryUsers photoOwners = InMemoryUsers.with(
            LEADER.withProfilePhoto(photoOf(photoAssets, LEADER.id())),
            BEN.withProfilePhoto(photoOf(photoAssets, BEN.id())));
    private final PeoplePhotos photos = new PeoplePhotos(
            photoOwners, new GetAssetReadUrl(photoAssets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()));
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    private final SchedulesWithJoined visible =
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records);
    private final InMemoryTeamScheduleQueries queries = new InMemoryTeamScheduleQueries(schedules, members, records);
    private final ListTeamSchedules listTeamSchedules =
            new ListTeamSchedules(queries, schedules, records, members, teams, CLOCK);

    private final TeamScheduleChanges changes =
            new TeamScheduleChanges(records, members, TeamScheduleChangeNotices.NONE, CLOCK);
    private final TogetherChallenges together = new TogetherChallenges(
            new InMemoryTogetherLedger(members),
            completions,
            members,
            schedules,
            TogetherEvents.none(),
            CLOCK,
            records);
    private final DeleteOrLeaveSchedule deleteOrLeave = new DeleteOrLeaveSchedule(
            access,
            new DeleteSchedule(schedules),
            members,
            together::settleOpen,
            records,
            TeamScheduleEvents.NONE,
            CLOCK);

    private final InMemoryCourseStops courseStops = new InMemoryCourseStops();

    /** 모임 일정은 종류가 없어 일정에 적힌 성격으로 여정을 가른다 — 앱 조립의 {@code ItineraryCategoryIds}와 같다. */
    private final ItineraryCategories teamItineraries = new ItineraryCategories() {
        @Override
        public Set<UUID> idsFor(UUID userId) {
            return Set.of();
        }

        @Override
        public boolean isTeamItinerary(UUID scheduleId) {
            return records.teamOf(scheduleId)
                    .map(found -> found.categoryType() == TeamCategoryType.ITINERARY)
                    .orElse(false);
        }
    };

    private final CreateTeamSchedule createTeamSchedule =
            new CreateTeamSchedule(schedules, teams, records, links, TeamScheduleEvents.NONE, CLOCK);

    private final TeamScheduleController teamController = new TeamScheduleController(
            createTeamSchedule,
            new CreateTeamItinerary(
                    createTeamSchedule,
                    new AddCourseStops(
                            schedules, teamItineraries, courseStops, new CourseStopLimits(100, 40, 100, 200), CLOCK),
                    new TransactionTemplate(new NoTransactions())),
            listTeamSchedules,
            new ListMyTeamRequests(queries, schedules, records, members, teams),
            new AnswerTeamInvite(access, links, records, teams, TeamScheduleEvents.NONE, CLOCK),
            new ApplyToTeamSchedule(access, schedules, links, records, teams, TeamScheduleEvents.NONE, CLOCK),
            new DismissTeamSchedule(access, links, records, teams, CLOCK),
            new DecideTeamApplication(access, links, records, teams, TeamScheduleEvents.NONE, CLOCK),
            new RejoinTeamAnniversary(access, links, records, teams, CLOCK),
            new AnswerTeamReconfirm(access, links, records, teams, deleteOrLeave, together::settleOpen, CLOCK),
            new ViewTeamScheduleResponses(access, members, records),
            null,
            new ChangeParticipantsCanEdit(access, records),
            new ScheduleNotes(ownerId -> 1500),
            photos,
            new FindScheduleConflicts(
                    visible, new ListScheduleOccurrences(visible, overrides, 92, records), members, 92, CLOCK),
            new GetUserProfile(InMemoryUsers.with(LEADER, CREATOR, AMY, BEN, STRANGER)),
            new ListMyTimePollRequests(new InMemoryTimePolls(), members, teams),
            TestGuards.allowing(),
            TestLenses.none());

    private final ScheduleController scheduleController = new ScheduleController(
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
                    CLOCK,
                    changes),
            deleteOrLeave,
            new EditSharedSchedule(access, members, CLOCK, records, changes),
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
                    together),
            together,
            new ListScheduleCompletions(completions),
            null,
            null,
            new ListScheduleSteps(new InMemoryScheduleSteps(), new InMemoryScheduleStepChecks()),
            new ListOverdueSchedules(visible, userId -> Set.of()),
            new ListCourseStops(courseStops),
            null,
            null,
            null,
            null,
            ItineraryCategories.NONE,
            ShiftTypes.NONE,
            ShiftOvertimes.NONE,
            new InterpretationProvenanceLookup(null, null),
            new ListScheduleOccurrences(visible, overrides, 92, records),
            new GetUserProfile(InMemoryUsers.with(LEADER, CREATOR, AMY, BEN, STRANGER)),
            new ScheduleNotes(ownerId -> 1500),
            new TeamScheduleBadges(records, teams),
            photos,
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());
    private final SharingManagementController management = new SharingManagementController(
            new ManageScheduleMembers(
                    access, links, ownerId -> new SharingAllowance(10, 3, List.of(java.time.Duration.ofHours(1)), 1)),
            new StopSharing(access, links),
            null,
            TestLenses.none());

    private final UUID team = teams.team("디자인팀", LEADER.id());

    {
        members.teamRecords = records;
        members.clock = CLOCK;
        teams.join(team, CREATOR.id(), TeamMemberRole.MEMBER);
        teams.join(team, AMY.id(), TeamMemberRole.MEMBER);
        teams.join(team, BEN.id(), TeamMemberRole.MEMBER);
        members.nicknames.put(CREATOR.id(), "민지");
        members.nicknames.put(AMY.id(), "현우");
        members.nicknames.put(BEN.id(), "서연");
    }

    @Test
    void createsATeamScheduleAndListsItWithEachPersonsPlace() throws Exception {
        String id = create(CREATOR, body("ALL", "\"PLAIN\"", null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("디자인 리뷰"))
                .andExpect(jsonPath("$.categoryType").value("PLAIN"))
                .andExpect(jsonPath("$.myPlace").value("CREATOR"))
                .andExpect(jsonPath("$.participantCount").value(1))
                .andExpect(jsonPath("$.pendingApplicationCount").value(0))
                .andExpect(jsonPath("$.creatorName").value("민지"))
                .andExpect(jsonPath("$.handedOver").value(false))
                .andExpect(jsonPath("$.reconfirm.series").value(false))
                .andExpect(jsonPath("$.participantPreview", hasSize(1)))
                .andExpect(jsonPath("$.participantPreview[0].userId")
                        .value(CREATOR.id().toString()))
                .andReturn()
                .getResponse()
                .getContentAsString()
                .transform(TeamScheduleControllerTest::read)
                .get("id")
                .asText();

        as(AMY).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].myPlace").value("INVITED"))
                .andExpect(jsonPath("$.content[0].pendingApplicationCount").value(nullValue()))
                .andExpect(jsonPath("$.content[0].dismissed").value(false))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.dismissedCount").value(0));
        as(AMY).perform(get("/v1/teams/{teamId}/schedules", team).param("scope", "PAST"))
                .andExpect(jsonPath("$.content", hasSize(0)));
        as(AMY).perform(get("/v1/me/team-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.items[0].scheduleId").value(id))
                .andExpect(jsonPath("$.items[0].kind").value("INVITE"))
                .andExpect(jsonPath("$.items[0].team.name").value("디자인팀"))
                .andExpect(jsonPath("$.items[0].creatorName").value("민지"))
                .andExpect(jsonPath("$.items[0].handedOver").value(false));
    }

    @Test
    void marksAScheduleHandedOverWhenItsCreatorLeftTheTeam() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));
        answer(AMY, id, "JOIN");
        answer(BEN, id, "JOIN");

        new InMemoryTeamScheduleOwners(schedules, members, records)
                .handOver(UUID.fromString(id), CREATOR.id(), AMY.id(), NOW);

        as(BEN).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].creatorName").value("현우"))
                .andExpect(jsonPath("$.content[0].handedOver").value(true));
        as(BEN).perform(get("/v1/schedules/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.handedOver").value(true));
        as(BEN).perform(get("/v1/schedules"))
                .andExpect(jsonPath("$.content[0].team.handedOver").value(true));
        as(LEADER)
                .perform(get("/v1/me/team-requests"))
                .andExpect(jsonPath("$.items[0].scheduleId").value(id))
                .andExpect(jsonPath("$.items[0].creatorName").value("현우"))
                .andExpect(jsonPath("$.items[0].handedOver").value(true));
    }

    @Test
    void carriesMyOverlappingSchedulesOnTheRowsIAmDecidingOn() throws Exception {
        schedules.save(Schedule.create(
                AMY.id(),
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse("2026-10-05T10:30:00+09:00"),
                        OffsetDateTime.parse("2026-10-05T11:30:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));

        as(AMY).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].conflicts.count").value(1))
                .andExpect(jsonPath("$.content[0].conflicts.first.title").value("치과"))
                .andExpect(jsonPath("$.content[0].conflicts.first.startAt").value("2026-10-05T10:30:00+09:00"))
                .andExpect(jsonPath("$.content[0].conflicts.first.allDay").value(false));
        as(AMY).perform(get("/v1/me/team-requests"))
                .andExpect(jsonPath("$.items[0].conflicts.count").value(1))
                .andExpect(jsonPath("$.items[0].conflicts.first.title").value("치과"));
        as(BEN).perform(get("/v1/me/team-requests"))
                .andExpect(jsonPath("$.items[0].conflicts.count").value(0))
                .andExpect(jsonPath("$.items[0].conflicts.first").value(nullValue()));
        as(CREATOR)
                .perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].myPlace").value("CREATOR"))
                .andExpect(jsonPath("$.content[0].conflicts").value(nullValue()));
    }

    @Test
    void refusesBadCreateRequestsWithTheirCodes() throws Exception {
        create(CREATOR, body("ALL", null, null, null)).andExpect(status().isBadRequest());
        create(CREATOR, body("SELECTED", "\"PLAIN\"", "[]", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_TARGETS_EMPTY"));
        create(CREATOR, body("SELECTED", "\"PLAIN\"", "[\"" + STRANGER.id() + "\"]", null))
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_TARGET_NOT_MEMBER"));
        create(STRANGER, body("ALL", "\"PLAIN\"", null, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
        teams.endsAt(team, Instant.parse("2026-10-04T12:00:00Z"));
        create(CREATOR, body("ALL", "\"PLAIN\"", null, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_AFTER_END"))
                .andExpect(jsonPath("$.details[0].teamEndsAt").value("2026-10-04T12:00:00Z"));
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);
        create(CREATOR, body("ALL", "\"PLAIN\"", null, null))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("TEAM_ENDED"));
    }

    @Test
    void answersAppliesAndDecides() throws Exception {
        String id = idOf(create(CREATOR, body("SELECTED", "\"PLAIN\"", "[\"" + AMY.id() + "\"]", "true")));

        answer(AMY, id, "DECLINE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("DECLINED"));
        answer(AMY, id, "JOIN").andExpect(jsonPath("$.myPlace").value("PARTICIPANT"));
        answer(BEN, id, "JOIN")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_ANSWER_NOT_ALLOWED"));

        as(BEN).perform(post("/v1/schedules/{id}/team/apply", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("APPLIED"));
        as(CREATOR)
                .perform(get("/v1/schedules/{id}/team/applications", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(BEN.id().toString()))
                .andExpect(jsonPath("$[0].name").value("서연"))
                .andExpect(jsonPath("$[0].photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$[0].photoUrlExpiresAt").doesNotExist());
        as(AMY).perform(get("/v1/schedules/{id}/team/applications", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_OWNER_ONLY"));
        as(CREATOR)
                .perform(post("/v1/schedules/{id}/team/applications/{userId}/decline", id, BEN.id()))
                .andExpect(status().isNoContent());
        as(BEN).perform(post("/v1/schedules/{id}/team/apply", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_APPLY_NOT_ALLOWED"));
        as(CREATOR)
                .perform(post("/v1/schedules/{id}/team/applications/{userId}/accept", id, LEADER.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_APPLICATION_NOT_FOUND"));
        as(STRANGER).perform(post("/v1/schedules/{id}/team/apply", id)).andExpect(status().isNotFound());
    }

    @Test
    void cancelsAnApplicationAndTheCreatorAcceptsAnother() throws Exception {
        String id = idOf(create(CREATOR, body("SELECTED", "\"PLAIN\"", "[\"" + AMY.id() + "\"]", null)));

        as(BEN).perform(post("/v1/schedules/{id}/team/apply", id));
        as(BEN).perform(delete("/v1/schedules/{id}/team/apply", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("CAN_APPLY"));
        as(LEADER).perform(post("/v1/schedules/{id}/team/apply", id));
        as(CREATOR)
                .perform(post("/v1/schedules/{id}/team/applications/{userId}/accept", id, LEADER.id()))
                .andExpect(status().isNoContent());

        as(CREATOR)
                .perform(get("/v1/schedules/{id}/team/responses", id))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.participants[0].userId").value(LEADER.id().toString()))
                .andExpect(jsonPath("$.participants[0].photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.pending[0].name").value("현우"))
                .andExpect(jsonPath("$.pending[0].photoUrl").doesNotExist())
                .andExpect(jsonPath("$.declined", hasSize(0)))
                .andExpect(jsonPath("$.noResponse", hasSize(0)));
    }

    @Test
    void createsATeamItineraryWithItsCourseInOneGo() throws Exception {
        String id = idOf(create(
                        CREATOR,
                        itinerary(
                                "ITINERARY",
                                """
                                [{"day": "2026-11-01", "time": "10:00", "title": "성산일출봉"},
                                 {"day": "2026-11-02", "title": "섭지코지", "location": "서귀포"}]
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryType").value("ITINERARY"))
                .andExpect(jsonPath("$.allDay").value(true)));

        as(CREATOR)
                .perform(get("/v1/schedules/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courseStops", hasSize(2)))
                .andExpect(jsonPath("$.courseStops[0].title").value("성산일출봉"))
                .andExpect(jsonPath("$.courseStops[0].time").value("10:00"))
                .andExpect(jsonPath("$.courseStops[1].location").value("서귀포"));
    }

    @Test
    void refusesACourseOnANonItineraryOrOutsideTheTrip() throws Exception {
        create(CREATOR, itinerary("PLAIN", "[{\"day\": \"2026-11-01\", \"title\": \"성산일출봉\"}]"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("NOT_ITINERARY"));
        create(CREATOR, itinerary("ITINERARY", "[{\"day\": \"2026-11-09\", \"title\": \"성산일출봉\"}]"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("COURSE_STOP_OUT_OF_RANGE"));
        create(CREATOR, itinerary("ITINERARY", "[{\"day\": \"2026-11-01\", \"title\": \"\"}]"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void dismissesAnApplicableScheduleAndShowsItOnTheRow() throws Exception {
        String id = idOf(create(CREATOR, body("SELECTED", "\"PLAIN\"", "[\"" + AMY.id() + "\"]", "true")));

        as(BEN).perform(put("/v1/schedules/{id}/team/dismissal", id)).andExpect(status().isNoContent());
        as(BEN).perform(put("/v1/schedules/{id}/team/dismissal", id)).andExpect(status().isNoContent());

        as(BEN).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].myPlace").value("CAN_APPLY"))
                .andExpect(jsonPath("$.content[0].dismissed").value(true))
                .andExpect(jsonPath("$.dismissedCount").value(1));
        as(BEN).perform(get("/v1/teams/{teamId}/schedules", team).param("scope", "PAST"))
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.dismissedCount").value(1));
        as(LEADER)
                .perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].myPlace").value("CAN_APPLY"))
                .andExpect(jsonPath("$.content[0].dismissed").value(false))
                .andExpect(jsonPath("$.dismissedCount").value(0));
        as(AMY).perform(put("/v1/schedules/{id}/team/dismissal", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_DISMISS_NOT_ALLOWED"));
        as(CREATOR)
                .perform(put("/v1/schedules/{id}/team/dismissal", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_DISMISS_NOT_ALLOWED"));
        as(STRANGER).perform(put("/v1/schedules/{id}/team/dismissal", id)).andExpect(status().isNotFound());

        as(BEN).perform(delete("/v1/schedules/{id}/team/dismissal", id)).andExpect(status().isNoContent());
        as(BEN).perform(delete("/v1/schedules/{id}/team/dismissal", id)).andExpect(status().isNoContent());
        as(BEN).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].dismissed").value(false))
                .andExpect(jsonPath("$.dismissedCount").value(0));
    }

    @Test
    void previewsUpToThreeParticipantsWithTheirPhotosOwnerFirst() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));
        answer(AMY, id, "JOIN");
        answer(BEN, id, "JOIN");
        answer(LEADER, id, "JOIN");

        as(AMY).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].participantCount").value(4))
                .andExpect(jsonPath("$.content[0].participantPreview", hasSize(3)))
                .andExpect(jsonPath("$.content[0].participantPreview[0].userId")
                        .value(CREATOR.id().toString()))
                .andExpect(jsonPath("$.content[0].participantPreview[0].name").value("민지"))
                .andExpect(
                        jsonPath("$.content[0].participantPreview[0].photoUrl").doesNotExist());
        String body = as(AMY).perform(get("/v1/teams/{teamId}/schedules", team))
                .andReturn()
                .getResponse()
                .getContentAsString();
        for (JsonNode person : read(body).get("content").get(0).get("participantPreview")) {
            String userId = person.get("userId").asText();
            boolean hasPhoto = userId.equals(BEN.id().toString())
                    || userId.equals(LEADER.id().toString());
            if (hasPhoto) {
                assertThat(person.get("photoUrl").asText()).startsWith("https://");
                assertThat(person.has("photoUrlExpiresAt")).isFalse();
            } else {
                assertThat(person.hasNonNull("photoUrl")).isFalse();
            }
        }
    }

    @Test
    void applyingClearsTheDismissal() throws Exception {
        String id = idOf(create(CREATOR, body("SELECTED", "\"PLAIN\"", "[\"" + AMY.id() + "\"]", "true")));
        as(BEN).perform(put("/v1/schedules/{id}/team/dismissal", id));

        as(BEN).perform(post("/v1/schedules/{id}/team/apply", id))
                .andExpect(jsonPath("$.myPlace").value("APPLIED"));
        as(BEN).perform(delete("/v1/schedules/{id}/team/apply", id));

        as(BEN).perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].myPlace").value("CAN_APPLY"))
                .andExpect(jsonPath("$.content[0].dismissed").value(false));
    }

    @Test
    void carriesTheTeamBlockOnListRangeOccurrencesAndDetail() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"TODO\"", null, null)));
        answer(AMY, id, "JOIN");

        as(AMY).perform(get("/v1/schedules"))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].team.id").value(team.toString()))
                .andExpect(jsonPath("$.content[0].team.name").value("디자인팀"))
                .andExpect(jsonPath("$.content[0].team.color").value("#6366F2"))
                .andExpect(jsonPath("$.content[0].team.myPlace").value("PARTICIPANT"))
                .andExpect(jsonPath("$.content[0].team.categoryType").value("TODO"))
                .andExpect(jsonPath("$.content[0].team.reconfirm.series").value(false))
                .andExpect(jsonPath("$.content[0].team.handedOver").value(false))
                .andExpect(jsonPath("$.content[0].sharing.role").value("CHECKER")) // 새 모임 일정은 참여자 편집이 꺼진 채 만들어진다
                .andExpect(jsonPath("$.content[0].sharing.categoryType").value("TODO"));
        as(CREATOR)
                .perform(get("/v1/schedules/range")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-06T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].team.myPlace").value("CREATOR"))
                .andExpect(jsonPath("$[0].color").value(nullValue()));
        as(AMY).perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-06T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].team.myPlace").value("PARTICIPANT"));
        as(CREATOR)
                .perform(get("/v1/schedules/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.myPlace").value("CREATOR"))
                .andExpect(jsonPath("$.team.categoryType").value("TODO"))
                .andExpect(jsonPath("$.team.pendingApplicationCount").value(0))
                .andExpect(jsonPath("$.team.handedOver").value(false));
        as(BEN).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.myPlace").value("INVITED"))
                .andExpect(jsonPath("$.team.pendingApplicationCount").value(nullValue()));
    }

    @Test
    void listsATeamScheduleOnlyInTheCalendarsOfItsCreatorAndParticipants() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));

        as(CREATOR)
                .perform(get("/v1/schedules"))
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].team.myPlace").value("CREATOR"));
        as(BEN).perform(get("/v1/schedules")).andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void anAnniversaryCanBeTakenOutAndPutBack() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"ANNIVERSARY\"", null, null)));

        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.myPlace").value("PARTICIPANT"));
        as(AMY).perform(delete("/v1/schedules/{id}/members/me", id)).andExpect(status().isNoContent());
        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.myPlace").value("REMOVED"));
        as(AMY).perform(post("/v1/schedules/{id}/team/rejoin", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("PARTICIPANT"));
        String plain = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));
        as(AMY).perform(post("/v1/schedules/{id}/team/rejoin", plain))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_REJOIN_NOT_ALLOWED"));
    }

    @Test
    void refusesToStopSharingATeamSchedule() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null)));

        as(CREATOR)
                .perform(delete("/v1/schedules/{id}/sharing", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_NOT_SHAREABLE"));
    }

    @Test
    void aTimeChangeAsksParticipantsAgainAndTheyAnswer() throws Exception {
        String id = idOf(create(CREATOR, weekly()));
        answer(AMY, id, "JOIN");
        answer(BEN, id, "JOIN");

        as(CREATOR)
                .perform(
                        patch("/v1/schedules/{id}", id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"startAt": "2026-10-05T15:00:00+09:00", "endAt": "2026-10-05T17:00:00+09:00"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team.reconfirm.series").value(false));

        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.myPlace").value("PARTICIPANT"))
                .andExpect(jsonPath("$.team.reconfirm.series").value(true));
        as(AMY).perform(put("/v1/schedules/{id}/team/reconfirm", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\": \"JOIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("PARTICIPANT"))
                .andExpect(jsonPath("$.reconfirm.series").value(false));
        as(AMY).perform(put("/v1/schedules/{id}/team/reconfirm", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\": \"JOIN\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_SCHEDULE_RECONFIRM_NOT_PENDING"));
        as(BEN).perform(put("/v1/schedules/{id}/team/reconfirm", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\": \"DECLINE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myPlace").value("CAN_APPLY"));
        as(BEN).perform(get("/v1/schedules")).andExpect(jsonPath("$.content", hasSize(0)));
        as(CREATOR)
                .perform(put("/v1/schedules/{id}/team/reconfirm", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\": \"JOIN\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void aSkippedOccurrenceLooksCancelledOnlyToThePersonWhoSkippedIt() throws Exception {
        String id = idOf(create(CREATOR, weekly()));
        answer(AMY, id, "JOIN");
        LocalDate second = LocalDate.parse("2026-10-12");
        records.skip(UUID.fromString(id), AMY.id(), second);

        as(AMY).perform(get("/v1/schedules/range")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-20T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].occurrenceOverrides", hasSize(1)))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].date").value("2026-10-12"))
                .andExpect(jsonPath("$[0].occurrenceOverrides[0].cancelled").value(true));
        as(AMY).perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-20T00:00:00+09:00"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].originalDate").value("2026-10-05"))
                .andExpect(jsonPath("$[1].originalDate").value("2026-10-19"));
        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.occurrenceOverrides[0].cancelled").value(true));
        as(CREATOR)
                .perform(get("/v1/schedules/range")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-20T00:00:00+09:00"))
                .andExpect(jsonPath("$[0].occurrenceOverrides", hasSize(0)));
        as(CREATOR)
                .perform(get("/v1/schedules/occurrences")
                        .param("from", "2026-10-05T00:00:00+09:00")
                        .param("to", "2026-10-20T00:00:00+09:00"))
                .andExpect(jsonPath("$", hasSize(3)));
    }

    /**
     * 참여자 편집(2026-10-09): 새 모임 일정은 꺼진 채 만들어져 참여자는 체크·자기 알림만 하고, 주인이 켜면 참여자도 고친다. 켜고 끄기는
     * 주인만이다.
     */
    @Test
    void participantsOnlyCheckUntilTheOwnerLetsThemEdit() throws Exception {
        String id = idOf(create(CREATOR, body("ALL", "\"PLAIN\"", null, null))
                .andExpect(jsonPath("$.participantsCanEdit").value(false)));
        answer(AMY, id, "JOIN");

        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.participantsCanEdit").value(false))
                .andExpect(jsonPath("$.sharing.role").value("CHECKER"));
        as(AMY).perform(get("/v1/schedules"))
                .andExpect(jsonPath("$.content[0].team.participantsCanEdit").value(false))
                .andExpect(jsonPath("$.content[0].sharing.role").value("CHECKER"));
        as(AMY).perform(patch("/v1/schedules/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"가로채기\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_CHECK_ONLY"));
        as(AMY).perform(patch("/v1/schedules/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reminderMinutesBeforeList\": [30]}"))
                .andExpect(status().isOk());
        as(AMY).perform(changeParticipantsCanEdit(id, true))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_OWNER_ONLY"));

        as(CREATOR).perform(changeParticipantsCanEdit(id, true)).andExpect(status().isNoContent());

        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.participantsCanEdit").value(true))
                .andExpect(jsonPath("$.sharing.role").value("EDITOR"));
        as(AMY).perform(patch("/v1/schedules/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"함께 고친 리뷰\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("함께 고친 리뷰"));
        as(CREATOR)
                .perform(get("/v1/teams/{teamId}/schedules", team))
                .andExpect(jsonPath("$.content[0].participantsCanEdit").value(true));
    }

    @Test
    void createsATeamScheduleThatParticipantsMayEditWhenAsked() throws Exception {
        String json = body("ALL", "\"PLAIN\"", null, null)
                .replace("\"applyOpen\"", "\"participantsCanEdit\": true, \"applyOpen\"");

        String id = idOf(create(CREATOR, json)
                .andExpect(jsonPath("$.participantsCanEdit").value(true)));
        answer(AMY, id, "JOIN");

        as(AMY).perform(get("/v1/schedules/{id}", id))
                .andExpect(jsonPath("$.team.participantsCanEdit").value(true))
                .andExpect(jsonPath("$.sharing.role").value("EDITOR"));
    }

    private static MockHttpServletRequestBuilder changeParticipantsCanEdit(String id, boolean allowed) {
        return put("/v1/schedules/{id}/team/participants-can-edit", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"participantsCanEdit\": " + allowed + "}");
    }

    private static String weekly() {
        return """
                {"title": "주간 회의", "startAt": "2026-10-05T10:00:00+09:00", "endAt": "2026-10-05T11:00:00+09:00",
                 "timezone": "Asia/Seoul", "audience": "ALL", "categoryType": "PLAIN", "recurrence": "WEEKLY"}
                """;
    }

    private static String itinerary(String categoryType, String courseStops) {
        return """
                {"title": "제주 여행", "startAt": "2026-11-01T00:00:00+09:00", "endAt": "2026-11-03T00:00:00+09:00",
                 "allDay": true, "timezone": "Asia/Seoul", "audience": "ALL", "categoryType": "%s", "courseStops": %s}
                """
                .formatted(categoryType, courseStops);
    }

    private static String body(String audience, String categoryType, String targets, String applyOpen) {
        return """
                {"title": "디자인 리뷰", "startAt": "2026-10-05T10:00:00+09:00", "endAt": "2026-10-05T11:00:00+09:00",
                 "timezone": "Asia/Seoul", "audience": "%s", "categoryType": %s, "targetUserIds": %s, "applyOpen": %s}
                """
                .formatted(audience, categoryType, targets, applyOpen);
    }

    private ResultActions create(User user, String json) throws Exception {
        return as(user).perform(post("/v1/teams/{teamId}/schedules", team)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions answer(User user, String id, String answer) throws Exception {
        return as(user).perform(put("/v1/schedules/{id}/team/answer", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answer\": \"" + answer + "\"}"));
    }

    private static String idOf(ResultActions created) throws Exception {
        return read(created.andReturn().getResponse().getContentAsString())
                .get("id")
                .asText();
    }

    private static JsonNode read(String body) {
        try {
            return JSON.readTree(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private MockMvc as(User user) {
        return MockMvcBuilders.standaloneSetup(teamController, scheduleController, management)
                .setCustomArgumentResolvers(new FixedAccessToken(user.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /** 트랜잭션 경계만 지난다. 되돌리기는 하지 않는다(메모리 저장소다). */
    private static final class NoTransactions extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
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

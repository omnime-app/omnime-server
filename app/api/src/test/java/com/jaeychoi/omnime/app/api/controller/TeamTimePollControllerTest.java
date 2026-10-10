package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.list.ListMyTeamRequests;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ApplyTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CancelTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ChangeTimePollDeadline;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CloseTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.DecideTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListMyTimePollRequests;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ListTeamTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RemindTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.ViewTimePoll;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 시간 투표 API의 HTTP 계약 — 만들기·목록·상세·답하기의 모양, 만든 사람에게만 보이는 칸, 주요 오류 코드, 그리고 확인할 요청의
 * {@code timePolls}. 규칙 자체는 {@code domain:schedule}의 시험이 본다.
 */
class TeamTimePollControllerTest {

    /** 2026-10-06(화) 12:00 서울. */
    private static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");

    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final User LEADER = User.create("모임장", SEOUL);
    private static final User CREATOR = User.create("민지", SEOUL);
    private static final User AMY = User.create("현우", SEOUL);
    private static final User STRANGER = User.create("남", SEOUL);
    private static final User BEN = User.create("서연", SEOUL);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryTimePolls polls = new InMemoryTimePolls();
    private final InMemoryUsers users = InMemoryUsers.with(LEADER, CREATOR, AMY, STRANGER, BEN);
    private final PeoplePhotos photos = new PeoplePhotos(
            users,
            new GetAssetReadUrl(
                    new InMemoryAssetRepository(), new StubAssetStorage(), new InMemoryAssetReadUrlCache()));
    private final SchedulesWithJoined visible =
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records);
    private final FindScheduleConflicts conflicts = new FindScheduleConflicts(
            visible,
            new ListScheduleOccurrences(visible, new InMemoryScheduleOccurrenceOverrides(schedules), 92, records),
            members,
            92,
            CLOCK);

    private final TeamTimePollController controller = new TeamTimePollController(
            new CreateTimePoll(polls, teams, TeamTimePollEvents.NONE, CLOCK),
            new AnswerTimePoll(polls, TeamTimePollEvents.NONE, CLOCK),
            new ApplyTimePoll(polls, teams),
            new ViewTimePoll(polls, members, teams, conflicts),
            new ListTeamTimePolls(polls, members, teams, CLOCK),
            new CloseTimePoll(polls, TeamTimePollEvents.NONE, CLOCK),
            new DecideTimePoll(
                    polls,
                    new CreateTeamSchedule(
                            schedules,
                            teams,
                            records,
                            new InMemoryShareLinks(schedules, members),
                            TeamScheduleEvents.NONE,
                            CLOCK),
                    TeamTimePollEvents.NONE,
                    CLOCK),
            new ChangeTimePollDeadline(polls, CLOCK),
            new RemindTimePoll(polls, TeamTimePollEvents.NONE, CLOCK),
            new CancelTimePoll(polls, TeamTimePollEvents.NONE, CLOCK),
            new ScheduleNotes(ownerId -> 1500),
            photos,
            new GetUserProfile(users),
            CLOCK,
            TestGuards.allowing(),
            TestLenses.none());

    private final TeamScheduleController teamSchedules = new TeamScheduleController(
            null,
            null,
            null,
            new ListMyTeamRequests(
                    new InMemoryTeamScheduleQueries(schedules, members, records), schedules, records, members, teams),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            photos,
            conflicts,
            new GetUserProfile(users),
            new ListMyTimePollRequests(polls, members, teams),
            TestGuards.allowing(),
            TestLenses.none());

    private final java.util.UUID team = teams.team("디자인팀", LEADER.id());

    {
        members.teamRecords = records;
        members.clock = CLOCK;
        teams.join(team, CREATOR.id(), TeamMemberRole.MEMBER);
        teams.join(team, AMY.id(), TeamMemberRole.MEMBER);
        members.nicknames.put(LEADER.id(), "모임장");
        members.nicknames.put(CREATOR.id(), "민지");
        members.nicknames.put(AMY.id(), "현우");
    }

    @Test
    void createsAPollAndShowsTheCreatorWhoIsLeftAndTheCellCounts() throws Exception {
        create(CREATOR, body("\"PLAIN\"", MY_ANSWER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("회식"))
                .andExpect(jsonPath("$.team.name").value("디자인팀"))
                .andExpect(jsonPath("$.unit").value("TIME"))
                .andExpect(jsonPath("$.dateMode").value("DATES"))
                .andExpect(jsonPath("$.days", hasSize(3)))
                .andExpect(jsonPath("$.days[0]").value("2026-10-15"))
                .andExpect(jsonPath("$.windowStart").value("18:00:00"))
                .andExpect(jsonPath("$.durationMinutes").value(120))
                .andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
                .andExpect(jsonPath("$.deadlineAt").value("2026-10-14T21:00:00+09:00"))
                .andExpect(jsonPath("$.reminderMinutesBeforeList[0]").value(60))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.closeReason").value(nullValue()))
                .andExpect(jsonPath("$.creatorName").value("민지"))
                .andExpect(jsonPath("$.creatorBlocked").value(false))
                .andExpect(jsonPath("$.myAnswer").value("AVAILABLE"))
                .andExpect(jsonPath("$.mySlotStarts", hasSize(2)))
                .andExpect(jsonPath("$.mySlotStarts[0]").value("2026-10-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.answeredCount").value(1))
                .andExpect(jsonPath("$.memberCount").value(3))
                .andExpect(jsonPath("$.pending", hasSize(2)))
                .andExpect(jsonPath("$.cellCounts", hasSize(2)))
                .andExpect(jsonPath("$.cellCounts[0].slotStart").value("2026-10-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.cellCounts[0].count").value(1))
                .andExpect(jsonPath("$.cellCounts[0].people[0].name").value("민지"))
                .andExpect(jsonPath("$.myBusy", hasSize(0)));
    }

    @Test
    void showsAMemberTheirOwnAnswerAndBusyTimesButNotTheTally() throws Exception {
        schedules.save(Schedule.create(
                AMY.id(),
                new NewSchedule(
                        "치과",
                        null,
                        OffsetDateTime.parse("2026-10-16T19:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-16T20:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
        String id = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));

        answer(AMY, id, "{\"slotStarts\": [\"2026-10-16T18:00:00+09:00\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myAnswer").value("AVAILABLE"))
                .andExpect(jsonPath("$.mySlotStarts[0]").value("2026-10-16T18:00:00+09:00"))
                .andExpect(jsonPath("$.pending").value(nullValue()))
                .andExpect(jsonPath("$.cellCounts").value(nullValue()))
                .andExpect(jsonPath("$.myBusy", hasSize(1)))
                .andExpect(jsonPath("$.myBusy[0].title").value("치과"))
                .andExpect(jsonPath("$.myBusy[0].startAt").value("2026-10-16T19:00:00+09:00"))
                .andExpect(jsonPath("$.myBusy[0].allDay").value(false));
        as(STRANGER)
                .perform(get("/v1/time-polls/{pollId}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_FOUND"));
    }

    @Test
    void listsThePollsAndCountsThemAmongMyRequests() throws Exception {
        String id = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));

        as(AMY).perform(get("/v1/teams/{teamId}/time-polls", team))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].firstDay").value("2026-10-15"))
                .andExpect(jsonPath("$.items[0].lastDay").value("2026-10-17"))
                .andExpect(jsonPath("$.items[0].myAnswer").value("PENDING"))
                .andExpect(jsonPath("$.items[0].answeredCount").value(1))
                .andExpect(jsonPath("$.items[0].memberCount").value(3))
                .andExpect(jsonPath("$.items[0].creatorName").value("민지"))
                .andExpect(jsonPath("$.items[0].creatorBlocked").value(false));
        as(AMY).perform(get("/v1/me/team-requests"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.timePolls[0].pollId").value(id))
                .andExpect(jsonPath("$.timePolls[0].team.name").value("디자인팀"))
                .andExpect(jsonPath("$.timePolls[0].deadlineAt").value("2026-10-14T21:00:00+09:00"))
                .andExpect(jsonPath("$.timePolls[0].creatorName").value("민지"));
        as(CREATOR)
                .perform(get("/v1/me/team-requests"))
                .andExpect(jsonPath("$.count").value(0));
        as(STRANGER)
                .perform(get("/v1/teams/{teamId}/time-polls", team))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));
    }

    @Test
    void closesWithTheLastAnswerAndThenRefusesAnswers() throws Exception {
        String id = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));
        answer(AMY, id, "{\"none\": true}").andExpect(jsonPath("$.status").value("OPEN"));

        answer(LEADER, id, "{\"slotStarts\": [\"2026-10-17T21:30:00+09:00\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closeReason").value("ALL_ANSWERED"));

        answer(AMY, id, "{\"none\": true}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CLOSED"));
    }

    @Test
    void refusesBadRequestsWithTheirCodes() throws Exception {
        create(CREATOR, body("\"TODO\"", MY_ANSWER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CATEGORY"));
        create(CREATOR, body("\"PLAIN\"", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CREATOR_ANSWER_REQUIRED"));
        create(CREATOR, body("\"PLAIN\"", "{\"slotStarts\": [\"2026-10-15T22:00:00+09:00\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CELL_OUTSIDE"));
        create(CREATOR, body("\"PLAIN\"", MY_ANSWER).replace("\"durationMinutes\": 120", "\"durationMinutes\": 300"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_INVALID_WINDOW"));
        create(
                        CREATOR,
                        body("\"PLAIN\"", MY_ANSWER)
                                .replace(
                                        "\"dateMode\": \"DATES\"",
                                        "\"dateMode\": \"RANGE\", "
                                                + "\"rangeStart\": \"2026-10-15\", \"rangeEnd\": \"2026-11-30\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_RANGE_TOO_LONG"));
        create(
                        CREATOR,
                        body("\"PLAIN\"", MY_ANSWER)
                                .replace("\"timezone\"", "\"deadlineAt\": \"2026-10-01T00:00:00Z\", \"timezone\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_DEADLINE_INVALID"));
        create(STRANGER, body("\"PLAIN\"", MY_ANSWER))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TEAM_NOT_FOUND"));

        String id = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));
        answer(AMY, id, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_ANSWER_INVALID"));
        answer(STRANGER, id, "{\"none\": true}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_FOUND"));

        teams.changeStatus(team, TeamLifecycle.ARCHIVED);
        create(CREATOR, body("\"PLAIN\"", MY_ANSWER))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("TEAM_ENDED"));
    }

    @Test
    void closesNowAndRecommendsTimesToTheCreator() throws Exception {
        String id = idOf(create(CREATOR, body("\"PLAIN\"", FOUR_SLOTS)));
        answer(AMY, id, "{\"slotStarts\": [\"2026-10-15T18:00:00+09:00\", \"2026-10-15T18:30:00+09:00\"]}");

        as(CREATOR)
                .perform(post("/v1/time-polls/{pollId}/close", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closeReason").value("EARLY"))
                .andExpect(jsonPath("$.recommendations", hasSize(1)))
                .andExpect(jsonPath("$.recommendations[0].startAt").value("2026-10-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.recommendations[0].endAt").value("2026-10-15T20:00:00+09:00"))
                .andExpect(jsonPath("$.recommendations[0].firstDay").value(nullValue()))
                .andExpect(jsonPath("$.recommendations[0].availableCount").value(1))
                .andExpect(jsonPath("$.recommendations[0].available[0].name").value("민지"))
                .andExpect(jsonPath("$.recommendations[0].partial[0].name").value("현우"));
        as(AMY).perform(get("/v1/time-polls/{pollId}", id))
                .andExpect(jsonPath("$.recommendations").value(nullValue()))
                .andExpect(jsonPath("$.remindedAt").value(nullValue()));
        as(AMY).perform(post("/v1/time-polls/{pollId}/close", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_OWNER"));
        as(CREATOR)
                .perform(post("/v1/time-polls/{pollId}/close", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CLOSED"));
    }

    @Test
    void decidesAndPutsTheScheduleOnTheDetail() throws Exception {
        String id = idOf(create(CREATOR, body("\"PLAIN\"", FOUR_SLOTS)));
        decide(CREATOR, id, "{\"startAt\": \"2026-10-15T18:00:00+09:00\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_CLOSED"));
        as(CREATOR).perform(post("/v1/time-polls/{pollId}/close", id));

        decide(CREATOR, id, "{\"startAt\": \"2026-10-15T21:00:00+09:00\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_DECISION_OUTSIDE"));
        decide(AMY, id, "{\"startAt\": \"2026-10-15T18:00:00+09:00\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_OWNER"));
        decide(CREATOR, id, "{\"startAt\": \"2026-10-15T18:00:00+09:00\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECIDED"))
                .andExpect(jsonPath("$.scheduleId").isNotEmpty())
                .andExpect(jsonPath("$.decidedAt").value("2026-10-06T12:00:00+09:00"))
                .andExpect(jsonPath("$.recommendations").value(nullValue()));
        decide(CREATOR, id, "{\"startAt\": \"2026-10-15T18:00:00+09:00\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_ALREADY_DECIDED"));
        as(AMY).perform(get("/v1/teams/{teamId}/time-polls", team)).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void movesTheDeadlineRemindsOnceADayAndCancels() throws Exception {
        String id = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));

        as(CREATOR)
                .perform(patch("/v1/time-polls/{pollId}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\": \"2026-10-15T12:00:00+09:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deadlineAt").value("2026-10-15T12:00:00+09:00"));
        as(CREATOR)
                .perform(patch("/v1/time-polls/{pollId}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deadlineAt\": \"2026-10-16T12:00:00+09:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIME_POLL_DEADLINE_INVALID"));

        as(CREATOR)
                .perform(post("/v1/time-polls/{pollId}/remind", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remindedAt").value("2026-10-06T12:00:00+09:00"))
                .andExpect(jsonPath("$.remindableAt").value("2026-10-07T12:00:00+09:00"));
        as(CREATOR)
                .perform(post("/v1/time-polls/{pollId}/remind", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_REMIND_TOO_SOON"))
                .andExpect(jsonPath("$.details[0].nextRemindAt").value("2026-10-07T03:00:00Z"));

        as(AMY).perform(delete("/v1/time-polls/{pollId}", id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_OWNER"));
        as(CREATOR).perform(delete("/v1/time-polls/{pollId}", id)).andExpect(status().isNoContent());
        as(AMY).perform(get("/v1/teams/{teamId}/time-polls", team))
                .andExpect(jsonPath("$.items[0].status").value("CANCELED"));
        as(CREATOR)
                .perform(delete("/v1/time-polls/{pollId}", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CLOSED"));
    }

    @Test
    void letsAMemberApplyToASelectedPollWithoutApproval() throws Exception {
        teams.join(team, BEN.id(), TeamMemberRole.MEMBER);
        String selected = idOf(create(
                CREATOR,
                body("\"PLAIN\"", MY_ANSWER)
                        .replace(
                                "\"audience\": \"ALL\"",
                                "\"audience\": \"SELECTED\", \"targetUserIds\": [\"%s\"]".formatted(AMY.id()))));
        String toAll = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));

        as(BEN).perform(get("/v1/teams/{teamId}/time-polls", team))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[?(@.id == '%s')].canApply".formatted(selected))
                        .value(true))
                .andExpect(jsonPath("$.items[?(@.id == '%s')].myAnswer".formatted(selected))
                        .value(contains(nullValue())))
                .andExpect(jsonPath("$.items[?(@.id == '%s')].canApply".formatted(toAll))
                        .value(false));
        as(BEN).perform(get("/v1/time-polls/{pollId}", selected))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_FOUND"));

        as(BEN).perform(post("/v1/time-polls/{pollId}/apply", selected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myAnswer").value("PENDING"))
                .andExpect(jsonPath("$.memberCount").value(3));
        as(BEN).perform(post("/v1/time-polls/{pollId}/apply", selected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(3));
        as(BEN).perform(get("/v1/teams/{teamId}/time-polls", team))
                .andExpect(jsonPath("$.items[?(@.id == '%s')].myAnswer".formatted(selected))
                        .value("PENDING"))
                .andExpect(jsonPath("$.items[?(@.id == '%s')].canApply".formatted(selected))
                        .value(false));

        as(AMY).perform(post("/v1/time-polls/{pollId}/apply", toAll)).andExpect(status().isOk());
        as(STRANGER)
                .perform(post("/v1/time-polls/{pollId}/apply", selected))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TIME_POLL_NOT_FOUND"));
        String closedOff = idOf(create(
                CREATOR,
                body("\"PLAIN\"", MY_ANSWER)
                        .replace(
                                "\"audience\": \"ALL\"",
                                "\"audience\": \"SELECTED\", \"applyOpen\": false, \"targetUserIds\": [\"%s\"]"
                                        .formatted(AMY.id()))));
        as(BEN).perform(post("/v1/time-polls/{pollId}/apply", closedOff))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_APPLY_NOT_ALLOWED"));
        as(CREATOR).perform(post("/v1/time-polls/{pollId}/close", selected));
        teams.join(team, STRANGER.id(), TeamMemberRole.MEMBER);
        as(STRANGER)
                .perform(post("/v1/time-polls/{pollId}/apply", selected))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_CLOSED"));
    }

    @Test
    void asksAgainWithOtherDatesAndClosesTheOldPollQuietly() throws Exception {
        String old = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));
        as(CREATOR).perform(post("/v1/time-polls/{pollId}/close", old));

        String fresh = idOf(create(
                        CREATOR,
                        body("\"PLAIN\"", MY_ANSWER)
                                .replace("\"timezone\"", "\"replacesPollId\": \"%s\", \"timezone\"".formatted(old)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN")));

        as(AMY).perform(get("/v1/time-polls/{pollId}", old))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.closeReason").value("REPLACED"));
        for (User viewer : List.of(AMY, CREATOR)) {
            as(viewer)
                    .perform(get("/v1/teams/{teamId}/time-polls", team))
                    .andExpect(jsonPath("$.items", hasSize(1)))
                    .andExpect(jsonPath("$.items[0].id").value(fresh));
        }

        String body = body("\"PLAIN\"", MY_ANSWER)
                .replace("\"timezone\"", "\"replacesPollId\": \"%s\", \"timezone\"".formatted(old));
        create(CREATOR, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_REPLACE_INVALID"));
        create(AMY, body.replace(old, fresh))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TIME_POLL_REPLACE_INVALID"));
    }

    @Test
    void showsOnlyTheCreatorWhomTheyChose() throws Exception {
        teams.join(team, BEN.id(), TeamMemberRole.MEMBER);
        members.nicknames.put(BEN.id(), "서연");
        String selected = idOf(create(
                CREATOR,
                body("\"PLAIN\"", MY_ANSWER)
                        .replace(
                                "\"audience\": \"ALL\"",
                                "\"audience\": \"SELECTED\", \"targetUserIds\": [\"%s\"]".formatted(AMY.id()))));
        as(BEN).perform(post("/v1/time-polls/{pollId}/apply", selected)).andExpect(status().isOk());

        as(CREATOR)
                .perform(get("/v1/time-polls/{pollId}", selected))
                .andExpect(jsonPath("$.targets", hasSize(1)))
                .andExpect(jsonPath("$.targets[0].userId").value(AMY.id().toString()))
                .andExpect(jsonPath("$.targets[0].name").value("현우"))
                .andExpect(jsonPath("$.targets[0].photoUrl").value(nullValue()));
        as(AMY).perform(get("/v1/time-polls/{pollId}", selected))
                .andExpect(jsonPath("$.targets").value(nullValue()));

        String toAll = idOf(create(CREATOR, body("\"PLAIN\"", MY_ANSWER)));
        as(CREATOR).perform(get("/v1/time-polls/{pollId}", toAll)).andExpect(jsonPath("$.targets", hasSize(0)));
    }

    private ResultActions decide(User user, String id, String json) throws Exception {
        return as(user).perform(post("/v1/time-polls/{pollId}/decide", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static final String FOUR_SLOTS =
            "{\"slotStarts\": [\"2026-10-15T18:00:00+09:00\", \"2026-10-15T18:30:00+09:00\","
                    + " \"2026-10-15T19:00:00+09:00\", \"2026-10-15T19:30:00+09:00\"]}";

    private static final String MY_ANSWER =
            "{\"slotStarts\": [\"2026-10-15T18:00:00+09:00\", \"2026-10-15T18:30:00+09:00\"]}";

    private static String body(String categoryType, String myAnswer) {
        return """
                {"title": "회식", "categoryType": %s, "audience": "ALL", "unit": "TIME", "dateMode": "DATES",
                 "dates": ["2026-10-15", "2026-10-16", "2026-10-17"], "windowStart": "18:00", "windowEnd": "22:00",
                 "durationMinutes": 120, "timezone": "Asia/Seoul", "location": "강남역",
                 "reminderMinutesBeforeList": [60], "myAnswer": %s}
                """
                .formatted(categoryType, myAnswer);
    }

    private ResultActions create(User user, String json) throws Exception {
        return as(user).perform(post("/v1/teams/{teamId}/time-polls", team)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions answer(User user, String id, String json) throws Exception {
        return as(user).perform(put("/v1/time-polls/{pollId}/answer", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String idOf(ResultActions created) throws Exception {
        return new ObjectMapper()
                .readTree(created.andReturn().getResponse().getContentAsString())
                .get("id")
                .asText();
    }

    private MockMvc as(User user) {
        return MockMvcBuilders.standaloneSetup(controller, teamSchedules)
                .setCustomArgumentResolvers(new FixedAccessToken(user.id(), NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}

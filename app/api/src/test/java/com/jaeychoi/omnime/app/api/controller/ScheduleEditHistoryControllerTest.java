package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.moderation.block.InMemoryUserBlocks;
import com.jaeychoi.omnime.domain.moderation.block.UserBlock;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.history.InMemoryScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.ListScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 수정 기록의 HTTP 계약 — 줄의 모양(고친 사람·시각·바뀐 칸의 앞뒤), 메모 글이 실리지 않는 것, 고친 사람 이름의 차단 가림, 볼 수 없는 일정의
 * 404. 누가 읽는지와 무엇이 남는지는 도메인 시험({@code ListScheduleEditHistoryTest}·{@code ScheduleEditHistoryTest})이 본다.
 */
class ScheduleEditHistoryControllerTest {

    private static final Instant NOW = Instant.parse("2026-10-09T03:00:00Z");
    private static final User OWNER = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final User EDITOR = User.create("민수", ZoneId.of("Asia/Seoul"));
    private static final User VIEWER = User.create("수진", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final RecordScheduleEdit edits = new RecordScheduleEdit(
            history,
            schedules,
            new InMemoryScheduleSteps(),
            new InMemoryCourseStops(),
            members,
            new InMemoryTeamScheduleRecords(),
            CLOCK);
    private final UpdateSharedSchedule update = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            members,
            CLOCK,
            TeamScheduleChanges.none(),
            edits);
    private final InMemoryAssetRepository photoAssets = new InMemoryAssetRepository();
    private final PeoplePhotos photos = new PeoplePhotos(
            InMemoryUsers.with(EDITOR.withProfilePhoto(photoOf(photoAssets, EDITOR.id()))),
            new GetAssetReadUrl(photoAssets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()));
    private final InMemoryUserBlocks blocks = new InMemoryUserBlocks();
    private final ScheduleEditHistoryController controller = new ScheduleEditHistoryController(
            new ListScheduleEditHistory(access, members, history), members, photos, TestLenses.over(blocks));

    private final Schedule meeting = new CreateSchedule(
                    schedules, InMemoryScheduleCategoryOwnership.allowingAll(), ItineraryCategories.NONE, edits)
            .create(OWNER.id(), meeting());

    {
        members.join(meeting.id(), EDITOR.id(), ScheduleRole.EDITOR);
        members.join(meeting.id(), VIEWER.id(), ScheduleRole.VIEWER);
        members.nicknames.put(OWNER.id(), "재용");
        members.nicknames.put(EDITOR.id(), "민수");
        update.update(EDITOR.id(), meeting.id(), edit("회의 4시로", "비밀번호는 1234"));
    }

    @Test
    void listsWhoChangedWhatNewestFirstWithoutTheNotesText() throws Exception {
        as(VIEWER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].kind").value("EDITED"))
                .andExpect(jsonPath("$.content[0].at").value("2026-10-09T03:00:00Z"))
                .andExpect(
                        jsonPath("$.content[0].editor.userId").value(EDITOR.id().toString()))
                .andExpect(jsonPath("$.content[0].editor.name").value("민수"))
                .andExpect(jsonPath("$.content[0].editor.photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.content[0].editor.isMe").value(false))
                .andExpect(jsonPath("$.content[0].editor.blocked").value(false))
                .andExpect(jsonPath("$.content[0].changes[0].field").value("TITLE"))
                .andExpect(jsonPath("$.content[0].changes[0].before.title").value("주간 회의"))
                .andExpect(jsonPath("$.content[0].changes[0].after.title").value("회의 4시로"))
                .andExpect(jsonPath("$.content[0].changes[1].field").value("NOTES"))
                .andExpect(jsonPath("$.content[0].changes[1].before").value(nullValue()))
                .andExpect(jsonPath("$.content[0].changes[1].after").value(nullValue()))
                .andExpect(jsonPath("$.content[1].kind").value("CREATED"))
                .andExpect(jsonPath("$.content[1].editor.name").value("재용"))
                .andExpect(jsonPath("$.content[1].changes.length()").value(0));
        as(EDITOR)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(jsonPath("$.content[0].editor.isMe").value(true));
    }

    /** 고친 사람의 이름도 다른 사람 줄처럼 가린다 — 내가 차단한 사람은 blocked, 나를 차단한 사람은 이름·사진만 빈다. */
    @Test
    void hidesTheEditorsNameAcrossABlock() throws Exception {
        blocks.add(new UserBlock(VIEWER.id(), EDITOR.id(), NOW));

        as(VIEWER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(jsonPath("$.content[0].editor.name").value(nullValue()))
                .andExpect(jsonPath("$.content[0].editor.photoUrl").value(nullValue()))
                .andExpect(jsonPath("$.content[0].editor.blocked").value(true));
        as(EDITOR)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(jsonPath("$.content[0].editor.name").value("민수"));

        blocks.remove(VIEWER.id(), EDITOR.id());
        blocks.add(new UserBlock(EDITOR.id(), VIEWER.id(), NOW));

        as(VIEWER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(jsonPath("$.content[0].editor.name").value(nullValue()))
                .andExpect(jsonPath("$.content[0].editor.photoUrl").value(nullValue()))
                .andExpect(jsonPath("$.content[0].editor.blocked").value(false));
    }

    @Test
    void pagesWithACursor() throws Exception {
        update.update(EDITOR.id(), meeting.id(), edit("회의 5시로", null));

        String body = as(OWNER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()).param("limit", "2"))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String cursor = new ObjectMapper().readTree(body).get("nextCursor").asText();

        as(OWNER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id())
                        .param("limit", "2")
                        .param("cursor", cursor))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].kind").value("CREATED"))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void hidesTheHistoryFromSomeoneOutsideTheSchedule() throws Exception {
        User stranger = User.create("남", ZoneId.of("Asia/Seoul"));

        as(stranger)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()))
                .andExpect(status().isNotFound());
        as(OWNER)
                .perform(get("/v1/schedules/{id}/edit-history", meeting.id()).param("cursor", "not-a-cursor"))
                .andExpect(status().isBadRequest());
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

    private static ScheduleUpdate edit(String title, String description) {
        return new ScheduleUpdate(
                title,
                description,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false);
    }

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-10-12T15:00:00+09:00");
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

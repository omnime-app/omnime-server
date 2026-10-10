package com.jaeychoi.omnime.app.api.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.GetAssetReadUrl;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetReadUrlCache;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.asset.StubAssetStorage;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.EditShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.PreviewShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.RevokeShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowances;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

/**
 * 초대 링크의 HTTP 계약 — 만든 링크의 주소, 한도의 402 코드, 미리보기에 메모가 없는 것, 끝나거나 꺼진 링크의 410 코드, 다 찬 자리의
 * 409, 소유자와 멤버가 보는 공유 화면. 규칙 자체는 {@code ShareLinkTest}가 본다.
 */
class ShareLinkControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final User OWNER = User.create("재용", ZoneId.of("Asia/Seoul"));
    private static final User FRIEND = User.create("민수", ZoneId.of("Asia/Seoul"));
    private static final User LATE = User.create("수진", ZoneId.of("Asia/Seoul"));
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private SharingAllowance allowance = new SharingAllowance(10, 1, List.of(Duration.ofHours(1)), 1);
    private final SharingAllowances allowances = ownerId -> allowance;

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();
    private final InMemoryUsers users = new InMemoryUsers();
    private final PeoplePhotos photos = new PeoplePhotos(
            users, new GetAssetReadUrl(assets, new StubAssetStorage(), new InMemoryAssetReadUrlCache()));

    private final ShareLinkController controller = new ShareLinkController(
            new CreateShareLink(access, links, allowances, CLOCK),
            new EditShareLink(access, links, allowances, CLOCK),
            new RevokeShareLink(access, links, CLOCK),
            new GetScheduleSharing(access, members, links, allowances, CLOCK),
            new PreviewShareLink(links, schedules, members, allowances, CLOCK),
            new AcceptShareLink(links, allowances, CLOCK),
            new SharingProperties("https://omnime.p-e.kr/s/", Duration.ofDays(7)),
            photos,
            TestGuards.allowing(),
            TestLenses.none());

    private final Schedule meeting = schedules.save(Schedule.create(OWNER.id(), meeting()));

    {
        members.nicknames.put(OWNER.id(), "재용");
        members.nicknames.put(FRIEND.id(), "민수");
    }

    @Test
    void createsALinkWithItsAddressAndRefusesASecondWithTheLinkLimitCode() throws Exception {
        createLink(OWNER, "{\"role\": \"EDITOR\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url", startsWith("https://omnime.p-e.kr/s/")))
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.expiresAt").value("2026-09-26T04:00:00Z"));

        createLink(OWNER, "{\"role\": \"VIEWER\"}")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_LIMIT"));
    }

    @Test
    void refusesADurationAndARoleThatCannotBeHandedOut() throws Exception {
        createLink(OWNER, "{\"role\": \"EDITOR\", \"duration\": \"P7D\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_DURATION_NOT_ALLOWED"));
        createLink(OWNER, "{\"role\": \"OWNER\"}").andExpect(status().isBadRequest());
        createLink(FRIEND, "{\"role\": \"EDITOR\"}").andExpect(status().isNotFound());
    }

    /** 미리보기는 메모를 싣지 않고 있는지만 알린다. 참여하면 자리가 차고, 다음 사람은 409다. */
    @Test
    void previewsWithoutTheNotesThenJoinsUntilTheSeatsRunOut() throws Exception {
        String token = token();

        as(FRIEND)
                .perform(post("/v1/share-links/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("주간 회의"))
                .andExpect(jsonPath("$.hasNotes").value(true))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.sharedBy.name").value("재용"))
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.alreadyMember").value(false))
                .andExpect(jsonPath("$.seats.used").value(0))
                .andExpect(jsonPath("$.seats.limit").value(1));
        as(FRIEND)
                .perform(post("/v1/share-links/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduleId").value(meeting.id().toString()))
                .andExpect(jsonPath("$.joined").value(true))
                .andExpect(jsonPath("$.role").value("EDITOR"));
        as(LATE).perform(post("/v1/share-links/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHARE_SEATS_FULL"));
    }

    @Test
    void answersARevokedLinkWithGoneAndAnUnknownOneWithNotFound() throws Exception {
        String token = token();
        String linkId =
                links.liveLinksOf(meeting.id(), NOW).getFirst().link().id().toString();

        as(OWNER)
                .perform(delete("/v1/schedules/{id}/share-links/{linkId}", meeting.id(), linkId))
                .andExpect(status().isNoContent());

        as(FRIEND)
                .perform(post("/v1/share-links/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_REVOKED"));
        as(FRIEND)
                .perform(post("/v1/share-links/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("모르는토큰")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_NOT_FOUND"));
    }

    /** 함께하는 사람 줄과 미리보기의 공유한 사람에 프로필 사진이 실린다. 탈퇴한 사람은 유예 중이어도 비어 있다. */
    @Test
    void showsProfilePhotosOfThePeopleAndNoneForTheWithdrawn() throws Exception {
        users.save(OWNER.withProfilePhoto(photo(OWNER.id())));
        users.save(FRIEND.withProfilePhoto(photo(FRIEND.id())));
        users.save(LATE);
        members.join(meeting.id(), FRIEND.id(), ScheduleRole.VIEWER);
        String token = token();
        users.softDeleteById(FRIEND.id(), NOW);

        as(OWNER)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(jsonPath("$.people[0].photoUrl", startsWith("https://")))
                .andExpect(jsonPath("$.people[0].photoUrlExpiresAt").doesNotExist())
                .andExpect(jsonPath("$.people[1].name").value("민수"))
                .andExpect(jsonPath("$.people[1].photoUrl").doesNotExist());
        as(LATE).perform(post("/v1/share-links/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(jsonPath("$.sharedBy.name").value("재용"))
                .andExpect(jsonPath("$.sharedBy.photoUrl", startsWith("https://")));
    }

    private UUID photo(UUID ownerId) {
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

    /** 소유자는 링크와 한도까지, 함께하는 사람은 사람만 본다. */
    @Test
    void showsTheOwnerLinksAndLimitsAndTheMemberOnlyThePeople() throws Exception {
        members.join(meeting.id(), FRIEND.id(), ScheduleRole.VIEWER);
        token();

        as(OWNER)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("OWNER"))
                .andExpect(jsonPath("$.people[0].name").value("재용"))
                .andExpect(jsonPath("$.people[0].me").value(true))
                .andExpect(jsonPath("$.people[1].name").value("민수"))
                .andExpect(jsonPath("$.people[1].role").value("VIEWER"))
                .andExpect(jsonPath("$.links[0].url", startsWith("https://omnime.p-e.kr/s/")))
                .andExpect(jsonPath("$.limits.membersPerSchedule").value(1))
                .andExpect(jsonPath("$.limits.shareDurations[0]").value("PT1H"))
                .andExpect(jsonPath("$.limits.sharedSchedules").value(10));
        as(FRIEND)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("VIEWER"))
                .andExpect(jsonPath("$.people.length()").value(2))
                .andExpect(jsonPath("$.links").value(nullValue()))
                .andExpect(jsonPath("$.limits").value(nullValue()));
    }

    /** 무료는 체크만 가능·가림·무기한을 칸째 받지 못하고, 한도에도 그 옵션이 없다고 실린다. */
    @Test
    void refusesOptionsTheOwnersPlanDoesNotAllowWithTheOptionLimitCode() throws Exception {
        createLink(OWNER, "{\"role\": \"CHECKER\"}")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SHARE_OPTION_LIMIT"));
        createLink(OWNER, "{\"untilRevoked\": true}")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SHARE_OPTION_LIMIT"));
        createLink(OWNER, "{\"hiddenFields\": [\"MEMO\"]}")
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("SHARE_OPTION_LIMIT"));
        createLink(OWNER, "{\"seats\": 2}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_SEATS_OUT_OF_RANGE"));

        as(OWNER)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limits.shareRoles.length()").value(2))
                .andExpect(jsonPath("$.limits.shareRoles[0]").value("VIEWER"))
                .andExpect(jsonPath("$.limits.shareRoles[1]").value("EDITOR"))
                .andExpect(jsonPath("$.limits.hideFields").value(false))
                .andExpect(jsonPath("$.limits.untilRevoked").value(false));
    }

    /**
     * 구독의 새 링크 — 보낸 곳의 이름·인원·가릴 칸·체크만 가능·끄기 전까지. 미리보기는 가린 칸을 싣지 않고 자리는 링크 인원으로
     * 센다. 소유자는 사람 줄에서 어느 링크로 들어왔는지 보고, 함께하는 사람은 보지 못한다.
     */
    @Test
    void createsALinkWithEveryOptionAndPreviewsItWithoutTheHiddenFields() throws Exception {
        allowance = new SharingAllowance(
                10,
                3,
                List.of(Duration.ofHours(1)),
                5,
                List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR, ScheduleRole.CHECKER),
                true,
                true);
        String response = createLink(
                        OWNER,
                        "{\"role\": \"CHECKER\", \"untilRevoked\": true, \"seats\": 1, \"label\": \"  하객 단톡 \","
                                + " \"hiddenFields\": [\"STEPS\", \"MEMO\", \"LOCATION\"]}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CHECKER"))
                .andExpect(jsonPath("$.expiresAt").value(nullValue()))
                .andExpect(jsonPath("$.seats").value(1))
                .andExpect(jsonPath("$.joined").value(0))
                .andExpect(jsonPath("$.label").value("하객 단톡"))
                .andExpect(jsonPath("$.hiddenFields[0]").value("MEMO"))
                .andExpect(jsonPath("$.hiddenFields[1]").value("LOCATION"))
                .andExpect(jsonPath("$.hiddenFields[2]").value("STEPS"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String url = new ObjectMapper().readTree(response).get("url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        createLink(OWNER, "{\"untilRevoked\": true, \"duration\": \"PT1H\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_DURATION_WITH_UNTIL_REVOKED"));
        createLink(OWNER, "{\"label\": \"" + "가".repeat(31) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SHARE_LINK_LABEL_TOO_LONG"));

        as(FRIEND)
                .perform(post("/v1/share-links/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.location").value(nullValue()))
                .andExpect(jsonPath("$.hasNotes").value(false))
                .andExpect(jsonPath("$.expiresAt").value(nullValue()))
                .andExpect(jsonPath("$.seats.used").value(0))
                .andExpect(jsonPath("$.seats.limit").value(1))
                .andExpect(jsonPath("$.seats.left").value(1));
        as(FRIEND)
                .perform(post("/v1/share-links/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CHECKER"));
        as(LATE).perform(post("/v1/share-links/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(jsonPath("$.seats.used").value(1))
                .andExpect(jsonPath("$.seats.limit").value(1))
                .andExpect(jsonPath("$.seats.left").value(0));
        as(LATE).perform(post("/v1/share-links/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHARE_SEATS_FULL"));

        as(OWNER)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(jsonPath("$.people[1].role").value("CHECKER"))
                .andExpect(jsonPath("$.people[1].joinedViaLabel").value("하객 단톡"))
                .andExpect(jsonPath("$.links[0].joined").value(1))
                .andExpect(jsonPath("$.limits.shareRoles[2]").value("CHECKER"))
                .andExpect(jsonPath("$.limits.hideFields").value(true))
                .andExpect(jsonPath("$.limits.untilRevoked").value(true));
        as(FRIEND)
                .perform(get("/v1/schedules/{id}/sharing", meeting.id()))
                .andExpect(jsonPath("$.people[1].joinedViaLabel").value(nullValue()));
    }

    /** 링크 고치기는 보낸 칸만 바꾼다 — 이름을 비우면 지우고, 비운 칸(권한)은 그대로다. 주소는 그대로다. */
    @Test
    void editsOnlyTheFieldsSentAndKeepsTheAddress() throws Exception {
        allowance = new SharingAllowance(
                10,
                3,
                List.of(Duration.ofHours(1)),
                5,
                List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR, ScheduleRole.CHECKER),
                true,
                true);
        createLink(OWNER, "{\"role\": \"EDITOR\", \"label\": \"팀 채널\"}").andExpect(status().isCreated());
        String linkId =
                links.liveLinksOf(meeting.id(), NOW).getFirst().link().id().toString();

        as(OWNER)
                .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                                "/v1/schedules/{id}/share-links/{linkId}", meeting.id(), linkId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\": \"\", \"hiddenFields\": [\"MEMO\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.label").value(nullValue()))
                .andExpect(jsonPath("$.hiddenFields[0]").value("MEMO"));
    }

    private String token() throws Exception {
        String response = createLink(OWNER, "{\"role\": \"EDITOR\"}")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String url = new ObjectMapper().readTree(response).get("url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private ResultActions createLink(User user, String json) throws Exception {
        return as(user).perform(post("/v1/schedules/{id}/share-links", meeting.id())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private static String body(String token) {
        return "{\"token\": \"" + token + "\"}";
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

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                "주간 회의", "안건 정리", startAt, startAt.plusHours(1), false, "Asia/Seoul", "강남역", null, List.of());
    }
}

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

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.AcceptShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ChangeShareLinkRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.GetScheduleSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.PreviewShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.RevokeShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowances;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.User;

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
    private final SharingAllowances allowances =
            ownerId -> new SharingAllowance(10, 1, List.of(Duration.ofHours(1)), 1);

    private final ShareLinkController controller = new ShareLinkController(
            new CreateShareLink(access, links, allowances, CLOCK),
            new ChangeShareLinkRole(access, links, CLOCK),
            new RevokeShareLink(access, links, CLOCK),
            new GetScheduleSharing(access, members, links, allowances, CLOCK),
            new PreviewShareLink(links, schedules, members, allowances, CLOCK),
            new AcceptShareLink(links, allowances, CLOCK),
            new SharingProperties("https://omnime.p-e.kr/s/", Duration.ofDays(7)));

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

    /** 공유 버튼은 여러 번 눌러도 같은 링크다. 권한을 바꿔도 주소는 그대로다. */
    @Test
    void sharesTheSameLinkOnEveryTapAndChangesItsRoleInPlace() throws Exception {
        String first = shareUrl();
        String again = shareUrl();
        String linkId =
                links.liveLinksOf(meeting.id(), NOW).getFirst().link().id().toString();

        as(OWNER)
                .perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                                "/v1/schedules/{id}/share-links/{linkId}", meeting.id(), linkId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\": \"EDITOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.url").value(first));

        org.assertj.core.api.Assertions.assertThat(again).isEqualTo(first);
    }

    private String shareUrl() throws Exception {
        String response = as(OWNER)
                .perform(post("/v1/schedules/{id}/share", meeting.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VIEWER"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return new ObjectMapper().readTree(response).get("url").asText();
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
                "주간 회의", "안건 정리", startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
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
import org.springframework.transaction.support.TransactionOperations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.SubmitInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.RecordingInterpretationJobQueue;
import com.jaeychoi.omnime.domain.memo.InMemoryMemoRepository;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.TakeMemos;

/**
 * 해석 접수의 HTTP 계약 중 메모를 함께 보내는 부분. 409·402의 {@code code}로 앱이 할 일을 가르므로 코드가 계약이다.
 * 한도: 한 번에 20자, 이번 달 해석 {@code monthlyLimit}번.
 */
class InterpretationControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final Instant WRITTEN = Instant.parse("2026-09-20T04:05:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    private final InMemoryMemoRepository memos = new InMemoryMemoRepository();
    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private SubmitInterpretation.MentionAccess mentionAccess = SubmitInterpretation.MentionAccess.ANY;
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    @Test
    void acceptsARequestMadeOfMemosAndTakesThemOutOfThePad() throws Exception {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", WRITTEN));

        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memoIds\":[\"" + dinner.id() + "\",\"" + dinner.id() + "\"]}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(memos.countByUserId(USER_ID)).isZero();
        assertThat(queue.enqueued()).hasSize(1);
    }

    @Test
    void refusesAMemoThatIsNoLongerInThePadWith409() throws Exception {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", WRITTEN));

        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"3시에\",\"memoIds\":[\"" + dinner.id() + "\",\"" + UUID.randomUUID()
                                + "\"]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMO_ALREADY_SENT"));

        assertThat(memos.countByUserId(USER_ID)).isEqualTo(1);
        assertThat(queue.enqueued()).isEmpty();
    }

    @Test
    void refusesTextAndMemosOverThePlanLengthWith402() throws Exception {
        Memo dinner = memos.put(Memo.write(USER_ID, "가".repeat(15), WRITTEN));

        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"" + "나".repeat(6) + "\",\"memoIds\":[\"" + dinner.id() + "\"]}"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("INTERPRETATION_TEXT_LIMIT"))
                .andExpect(jsonPath("$.message").value("한 번에 20자까지 보낼 수 있어요."));

        assertThat(memos.countByUserId(USER_ID)).isEqualTo(1);
    }

    /** 옛 앱처럼 메모 칸 없이 보내도 그대로다. 텍스트·사진·메모가 모두 비면 400이다. */
    @Test
    void keepsTheOldShapeAndRefusesAnEmptyRequest() throws Exception {
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"내일 3시 치과\"}"))
                .andExpect(status().isAccepted());
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memoIds\":[]}"))
                .andExpect(status().isBadRequest());
    }

    /** 앞의 말을 읽는 동안 보낸 말은 202 WAITING이고, 이어 보낸 말은 같은 묶음(jobId)에 모인다. */
    @Test
    void answersWaitingWithTheBundleForMessagesSentWhileThePreviousIsRead() throws Exception {
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"내일 3시 회의\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));

        String bundle = as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"장소는 강남\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String jobId = bundle.replaceAll(".*\"jobId\":\"([^\"]+)\".*", "$1");

        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"민지도 와\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.jobId").value(jobId));
        assertThat(queue.enqueued()).hasSize(1);
    }

    /** 볼 수 없는 일정을 고른 말은 받지 않는다 — 없는 것과 같은 404이고, 요청도 대기열도 남지 않는다. */
    @Test
    void refusesAMentionOfASchedulePeopleCannotSee() throws Exception {
        UUID someoneElses = UUID.randomUUID();
        mentionAccess = (userId, mentions) -> {
            throw new com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException(someoneElses);
        };

        as(10).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"#회의 4시로\",\"mentions\":[{\"kind\":\"SCHEDULE\",\"id\":\"" + someoneElses
                                + "\",\"start\":0,\"length\":3}]}"))
                .andExpect(status().isNotFound());

        assertThat(queue.enqueued()).isEmpty();
    }

    /** 고른 모임·일정은 글과 따로 받아 그대로 돌려준다 — 보관함이 같은 말 목록을 그린다. */
    @Test
    void keepsTheMentionsOfAMessageAndHandsThemBack() throws Exception {
        UUID teamId = UUID.randomUUID();
        UUID scheduleId = UUID.randomUUID();

        as(0).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"@러닝 크루 #한강 러닝 8시로\",\"mentions\":["
                                + "{\"kind\":\"TEAM\",\"id\":\"" + teamId + "\",\"start\":0,\"length\":6},"
                                + "{\"kind\":\"SCHEDULE\",\"id\":\"" + scheduleId
                                + "\",\"occurrenceDate\":\"2026-10-25\",\"start\":7,\"length\":6}]}"))
                .andExpect(status().isPaymentRequired());

        as(0).perform(get("/v1/schedule-interpretations/held"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].messages[0].mentions[0].kind").value("TEAM"))
                .andExpect(jsonPath("$.content[0].messages[0].mentions[0].id").value(teamId.toString()))
                .andExpect(
                        jsonPath("$.content[0].messages[0].mentions[0].start").value(0))
                .andExpect(
                        jsonPath("$.content[0].messages[0].mentions[0].length").value(6))
                .andExpect(jsonPath("$.content[0].messages[0].mentions[1].kind").value("SCHEDULE"))
                .andExpect(jsonPath("$.content[0].messages[0].mentions[1].occurrenceDate")
                        .value("2026-10-25"));
    }

    /** 이름표가 글 밖을 가리키거나, 같은 모임을 두 번 골랐거나, 종류를 모르면 400이고 요청을 남기지 않는다. */
    @Test
    void refusesMentionsThatDoNotFitTheTextWith400() throws Exception {
        UUID teamId = UUID.randomUUID();

        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"@러닝\",\"mentions\":[{\"kind\":\"TEAM\",\"id\":\"" + teamId
                                + "\",\"start\":0,\"length\":6}]}"))
                .andExpect(status().isBadRequest());
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"@러닝 @러닝\",\"mentions\":["
                                + "{\"kind\":\"TEAM\",\"id\":\"" + teamId + "\",\"start\":0,\"length\":3},"
                                + "{\"kind\":\"TEAM\",\"id\":\"" + teamId + "\",\"start\":4,\"length\":3}]}"))
                .andExpect(status().isBadRequest());
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"@민수\",\"mentions\":[{\"kind\":\"PERSON\",\"id\":\"" + teamId
                                + "\",\"start\":0,\"length\":3}]}"))
                .andExpect(status().isBadRequest());

        assertThat(queue.enqueued()).isEmpty();
    }

    /** 앱이 실은 기기 문맥은 말과 함께 남는다 — 늦게 도는 턴이 그때의 기기 설정을 읽는다. 모르는 칸(다음 앱의 화면 몫 등)은 버린다. */
    @Test
    void keepsTheDeviceContextOfAMessageAndIgnoresUnknownFields() throws Exception {
        as(60).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"글자 좀 크게\",\"device\":{\"settings\":{\"themeId\":\"latte\","
                                + "\"textStep\":3,\"weekStart\":\"SUNDAY\",\"coloredWeekends\":[\"SUNDAY\"],"
                                + "\"holidaysVisible\":true,\"timezoneFollowsDevice\":false,\"sparkle\":1},"
                                + "\"screen\":{\"tab\":\"calendar\"}}}"))
                .andExpect(status().isAccepted());

        DeviceContext.Settings settings = jobs.findById(queue.enqueued().getFirst())
                .orElseThrow()
                .messages()
                .getFirst()
                .device()
                .flatMap(DeviceContext::settings)
                .orElseThrow();
        assertThat(settings)
                .isEqualTo(new DeviceContext.Settings(
                        "latte", 3, DayOfWeek.SUNDAY, Set.of(DayOfWeek.SUNDAY), true, false));
    }

    /** 앱이 고를 수 없는 기기 값은 400이고 요청을 남기지 않는다 — 글자 크기 7, 주 시작 화요일, 금요일 주말 색, 빠진 칸. */
    @Test
    void refusesADeviceContextTheAppCannotPickWith400() throws Exception {
        String good = "\"themeId\":\"standard\",\"textStep\":3,\"weekStart\":\"MONDAY\",\"coloredWeekends\":[],"
                + "\"holidaysVisible\":true,\"timezoneFollowsDevice\":true";
        for (String wrong : List.of(
                good.replace("\"textStep\":3", "\"textStep\":7"),
                good.replace("\"MONDAY\"", "\"TUESDAY\""),
                good.replace("\"coloredWeekends\":[]", "\"coloredWeekends\":[\"FRIDAY\"]"),
                good.replace("\"themeId\":\"standard\"", "\"themeId\":\"" + "a".repeat(65) + "\""),
                good.replace(",\"holidaysVisible\":true", ""))) {
            as(60).perform(post("/v1/schedule-interpretations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"테마 바꿔\",\"device\":{\"settings\":{" + wrong + "}}}"))
                    .andExpect(status().isBadRequest());
        }

        assertThat(queue.enqueued()).isEmpty();
    }

    /** 한도를 다 써서 붙잡히면 402이고, 메모는 메모장이 아니라 보관함에 있다. */
    @Test
    void holdsTheMemosInTheHeldListWhenTheMonthIsSpent() throws Exception {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", WRITTEN));

        as(0).perform(post("/v1/schedule-interpretations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memoIds\":[\"" + dinner.id() + "\"]}"))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("MONTHLY_INTERPRETATION_LIMIT"));

        assertThat(memos.countByUserId(USER_ID)).isZero();
        as(0).perform(get("/v1/schedule-interpretations/held"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].messages[0].memos[0].text").value("내일 민지랑 저녁"))
                .andExpect(
                        jsonPath("$.content[0].messages[0].memos[0].writtenAt").value("2026-09-20T04:05:00Z"));
    }

    /**
     * 붙잡힌 말을 같은 id로 다시 보내면 첫 응답과 같은 402다. 메모가 이미 빠졌다고 409가 되지 않고, 보관함에 두 벌이 쌓이지도
     * 않는다.
     */
    @Test
    void answersAResentHeldMessageWithTheSame402() throws Exception {
        Memo dinner = memos.put(Memo.write(USER_ID, "내일 민지랑 저녁", WRITTEN));
        String body =
                "{\"clientMessageId\":\"" + java.util.UUID.randomUUID() + "\",\"memoIds\":[\"" + dinner.id() + "\"]}";

        for (int attempt = 0; attempt < 2; attempt++) {
            as(0).perform(post("/v1/schedule-interpretations")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.code").value("MONTHLY_INTERPRETATION_LIMIT"));
        }

        assertThat(jobs.countHeld(USER_ID)).isEqualTo(1);
    }

    private MockMvc as(int monthlyLimit) {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        InterpretationQuota quota = new InterpretationQuota(
                jobs, new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), clock), monthlyLimit);
        InterpretationController controller = new InterpretationController(
                new SubmitInterpretation(
                        new TakeMemos(memos, userId -> 30),
                        new EnqueueInterpretation(
                                jobs,
                                queue,
                                Runnable::run,
                                quota,
                                new InterpretationTextLimit(anyone -> 100_000),
                                clock),
                        new InterpretationTextLimit(userId -> 20),
                        TransactionOperations.withoutTransaction(),
                        mentionAccess),
                new HeldInterpretations(jobs, quota, queue, Runnable::run, clock),
                quota,
                new com.jaeychoi.omnime.app.api.config.AnalyzedScheduleViews(null, null, null));
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }
}

package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.jaeychoi.omnime.app.api.config.SubmitScheduleAnalysis;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.RecordingInterpretationJobQueue;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * {@code POST /v1/schedules/{id}/analysis}의 HTTP 계약 — 202와 읽은 메모 길이, 메모 없는 일정, 고칠 수 없는 자리의 403, 볼 수
 * 없는 일정의 404, 이미 분석 중일 때의 409, 한도를 다 썼을 때의 402(붙잡아 둠).
 */
class ScheduleAnalysisControllerTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    /** 부른 사람의 요금제 메모 글자 수. 함께 편집하는 사람은 더 짧다. */
    private static final int OWNER_NOTES = 1500;

    private static final int EDITOR_NOTES = 5;

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    private int monthlyLimit = 10;

    private final Schedule meeting =
            schedules.save(Schedule.create(OWNER, schedule("고객사 미팅", "A사 견적 다시 보내기. 다음 미팅은 2주 뒤")));

    {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(meeting.id(), VIEWER, ScheduleRole.VIEWER);
    }

    @Test
    void acceptsTheAnalysisAndSaysNothingWasCut() throws Exception {
        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", meeting.id()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.jobId").isNotEmpty())
                .andExpect(jsonPath("$.notesReadLength").value(nullValue()));

        InterpretationJob job = onlyJob();
        assertThat(job.purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
        assertThat(job.targetScheduleId()).isEqualTo(meeting.id());
        assertThat(job.messages().getFirst().text()).isEqualTo("A사 견적 다시 보내기. 다음 미팅은 2주 뒤");
    }

    /** 메모가 부른 사람의 한도보다 길면 막지 않고 앞에서부터 읽는다 — 함께 편집하는 사람은 그 사람의 한도다. */
    @Test
    void readsOnlyTheFrontOfNotesLongerThanTheCallersPlan() throws Exception {
        Schedule longNotes = schedules.save(Schedule.create(OWNER, schedule("회의", "0123456789")));
        members.join(longNotes.id(), EDITOR, ScheduleRole.EDITOR);

        as(EDITOR)
                .perform(post("/v1/schedules/{id}/analysis", longNotes.id()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.notesReadLength").value(EDITOR_NOTES));

        InterpretationJob job = onlyJob();
        assertThat(job.messages().getFirst().text()).isEqualTo("01234");
        assertThat(job.userId()).as("한도와 제안은 부른 사람 것").isEqualTo(EDITOR);
    }

    /** 메모가 없어도 분석한다 — 제목만으로 나눌 것이 있다. */
    @Test
    void analyzesAScheduleWithoutNotes() throws Exception {
        Schedule report = schedules.save(Schedule.create(OWNER, schedule("보고서 마감", null)));

        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", report.id()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.notesReadLength").value(nullValue()));

        assertThat(onlyJob().messages().getFirst().text()).isNull();
    }

    @Test
    void refusesAViewerWithTheViewOnlyCode() throws Exception {
        as(VIEWER)
                .perform(post("/v1/schedules/{id}/analysis", meeting.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_VIEW_ONLY"));

        assertThat(jobs.findHeldPage(VIEWER, null, 10)).isEmpty();
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 가져온 일정은 원본이 이겨 아무도 고칠 수 없다. 고치자는 제안을 만들지 않는다. */
    @Test
    void refusesAnImportedScheduleWithTheReadOnlyCode() throws Exception {
        Schedule imported = schedules.save(Schedule.imported(
                OWNER,
                new ImportedScheduleContent(
                        "예약",
                        "메모",
                        OffsetDateTime.parse("2026-09-29T10:00:00+09:00"),
                        OffsetDateTime.parse("2026-09-29T11:00:00+09:00"),
                        false,
                        "Asia/Seoul",
                        null),
                new ScheduleOrigin("naver", null, "캘린더", "event-1")));

        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", imported.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCHEDULE_READ_ONLY"));
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 남의 일정은 있는지조차 알리지 않는다. */
    @Test
    void hidesAScheduleTheCallerCannotSee() throws Exception {
        as(STRANGER).perform(post("/v1/schedules/{id}/analysis", meeting.id())).andExpect(status().isNotFound());
        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", UUID.randomUUID()))
                .andExpect(status().isNotFound());
        assertThat(queue.enqueued()).isEmpty();
    }

    /** 두 번 누른 쪽은 한도를 쓰지 않는다. */
    @Test
    void refusesASecondAnalysisWhileTheFirstIsRunning() throws Exception {
        as(OWNER).perform(post("/v1/schedules/{id}/analysis", meeting.id())).andExpect(status().isAccepted());

        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", meeting.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ANALYSIS_IN_PROGRESS"));

        assertThat(quota().used(OWNER)).isEqualTo(1);
        assertThat(queue.enqueued()).hasSize(1);
    }

    /** 보내기와 같다 — 요청은 보관함에 남고 402다. */
    @Test
    void holdsTheRequestAndAnswers402WhenTheQuotaIsGone() throws Exception {
        monthlyLimit = 0;

        as(OWNER)
                .perform(post("/v1/schedules/{id}/analysis", meeting.id()))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.code").value("MONTHLY_INTERPRETATION_LIMIT"));

        assertThat(jobs.findHeldPage(OWNER, null, 10)).singleElement().satisfies(held -> {
            assertThat(held.status()).isEqualTo(InterpretationJobStatus.HELD);
            assertThat(held.purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
        });
        assertThat(queue.enqueued()).isEmpty();
    }

    private InterpretationJob onlyJob() {
        assertThat(queue.enqueued()).hasSize(1);
        return jobs.findById(queue.enqueued().getFirst()).orElseThrow();
    }

    private InterpretationQuota quota() {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), CLOCK),
                (com.jaeychoi.omnime.support.common.UserLimit) userId -> monthlyLimit);
    }

    private MockMvc as(UUID userId) {
        InterpretationQuota quota = quota();
        ScheduleAnalysisController controller = new ScheduleAnalysisController(
                new SubmitScheduleAnalysis(
                        new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), CLOCK),
                        new ScheduleNotes(readerId -> readerId.equals(EDITOR) ? EDITOR_NOTES : OWNER_NOTES),
                        new EnqueueInterpretation(
                                jobs,
                                queue,
                                Runnable::run,
                                quota,
                                new InterpretationTextLimit(anyone -> 100_000),
                                CLOCK)),
                quota);
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static NewSchedule schedule(String title, String notes) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-24T15:00:00+09:00");
        return new NewSchedule(title, notes, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

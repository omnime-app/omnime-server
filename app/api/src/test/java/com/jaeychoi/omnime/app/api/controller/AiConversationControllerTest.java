package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.AnalyzedScheduleTitles;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.RecommendCategory;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.conversation.ConversationWindow;
import com.jaeychoi.omnime.domain.interpretation.conversation.ListAiConversation;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.UserLimit;

/**
 * {@code GET /v1/ai-conversation}의 HTTP 계약 — 턴 하나가 싣는 것(말·상태·빈손의 이유·붙잡힌 턴의 {@code resetsAt}·분석 대상·
 * {@code truncated}·상태를 가리지 않은 제안), 분석 대상의 지금 제목이 부른 사람의 모습인지, 틀린 커서의 400, 그리고 제안 카드의
 * 곁가지를 페이지 전체로 한 번만 묻는지.
 */
class AiConversationControllerTest {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 서울 12시. */
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");

    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InterpretationQuota quota = new InterpretationQuota(
            jobs, new CalendarMonthQuotaPeriods(userId -> SEOUL, CLOCK), (UserLimit) userId -> 10);

    /** 제안마다 요청 상태를 물은 횟수와 그때 받은 제안 수. 한 페이지에 한 번이어야 한다. */
    private final List<Integer> requestLookups = new ArrayList<>();

    private final ProposalRequestLookup requests = new ProposalRequestLookup() {

        @Override
        public Optional<UUID> requestIdOf(ScheduleProposal proposal) {
            throw new AssertionError("a page never asks one proposal at a time");
        }

        @Override
        public Map<UUID, ProposalRequestState> requestStatesByProposal(UUID userId, List<ScheduleProposal> asked) {
            requestLookups.add(asked.size());
            // 요청 id는 이 조회가 아니라 턴에서 온다 — 엉뚱한 값을 돌려줘도 응답의 requestId는 턴의 것이어야 한다.
            return asked.stream()
                    .collect(Collectors.toMap(
                            ScheduleProposal::id, proposal -> new ProposalRequestState(UUID.randomUUID(), true, true)));
        }
    };

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, schedule("고객사 미팅")));

    {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
    }

    @Test
    void servesEachTurnWithItsMessagesStateAndAllItsProposals() throws Exception {
        InterpretationJob held = jobs.save(typed(OWNER, "붙잡힌 것").held());
        InterpretationJob chat = jobs.save(typed(OWNER, "안녕"));
        jobs.claim(chat.id(), NOW);
        jobs.finishNoSchedule(chat.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        UUID groupId = UUID.randomUUID();
        ScheduleProposal accepted = proposals.save(proposal(OWNER, groupId, true));
        ScheduleProposal rejected = proposals.save(proposal(OWNER, groupId, true));
        proposals.compareAndSetStatus(accepted.id(), OWNER, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);
        proposals.compareAndSetStatus(rejected.id(), OWNER, ProposalStatus.PENDING, ProposalStatus.REJECTED);
        InterpretationJob found = jobs.save(typed(OWNER, "내일 3시 회의")
                .waiting()
                .gathering(new InterpretationMessage(null, "장소는 강남", List.of(), List.of(), NOW.plusSeconds(5))));
        jobs.promote(found.id(), NOW);
        jobs.claim(found.id(), NOW);
        jobs.finishDone(found.id(), accepted.id(), NOW);

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.content.length()").value(3))
                // 새 턴부터 — 두 말을 함께 본 턴
                .andExpect(jsonPath("$.content[0].requestId").value(found.id().toString()))
                .andExpect(jsonPath("$.content[0].status").value("DONE"))
                .andExpect(jsonPath("$.content[0].failureReason").value(nullValue()))
                .andExpect(jsonPath("$.content[0].resetsAt").value(nullValue()))
                .andExpect(jsonPath("$.content[0].messages[*].text").value(containsInAnyOrder("내일 3시 회의", "장소는 강남")))
                .andExpect(jsonPath("$.content[0].messages[0].text").value("내일 3시 회의"))
                .andExpect(jsonPath("$.content[0].analysis").value(nullValue()))
                .andExpect(jsonPath("$.content[0].truncated").value(true))
                .andExpect(jsonPath("$.content[0].proposals[*].id")
                        .value(containsInAnyOrder(
                                accepted.id().toString(), rejected.id().toString())))
                .andExpect(
                        jsonPath("$.content[0].proposals[*].status").value(containsInAnyOrder("ACCEPTED", "REJECTED")))
                .andExpect(jsonPath("$.content[0].proposals[0].requestId")
                        .value(found.id().toString()))
                // 일정을 찾지 못한 턴
                .andExpect(jsonPath("$.content[1].requestId").value(chat.id().toString()))
                .andExpect(jsonPath("$.content[1].status").value("NO_SCHEDULE"))
                .andExpect(jsonPath("$.content[1].failureReason").value("NOT_SCHEDULE_TALK"))
                .andExpect(jsonPath("$.content[1].proposals.length()").value(0))
                .andExpect(jsonPath("$.content[1].truncated").value(false))
                // 한도로 붙잡힌 턴 — 보관함과 같은 resetsAt
                .andExpect(jsonPath("$.content[2].requestId").value(held.id().toString()))
                .andExpect(jsonPath("$.content[2].status").value("HELD"))
                .andExpect(jsonPath("$.content[2].resetsAt")
                        .value(quota.resetsAt(OWNER).toString()));
    }

    /** 분석 턴은 대상 일정의 제목을 부를 때 읽어 든다 — 소유자에게도, 함께 편집하는 사람에게도. */
    @Test
    void namesTheAnalyzedScheduleByItsCurrentTitleForOwnerAndSharedEditor() throws Exception {
        jobs.save(InterpretationJob.analysis(OWNER, meeting.id(), "메모", NOW));
        jobs.save(InterpretationJob.analysis(EDITOR, meeting.id(), "메모", NOW));

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].analysis.scheduleId")
                        .value(meeting.id().toString()))
                .andExpect(jsonPath("$.content[0].analysis.title").value("고객사 미팅"));
        as(EDITOR)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].analysis.scheduleId")
                        .value(meeting.id().toString()))
                .andExpect(jsonPath("$.content[0].analysis.title").value("고객사 미팅"));
    }

    /** 일정이 지워지면 분석 턴은 남고 제목만 비어 있다. */
    @Test
    void leavesTheTitleEmptyOnceTheAnalyzedScheduleIsDeleted() throws Exception {
        jobs.save(InterpretationJob.analysis(OWNER, meeting.id(), "메모", NOW));
        schedules.deleteById(meeting.id());

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].analysis.scheduleId")
                        .value(meeting.id().toString()))
                .andExpect(jsonPath("$.content[0].analysis.title").value(nullValue()));
    }

    @Test
    void refusesACursorItDidNotMake() throws Exception {
        as(OWNER)
                .perform(get("/v1/ai-conversation").param("cursor", "not-a-cursor"))
                .andExpect(status().isBadRequest());
    }

    /** 턴이 몇이든 요청 상태는 한 번에 묻는다 — 모든 턴의 제안을 합쳐서. */
    @Test
    void asksAboutTheProposalsOfTheWholePageAtOnce() throws Exception {
        for (int index = 0; index < 4; index++) {
            UUID groupId = UUID.randomUUID();
            ScheduleProposal first = proposals.save(proposal(OWNER, groupId, false));
            proposals.save(proposal(OWNER, groupId, false));
            InterpretationJob job = jobs.save(typed(OWNER, "요청 " + index));
            jobs.claim(job.id(), NOW);
            jobs.finishDone(job.id(), first.id(), NOW);
        }

        as(OWNER).perform(get("/v1/ai-conversation")).andExpect(status().isOk());

        assertThat(requestLookups).containsExactly(8);
    }

    private MockMvc as(UUID userId) {
        ListAiConversation conversation = new ListAiConversation(
                jobs,
                new ListRequestProposals(jobs, proposals),
                quota,
                new ConversationWindow(jobs, anyone -> SEOUL, CLOCK, Duration.ofHours(1)));
        RequestProposalResponses proposalResponses = new RequestProposalResponses(
                new InterpretationProvenanceLookup(proposals, new InMemoryAssetRepository()),
                new ProposalTargetCandidateLookup(
                        schedules,
                        members,
                        new InMemoryScheduleCategoryRepository(),
                        new InMemoryScheduleCompletions(),
                        anyone -> SEOUL,
                        CLOCK,
                        new InMemoryScheduleOccurrenceOverrides(schedules)),
                schedules,
                requests,
                new ProposalCategoryRecommender(
                        new RecommendCategory(new InMemoryScheduleCategoryRepository(), anyone -> Map.of())));
        AiConversationController controller = new AiConversationController(
                conversation, proposalResponses, new AnalyzedScheduleTitles(schedules, members, schedules));
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private static InterpretationJob typed(UUID userId, String text) {
        return InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), List.of(), NOW),
                false,
                false);
    }

    private static ScheduleProposal proposal(UUID userId, UUID groupId, boolean truncated) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                OffsetDateTime.parse("2026-09-29T15:00:00+09:00"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                DraftRecurrence.NONE,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                userId,
                groupId,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                truncated,
                "원문",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private static NewSchedule schedule(String title) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-29T15:00:00+09:00");
        return new NewSchedule(title, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}

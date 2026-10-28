package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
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
import com.jaeychoi.omnime.app.api.config.AnalyzedScheduleViews;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.app.api.config.ScheduleCalendarViewLookup;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.conversation.ListAiConversation;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.InMemoryRecommendedCategories;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListViewMatches;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.support.common.UserLimit;

/**
 * {@code GET /v1/ai-conversation}의 HTTP 계약 — 턴 하나가 싣는 것(말·상태·빈손의 이유·붙잡힌 턴의 {@code resetsAt}·분석 대상·
 * {@code truncated}·상태를 가리지 않은 제안), 분석 대상의 지금 제목이 부른 사람의 모습인지, 틀린 커서의 400, 그리고 제안 카드의
 * 곁가지를 페이지 전체로 한 번만 묻는지.
 */
class AiConversationControllerTest {

    private final OwnedAnswers answers = new OwnedAnswers();
    private final com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore actionStore =
            new com.jaeychoi.omnime.domain.assistant.InMemoryPendingActionStore();

    /** 답 표 대역 — 운영처럼 주인으로 거른다(주인은 요청 행에서). */
    private final class OwnedAnswers implements JobAnswers {
        private final java.util.Map<UUID, String> byJob = new java.util.LinkedHashMap<>();

        @Override
        public void save(UUID jobId, String answer) {
            byJob.put(jobId, answer);
        }

        @Override
        public java.util.Map<UUID, String> answersOf(UUID userId, java.util.Collection<UUID> jobIds) {
            java.util.Map<UUID, String> found = new java.util.LinkedHashMap<>();
            jobIds.stream()
                    .filter(byJob::containsKey)
                    .filter(id -> jobs.findById(id)
                            .map(job -> job.userId().equals(userId))
                            .orElse(false))
                    .forEach(id -> found.put(id, byJob.get(id)));
            return found;
        }
    }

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
    private final InMemoryScheduleCategoryRepository categories = new InMemoryScheduleCategoryRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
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
                .gathering(new InterpretationMessage(null, "장소는 강남", List.of(), List.of(), NOW.plusSeconds(5), null)));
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

    /**
     * 대기 중인 새 일정을 대화에서 고쳐 말하면 옛 제안은 {@code CORRECTED}로 대화에 남고 고친 제안을 가리킨다 — 앱이 옛 카드를 "고쳐졌어요"로
     * 접는다. 고친 제안은 뒤 턴의 대기 제안이다.
     */
    /** 에이전트가 답한 턴에는 말 답이 실린다. 남의 요청의 답은 실리지 않는다 — 답 표가 주인으로 거른다. */
    /** 에이전트가 남긴 확인 카드는 그 턴에 실린다 — 남의 카드는 같은 요청 id여도 실리지 않는다. */
    @Test
    void carriesTheCardsTheAgentLeftOnItsTurn() throws Exception {
        InterpretationJob asked = jobs.save(typed(OWNER, "러닝크루 모임 만들어 줘"));
        jobs.claim(asked.id(), NOW);
        jobs.finishDone(asked.id(), null, NOW);
        ObjectMapper json = new ObjectMapper();
        for (UUID owner : List.of(OWNER, EDITOR)) {
            actionStore.save(new com.jaeychoi.omnime.domain.assistant.action.PendingAction(
                    UUID.randomUUID(),
                    owner,
                    UUID.randomUUID(),
                    java.util.Optional.of(asked.id()),
                    "create_team",
                    json.createObjectNode().set("shown", json.createObjectNode().put("name", "러닝크루")),
                    "‘러닝크루’ 모임을 만들어요",
                    com.jaeychoi.omnime.domain.assistant.action.PendingAction.Status.PENDING,
                    NOW,
                    java.util.Optional.empty(),
                    java.util.Optional.empty()));
        }

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].actions.length()").value(1))
                .andExpect(jsonPath("$.content[0].actions[0].kind").value("create_team"))
                .andExpect(jsonPath("$.content[0].actions[0].details.name").value("러닝크루"))
                .andExpect(jsonPath("$.content[0].actions[0].status").value("PENDING"));
    }

    @Test
    void carriesTheAgentsWordsOnTheTurnItAnswered() throws Exception {
        InterpretationJob asked = jobs.save(typed(OWNER, "이번 달 바빠?"));
        jobs.claim(asked.id(), NOW);
        jobs.finishDone(asked.id(), null, NOW);
        answers.save(asked.id(), "10월에 일정이 23개예요.");

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].answer").value("10월에 일정이 23개예요."));
    }

    @Test
    void showsACorrectedProposalWithTheLinkToItsCorrection() throws Exception {
        ScheduleProposal old = proposals.save(proposal(OWNER, null, false));
        InterpretationJob first = jobs.save(typed(OWNER, "내일 3시 회의"));
        jobs.claim(first.id(), NOW);
        jobs.finishDone(first.id(), old.id(), NOW);
        ScheduleProposal fresh = proposals.save(proposal(OWNER, null, false));
        proposals.markCorrected(old.id(), OWNER, fresh.id());
        InterpretationJob second = jobs.save(typed(OWNER, "아니 4시로"));
        jobs.claim(second.id(), NOW);
        jobs.finishDone(second.id(), fresh.id(), NOW);

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].proposals[0].id")
                        .value(fresh.id().toString()))
                .andExpect(jsonPath("$.content[0].proposals[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].proposals[0].correctedById").value(nullValue()))
                .andExpect(
                        jsonPath("$.content[1].proposals[0].id").value(old.id().toString()))
                .andExpect(jsonPath("$.content[1].proposals[0].status").value("CORRECTED"))
                .andExpect(jsonPath("$.content[1].proposals[0].correctedById")
                        .value(fresh.id().toString()));
    }

    /**
     * "그거 넣지 마"로 앞 턴의 대기 카드를 닫은 턴은 {@code dismissed}에 닫은 카드(id·제목)를 싣는다 — 제안도 보기도 없지만 DONE이다.
     * 앞 턴은 그 제안을 {@code REJECTED}로 그대로 싣고, 닫지 않은 턴의 {@code dismissed}는 빈 배열이다.
     */
    @Test
    void servesTheCardsATurnDismissed() throws Exception {
        ScheduleProposal old = proposals.save(proposal(OWNER, null, false));
        InterpretationJob first = jobs.save(typed(OWNER, "내일 3시 회의"));
        jobs.claim(first.id(), NOW);
        jobs.finishDone(first.id(), old.id(), NOW);
        InterpretationJob second = jobs.save(typed(OWNER, "그거 넣지 마"));
        jobs.claim(second.id(), NOW);
        proposals.markDismissed(old.id(), OWNER, second.id());
        jobs.finishDone(second.id(), null, NOW);

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].requestId").value(second.id().toString()))
                .andExpect(jsonPath("$.content[0].status").value("DONE"))
                .andExpect(jsonPath("$.content[0].proposals.length()").value(0))
                .andExpect(jsonPath("$.content[0].view").value(nullValue()))
                .andExpect(jsonPath("$.content[0].dismissed.length()").value(1))
                .andExpect(jsonPath("$.content[0].dismissed[0].proposalId")
                        .value(old.id().toString()))
                .andExpect(jsonPath("$.content[0].dismissed[0].title")
                        .value(old.proposedSchedule().title()))
                .andExpect(
                        jsonPath("$.content[1].proposals[0].id").value(old.id().toString()))
                .andExpect(jsonPath("$.content[1].proposals[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[1].dismissed.length()").value(0));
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
                .andExpect(jsonPath("$.content[0].analysis.title").value("고객사 미팅"))
                .andExpect(jsonPath("$.content[0].analysis.startAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].analysis.allDay").value(meeting.allDay()));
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
        schedules.deleteById(meeting.id(), ScheduleDeletion.by(OWNER, ScheduleDeletedVia.APP));

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].analysis.scheduleId")
                        .value(meeting.id().toString()))
                .andExpect(jsonPath("$.content[0].analysis.title").value(nullValue()))
                .andExpect(jsonPath("$.content[0].analysis.startAt").value(nullValue()));
    }

    /** 대상 일정 칸이 빈 분석 턴도 대화 목록을 깨지 않는다 — 비어 있으면 분석 칸을 싣지 않는다(2026-10-29 운영 NPE). */
    @Test
    void servesAnAnalysisTurnWithoutATargetSchedule() throws Exception {
        jobs.save(InterpretationJob.analysis(OWNER, null, "메모", NOW));

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].analysis").value(nullValue()));
    }

    /**
     * 달력에 물은 턴은 답을 싣는다 — 찾은 조건과 맞은 수, 줄은 <b>지금</b> 값으로 부른 사람이 보는 모습이다. 지운 일정의 줄은 빠지되
     * 남은 줄의 번호는 그대로다. 보기만 물은 턴은 제안 없이 DONE이다.
     */
    @Test
    void servesTheViewAnswerWithCurrentValuesAndStableNumbers() throws Exception {
        ScheduleCategory todo =
                categories.save(ScheduleCategory.createUserCategory(OWNER, "할 일", "#112233", CategoryType.TODO, 0));
        Schedule report = schedules.save(Schedule.create(OWNER, schedule("보고서", todo.id())));
        Schedule lunch = schedules.save(Schedule.create(OWNER, schedule("점심")));
        InterpretationJob asked = jobs.save(typed(OWNER, "내일 일정 뭐 있어?"));
        jobs.claim(asked.id(), NOW);
        jobs.finishDone(asked.id(), null, NOW);
        views.save(asked.id(), answer(7, report.id(), lunch.id(), meeting.id()));
        completions.complete(report.id(), java.time.LocalDate.of(2026, 9, 29), NOW);
        schedules.deleteById(lunch.id(), ScheduleDeletion.by(OWNER, ScheduleDeletedVia.APP));
        schedules.update(
                meeting.id(),
                OWNER,
                current -> current.applying(new ScheduleUpdate(
                        "고객사 미팅(변경)", null, null, null, null, null, null, null, null, false, null, null, null, false)));

        as(OWNER)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("DONE"))
                .andExpect(jsonPath("$.content[0].failureReason").value(nullValue()))
                .andExpect(jsonPath("$.content[0].proposals.length()").value(0))
                .andExpect(jsonPath("$.content[0].view.from").value("2026-09-29"))
                .andExpect(jsonPath("$.content[0].view.to").value("2026-09-30"))
                .andExpect(jsonPath("$.content[0].view.kinds.length()").value(0))
                .andExpect(jsonPath("$.content[0].view.query").value(nullValue()))
                .andExpect(jsonPath("$.content[0].view.status").value(nullValue()))
                .andExpect(jsonPath("$.content[0].view.next").value(false))
                .andExpect(jsonPath("$.content[0].view.total").value(7))
                .andExpect(jsonPath("$.content[0].view.items.length()").value(2))
                .andExpect(jsonPath("$.content[0].view.items[0].number").value(1))
                .andExpect(jsonPath("$.content[0].view.items[0].scheduleId")
                        .value(report.id().toString()))
                .andExpect(jsonPath("$.content[0].view.items[0].title").value("보고서"))
                .andExpect(jsonPath("$.content[0].view.items[0].startAt").value("2026-09-29T15:00:00+09:00"))
                .andExpect(jsonPath("$.content[0].view.items[0].allDay").value(false))
                .andExpect(jsonPath("$.content[0].view.items[0].categoryKind").value("TODO"))
                .andExpect(jsonPath("$.content[0].view.items[0].recurring").value(false))
                .andExpect(jsonPath("$.content[0].view.items[0].occurrenceDate").value(nullValue()))
                .andExpect(jsonPath("$.content[0].view.items[0].done").value(true))
                .andExpect(jsonPath("$.content[0].view.items[1].number").value(3))
                .andExpect(jsonPath("$.content[0].view.items[1].title").value("고객사 미팅(변경)"))
                .andExpect(jsonPath("$.content[0].view.items[1].categoryKind").value(nullValue()))
                .andExpect(jsonPath("$.content[0].view.items[1].done").value(nullValue()));
    }

    /**
     * "N개 더 보기"는 답의 조건을 다시 적용해 지금 맞는 것 전부를 준다 — 이름으로 물었으면 그 이름만, 답을 낸 뒤 넣은 일정도. 번호는
     * 없다. 남의 요청이면 404, 커서가 틀리면 400.
     */
    @Test
    void listsEveryCurrentMatchOfTheViewAgainWithoutNumbers() throws Exception {
        schedules.save(Schedule.create(OWNER, schedule("보고서")));
        InterpretationJob asked = jobs.save(typed(OWNER, "내일 미팅 뭐 있어?"));
        jobs.claim(asked.id(), NOW);
        jobs.finishDone(asked.id(), null, NOW);
        views.save(
                asked.id(),
                new CalendarViewAnswer(
                        new ViewConditions(
                                java.time.LocalDate.of(2026, 9, 29),
                                java.time.LocalDate.of(2026, 9, 30),
                                null,
                                "미팅",
                                null,
                                false),
                        1,
                        List.of(new ViewItem(meeting.id(), null))));
        Schedule later = schedules.save(Schedule.create(OWNER, schedule("주간 미팅")));

        as(OWNER)
                .perform(get("/v1/ai-conversation/{id}/view/items", asked.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[*].scheduleId")
                        .value(org.hamcrest.Matchers.containsInAnyOrder(
                                meeting.id().toString(), later.id().toString())))
                .andExpect(jsonPath("$.content[0].number").doesNotExist())
                .andExpect(jsonPath("$.hasNext").value(false));
        as(EDITOR)
                .perform(get("/v1/ai-conversation/{id}/view/items", asked.id()))
                .andExpect(status().isNotFound());
        as(OWNER)
                .perform(get("/v1/ai-conversation/{id}/view/items", asked.id()).param("cursor", "%%%"))
                .andExpect(status().isBadRequest());
    }

    /** 함께 편집하는 사람에게도 그 사람이 보는 모습으로 그린다. 묻지 않은 턴의 view는 null이다. */
    @Test
    void drawsSharedItemsForTheMemberAndLeavesViewNullElsewhere() throws Exception {
        InterpretationJob chat = jobs.save(typed(EDITOR, "안녕"));
        jobs.claim(chat.id(), NOW);
        jobs.finishNoSchedule(chat.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);
        InterpretationJob asked = jobs.save(typed(EDITOR, "내일 일정"));
        jobs.claim(asked.id(), NOW);
        jobs.finishDone(asked.id(), null, NOW);
        views.save(asked.id(), answer(1, meeting.id()));

        as(EDITOR)
                .perform(get("/v1/ai-conversation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].view.items[0].title").value("고객사 미팅"))
                .andExpect(jsonPath("$.content[1].view").value(nullValue()));
    }

    /** 턴이 몇이든 보기의 답은 한 번에 읽는다. */
    @Test
    void readsTheViewsOfTheWholePageAtOnce() throws Exception {
        for (int index = 0; index < 3; index++) {
            InterpretationJob asked = jobs.save(typed(OWNER, "물음 " + index));
            jobs.claim(asked.id(), NOW);
            jobs.finishDone(asked.id(), null, NOW);
            views.save(asked.id(), answer(1, meeting.id()));
        }

        as(OWNER).perform(get("/v1/ai-conversation")).andExpect(status().isOk());

        assertThat(views.reads()).hasSize(1);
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
                anyone -> SEOUL,
                CLOCK,
                new ListRequestViews(views, calendarLookup()),
                proposals);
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
                        new InMemoryRecommendedCategories(), new InMemoryScheduleCategoryRepository()),
                AskedTeamTags.NO_TEAMS,
                InviteCards.NONE);
        AiConversationController controller = new AiConversationController(
                conversation,
                proposalResponses,
                new AnalyzedScheduleViews(schedules, members, schedules),
                new ListViewMatches(jobs, views, calendarLookup(), anyone -> SEOUL, CLOCK),
                answers,
                new com.jaeychoi.omnime.domain.assistant.action.PendingActions(
                        actionStore, java.util.List.of(), CLOCK, java.time.Duration.ofHours(24)),
                ConversationRooms.NONE);
        return MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new FixedAccessToken(userId, NOW))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    private ScheduleCalendarViewLookup calendarLookup() {
        return new ScheduleCalendarViewLookup(
                new ListScheduleOccurrences(
                        new SchedulesWithJoined(schedules, schedules, members, java.util.Set.of()),
                        overrides,
                        ScheduleCalendarViewLookup.MAX_RANGE_DAYS),
                schedules,
                members,
                schedules,
                overrides,
                categories,
                completions,
                anyone -> SEOUL);
    }

    private static InterpretationJob typed(UUID userId, String text) {
        return InterpretationJob.userSubmitted(
                userId,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, text, List.of(), List.of(), NOW, null),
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
        return schedule(title, null);
    }

    private static NewSchedule schedule(String title, UUID categoryId) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-29T15:00:00+09:00");
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE,
                null,
                com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink.none());
    }

    private static CalendarViewAnswer answer(int total, UUID... scheduleIds) {
        return new CalendarViewAnswer(
                new ViewConditions(
                        java.time.LocalDate.of(2026, 9, 29),
                        java.time.LocalDate.of(2026, 9, 30),
                        null,
                        null,
                        null,
                        false),
                total,
                java.util.Arrays.stream(scheduleIds)
                        .map(id -> new ViewItem(id, null))
                        .toList());
    }
}

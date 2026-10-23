package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalCategoryRecommender;
import com.jaeychoi.omnime.app.api.config.ProposalRequestLookup;
import com.jaeychoi.omnime.app.api.config.ProposalRequestState;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.asset.InMemoryAssetRepository;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.interpretation.ai.ContinueScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveProposalTargetAgain;
import com.jaeychoi.omnime.domain.interpretation.ai.ResolveScheduleTarget;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.UserCorrection;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ChosenTargetLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCourseStop;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSnapshot;
import com.jaeychoi.omnime.domain.interpretation.proposal.category.InMemoryRecommendedCategories;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoRecord;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 수락의 HTTP 계약. 카테고리를 고르는 본문은 <b>선택</b>이라, 이미 나가 있는 클라이언트가 보내는
 * 본문 없는 수락이 그대로 동작해야 한다.
 */
class ScheduleProposalControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    /** 인박스에서 다시 보낼 때 거는 요청. 실제 조회는 ProposalOriginLookup이 한다. */
    private static final UUID REQUEST_ID = UUID.randomUUID();

    private static final UUID MY_CATEGORY_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleCompletions completions = new InMemoryScheduleCompletions();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);

    /**
     * 지운 일정의 사본. 사본은 일정 그대로 붙잡아 두고, 되살리면 새 id로 다시 저장한다. 실제 사본 뜨기·되살리기는
     * ScheduleCopyArchiveTest가 본다. 여기서는 HTTP 경계만 본다.
     */
    private final Map<UUID, Schedule> copies = new java.util.HashMap<>();

    private final CancelledScheduleArchive cancelledArchive = new CancelledScheduleArchive() {
        @Override
        public CancelledSchedule copyOf(UUID userId, UUID scheduleId) {
            Schedule schedule = schedules.findByIdAndUserId(scheduleId, userId).orElseThrow();
            copies.put(scheduleId, schedule);
            return new CancelledSchedule(scheduleId, scheduleId.toString());
        }

        @Override
        public UUID restore(UUID userId, CancelledSchedule cancelled) {
            Schedule gone = copies.get(cancelled.scheduleId());
            return schedules
                    .save(Schedule.create(
                            userId,
                            new NewSchedule(
                                    gone.title(),
                                    gone.description(),
                                    gone.startAt(),
                                    gone.endAt(),
                                    gone.allDay(),
                                    gone.timezone().getId(),
                                    gone.location(),
                                    null,
                                    List.of())))
                    .id();
        }
    };

    private final InMemoryAssetRepository assets = new InMemoryAssetRepository();

    /**
     * 내 카테고리 하나만 통과시킨다. 없는 것과 남의 것을 어떻게 가려내는지는 실제 구현과
     * {@code OwnedScheduleCategoryCheckerTest}가 고정하고, 여기서는 거절이 HTTP로 어떻게 나가는지만 본다.
     */
    private final ScheduleCategoryChecker categories = (userId, categoryId) -> {
        if (!MY_CATEGORY_ID.equals(categoryId)) {
            throw new CategoryNotFoundException(categoryId);
        }
    };

    private final ConfirmedScheduleCreator confirmedSchedules = (proposal, choices) -> schedules
            .save(Schedule.createFromInterpretation(
                    proposal.userId(),
                    new NewSchedule(
                            proposal.proposedSchedule().title(),
                            null,
                            proposal.proposedSchedule().startAt(),
                            proposal.proposedSchedule().endAt(),
                            false,
                            "Asia/Seoul",
                            null,
                            null,
                            choices.categoryId(),
                            choices.reminderMinutesBeforeList(),
                            null,
                            null),
                    proposal.id(),
                    ScheduleOrigin.none()))
            .id();

    /** 어느 대상에 반영됐는지만 붙잡는다. 실제 반영 규칙은 {@code ProposalScheduleMutatorTest}가 본다. */
    private final List<UUID> mutated = new ArrayList<>();

    private final ConfirmedScheduleMutator confirmedScheduleMutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            mutated.add(targetId);
            return targetId;
        }

        /** <b>실제로 지운다.</b> 지우지 않으면 수락 응답이 지워진 일정을 다시 읽는지 드러나지 않는다. */
        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            mutated.add(targetId);
            schedules.deleteById(targetId);
            return targetId;
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            mutated.add(targetId);
            return targetId;
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            mutated.add(targetId);
            return targetId;
        }
    };

    /** 사용자의 종류. 할 일 종류 하나가 있다 — 하위 작업을 넣을 수 있는 일정인지가 여기서 갈린다. */
    private final InMemoryScheduleCategoryRepository scheduleCategories = new InMemoryScheduleCategoryRepository();

    private final ScheduleCategory todoCategory = scheduleCategories.save(
            ScheduleCategory.createUserCategory(USER_ID, "할 일", "#6366F2", CategoryType.TODO, 0));

    /** 후보 밖에서 고른 일정의 사정. 실제 어댑터(ProposalChosenTargetLookup)와 같은 판정을 인메모리로 한다. */
    private final ChosenTargetLookup chosenTargets =
            (userId, ids) -> schedules.findAllByIdInAndUserId(ids, userId).stream()
                    .collect(Collectors.toMap(
                            Schedule::id,
                            schedule -> new ChosenTargetLookup.ChosenTarget(
                                    !schedule.isReadOnly(), todoCategory.id().equals(schedule.categoryId()), false)));

    /** 다시 찾기가 조회할 일정. 판정 규칙은 ResolveScheduleTargetTest가 본다. 여기서는 HTTP 경계만 본다. */
    private List<ScheduleTargetCandidate> findable = List.of();

    /** 다시 찾기·이어서 불러오기가 쓰는 대상 찾기. 판정 규칙은 ResolveScheduleTargetTest가 본다. */
    private final ResolveScheduleTarget targetResolver = new ResolveScheduleTarget(
            (userId, reference, limit) -> findable.stream().limit(limit).toList(),
            new NoEmbeddings(),
            java.time.Duration.ofDays(7),
            0.6,
            0.7,
            0.1,
            20,
            5,
            5);

    private final ScheduleProposalController controller = new ScheduleProposalController(
            new ListScheduleProposals(proposals),
            new AcceptScheduleProposal(
                    proposals,
                    categories,
                    confirmedSchedules,
                    confirmedScheduleMutations,
                    new com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup(),
                    chosenTargets,
                    (userId, ids) -> schedules.findAllByIdInAndUserId(ids, userId).stream()
                            .collect(Collectors.toMap(
                                    Schedule::id,
                                    schedule -> new TargetSnapshot(
                                            schedule.startAt(), schedule.endAt(), schedule.allDay()))),
                    cancelledArchive,
                    new UndoWindow(java.time.Duration.ofDays(7), java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC))),
            new RejectScheduleProposal(proposals),
            new GetSchedule(schedules),
            new InterpretationProvenanceLookup(proposals, assets),
            new ProposalTargetCandidateLookup(
                    schedules,
                    members,
                    scheduleCategories,
                    completions,
                    userId -> java.time.ZoneId.of("Asia/Seoul"),
                    java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC),
                    new com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides(schedules)),
            REQUESTS,
            // 이 시험이 보는 것은 수락·거절의 HTTP 경계다. 추천은 비워 둔다 — 추천은 ProposalCategoryRecommenderTest가 본다.
            new ProposalCategoryRecommender(
                    new InMemoryRecommendedCategories(), new InMemoryScheduleCategoryRepository()),
            new ResolveProposalTargetAgain(
                    proposals,
                    targetResolver,
                    userId -> java.time.ZoneId.of("Asia/Seoul"),
                    java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC)),
            new UndoScheduleProposal(proposals, cancelledArchive, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC)),
            new ContinueScheduleProposal(
                    proposals,
                    targetResolver,
                    userId -> java.time.ZoneId.of("Asia/Seoul"),
                    java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC)),
            new com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences(
                    schedules,
                    new com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides(schedules)),
            // 고쳐서 추가. 코스 없는 일정만 여기서 본다 — 여정·코스를 한 트랜잭션으로 만드는 것은 CreateItinerary의 몫이다.
            new com.jaeychoi.omnime.app.api.config.AcceptEditedProposal(
                    new AcceptScheduleProposal(
                            proposals,
                            categories,
                            confirmedSchedules,
                            confirmedScheduleMutations,
                            new com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup(),
                            chosenTargets,
                            (userId, ids) -> Map.of(),
                            cancelledArchive,
                            new UndoWindow(
                                    java.time.Duration.ofDays(7),
                                    java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC))),
                    new com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule(
                            schedules,
                            com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership
                                    .allowingAll()),
                    null,
                    proposal -> ScheduleOrigin.none()),
            new com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotes(ownerId -> 500),
            // 모임 제안을 섞는 것은 TeamProposalControllerTest가 본다. 여기서는 모임이 없다.
            new com.jaeychoi.omnime.app.api.config.TeamProposalDecisions(
                    proposals,
                    null,
                    com.jaeychoi.omnime.domain.schedule.team.TeamDirectory.NONE,
                    null,
                    null,
                    new com.jaeychoi.omnime.domain.team.InMemoryTeams(),
                    null),
            AskedTeamTags.NO_TEAMS,
            InviteCards.NONE,
            // 고쳐서 반영 — 일정 수정과 같은 길.
            TestGuards.allowing(),
            new com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess(members),
            new com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule(
                    new com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess(members),
                    schedules,
                    new com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule(
                            schedules,
                            com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership
                                    .allowingAll()),
                    members,
                    java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC)));

    /**
     * 이 시험이 보는 것은 수락·거절의 HTTP 경계라 요청 상태는 고정값이면 충분하다. 다시 보낼 수
     * 있다고 두는 이유는 <b>그것이 지금까지의 동작</b>이기 때문이다 — 이 시험이 재시도 가능 여부를
     * 다루기 시작하면 그때 갈라 쓴다.
     */
    private static final ProposalRequestLookup REQUESTS = new ProposalRequestLookup() {

        @Override
        public Optional<UUID> requestIdOf(ScheduleProposal proposal) {
            return Optional.of(REQUEST_ID);
        }

        @Override
        public Map<UUID, ProposalRequestState> requestStatesByProposal(UUID userId, List<ScheduleProposal> proposals) {
            return proposals.stream()
                    .collect(Collectors.toMap(
                            ScheduleProposal::id, proposal -> new ProposalRequestState(REQUEST_ID, true, true)));
        }
    };

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    /** 고쳐서 추가 — 만들기 화면이 보낸 값으로 일정을 만들고, 제안은 그 일정의 원본으로 수락된다. */
    @Test
    void acceptsWithEditsCreatingTheScheduleTheUserEdited() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(
                        post("/v1/schedule-proposals/{id}/accept-edited", proposal.id())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                {"title":"고친 회의","startAt":"2026-09-02T10:00:00+09:00","endAt":"2026-09-02T11:00:00+09:00",
                                 "allDay":false,"timezone":"Asia/Seoul","location":"강남"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].title").value("고친 회의"))
                .andExpect(jsonPath("$.schedules[0].location").value("강남"))
                .andExpect(jsonPath("$.schedules[0].source").value("AI"))
                .andExpect(jsonPath("$.failures.length()").value(0));

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    /**
     * 고쳐서 반영 — 수정 화면이 보낸 값으로 대상 일정을 고치고 제안을 수락한다. 제안이 말한 값을 따로 반영하지 않는다(화면이 얹어
     * 보냈다).
     */
    @Test
    void acceptsAChangeWithEditsUpdatingItsTarget() throws Exception {
        Schedule target = schedules.save(confirmed("주간 회의"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.UPDATE, List.of(target.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept-edited-change", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"주간 팀 회의\",\"location\":\"판교\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].id").value(target.id().toString()))
                .andExpect(jsonPath("$.schedules[0].title").value("주간 팀 회의"))
                .andExpect(jsonPath("$.schedules[0].location").value("판교"));

        assertThat(mutated).as("제안의 변경은 따로 반영하지 않는다").isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    /** 대상이 여럿이거나 아직 고르지 않은 변경, 새 일정 제안은 고쳐서 반영할 수 없다. 제안은 대기로 남는다. */
    @Test
    void refusesToAcceptWithEditsAChangeWithoutOneTarget() throws Exception {
        Schedule first = schedules.save(confirmed("주간 회의"));
        Schedule second = schedules.save(confirmed("월간 회의"));
        ScheduleProposal both = proposals.save(targeting(ProposalType.UPDATE, List.of(first.id(), second.id())));
        ScheduleProposal offered = proposals.save(offering(ProposalType.UPDATE, List.of(first.id())));
        ScheduleProposal create = proposals.save(pending());

        for (ScheduleProposal proposal : List.of(both, offered, create)) {
            mockMvc.perform(post("/v1/schedule-proposals/{id}/accept-edited-change", proposal.id())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"title\":\"고친 회의\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("NOT_EDITABLE"));
            assertThat(proposals
                            .findByIdAndUserId(proposal.id(), USER_ID)
                            .orElseThrow()
                            .status())
                    .isEqualTo(ProposalStatus.PENDING);
        }
        assertThat(schedules.findById(first.id()).orElseThrow().title()).isEqualTo("주간 회의");
    }

    /** 메모가 요금제 한도를 넘으면 402이고 제안은 대기로 남는다 — 일정 만들기와 같은 한도다. */
    @Test
    void acceptWithEditsKeepsTheNotesLimit() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept-edited", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"title":"회의","description":"%s","startAt":"2026-09-02T10:00:00+09:00","allDay":false,
                                 "timezone":"Asia/Seoul"}
                                """
                                        .formatted("가".repeat(501))))
                .andExpect(status().isPaymentRequired());

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 예전 클라이언트의 수락이다. 본문이 없어도 그대로 확정되고 카테고리만 비어 있다. */
    @Test
    void acceptsWithoutABodyAndLeavesTheScheduleUncategorized() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].title").value("회의"))
                .andExpect(jsonPath("$.schedules[0].source").value("AI"))
                .andExpect(jsonPath("$.schedules[0].categoryId").doesNotExist())
                .andExpect(jsonPath("$.failures.length()").value(0));
    }

    @Test
    void treatsAnEmptyJsonBodyLikeNoBody() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].categoryId").doesNotExist());
    }

    @Test
    void putsTheConfirmedScheduleInTheCategoryTheUserPicked() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"%s\"}".formatted(MY_CATEGORY_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].categoryId").value(MY_CATEGORY_ID.toString()));
    }

    /**
     * 쓸 수 없는 카테고리면 수락 자체가 실패하고 제안은 인박스에 남는다. 반쯤 만들어진 일정도, 일정
     * 없이 ACCEPTED로 굳은 제안도 남기지 않는다 — 사용자는 카테고리만 고쳐 다시 수락하면 된다.
     */
    @Test
    void refusesTheAcceptWhenThePickedCategoryIsNotTheUsersAndKeepsTheProposalPending() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"%s\"}".formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());

        assertThat(schedules.saved()).as("실패한 수락은 일정을 만들지 않는다").isEmpty();
        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(proposal.id().toString()));
    }

    /**
     * 반복 여부는 사용자가 수락을 판단하는 근거다. 응답에 없으면 앱은 "매주 반복"을 수락한 뒤에야 알
     * 수 있었다. 묶음 id와 잘림 신호도 함께 나가야 여러 건이 한 덩어리로 보인다.
     */
    @Test
    void showsTheRecurrenceAndTheGroupBeforeTheUserAccepts() throws Exception {
        UUID groupId = UUID.randomUUID();
        ScheduleDraft draft = new ScheduleDraft(
                "스터디",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(2),
                null,
                null,
                null,
                null,
                null,
                DraftRecurrence.WEEKLY,
                null,
                null,
                null);
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                groupId,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.8,
                true,
                "오늘부터 오후 4시 스터디 매주",
                List.of(),
                draft,
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proposedSchedule.recurrence").value("WEEKLY"))
                .andExpect(jsonPath("$[0].groupId").value(groupId.toString()))
                .andExpect(jsonPath("$[0].truncated").value(true));
    }

    /** 새 여정 제안은 코스를 날·시각·이름·장소로 내려보낸다. 시각이 없으면 비어 있고, 잘렸는지도 함께 간다. */
    @Test
    void showsTheCourseOfAnItineraryProposal() throws Exception {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-03T00:00:00+09:00");
        ScheduleDraft draft = new ScheduleDraft(
                "강릉",
                start,
                null,
                null,
                null,
                start.plusDays(2),
                true,
                null,
                null,
                null,
                DraftCategoryKind.ITINERARY,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new DraftCourse(
                        List.of(
                                new DraftCourseStop(
                                        java.time.LocalDate.of(2026, 10, 3),
                                        java.time.LocalTime.of(10, 0),
                                        "안목 카페",
                                        "안목"),
                                new DraftCourseStop(java.time.LocalDate.of(2026, 10, 4), null, "초당 순두부", null)),
                        true));
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "토요일부터 1박 2일 강릉",
                List.of(),
                draft,
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proposedSchedule.kind").value("ITINERARY"))
                .andExpect(jsonPath("$[0].proposedSchedule.courseTruncated").value(true))
                .andExpect(
                        jsonPath("$[0].proposedSchedule.courseStops.length()").value(2))
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops[0].day").value("2026-10-03"))
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops[0].time").value("10:00"))
                .andExpect(
                        jsonPath("$[0].proposedSchedule.courseStops[0].title").value("안목 카페"))
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops[0].location")
                        .value("안목"))
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops[1].time").doesNotExist())
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops[1].location")
                        .doesNotExist());
    }

    /** 여정이 아닌 제안의 코스는 빈 배열이고 잘리지 않았다. */
    @Test
    void leavesTheCourseEmptyForEveryOtherProposal() throws Exception {
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "내일 회의",
                List.of(),
                new ScheduleDraft(
                        "회의", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(jsonPath("$[0].proposedSchedule.courseStops").isEmpty())
                .andExpect(jsonPath("$[0].proposedSchedule.courseTruncated").value(false));
    }

    /**
     * 사진에서 만든 제안은 무엇을 보고 만들었는지를 함께 내려보내야 한다. 앱은 이 값으로 "원본 보기"를
     * 그리고, 실제 이미지는 자산 id로 따로 받아 간다.
     */
    @Test
    void showsWhichImagesTheProposalWasMadeFrom() throws Exception {
        Asset first = assets.save(image());
        Asset second = assets.save(image());
        proposals.save(fromImages(List.of(second.id(), first.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sourceAssets.length()").value(2))
                .andExpect(jsonPath("$[0].sourceAssets[0].id").value(second.id().toString()))
                .andExpect(jsonPath("$[0].sourceAssets[0].mimeType").value("image/jpeg"))
                .andExpect(jsonPath("$[0].sourceAssets[0].sizeBytes").value(2048))
                .andExpect(jsonPath("$[0].sourceAssets[0].type").value("IMAGE"))
                .andExpect(jsonPath("$[0].sourceAssets[1].id").value(first.id().toString()))
                .andExpect(jsonPath("$[0].sourceAssets[0].url").doesNotExist());
    }

    /** 텍스트만으로 만든 제안이다. 근거 목록은 비어 있을 뿐 응답 모양은 같다. */
    @Test
    void leavesTheSourceAssetsEmptyForATextOnlyProposal() throws Exception {
        proposals.save(pending());

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sourceAssets").isArray())
                .andExpect(jsonPath("$[0].sourceAssets.length()").value(0))
                .andExpect(jsonPath("$[0].originalMessage").value("내일 3시에 강남에서 미팅"));
    }

    /**
     * 업로드에서 시작한 근거가 수락 뒤에도 이어져야 한다. 여기서 끊기면 확정된 일정에서 원본 사진으로
     * 돌아갈 방법이 없어진다 — 이 기능이 존재하는 이유가 그것이다.
     */
    @Test
    void carriesTheSourceThroughTheAcceptIntoTheConfirmedSchedule() throws Exception {
        Asset asset = assets.save(image());
        ScheduleProposal proposal = proposals.save(fromImages(List.of(asset.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].sourceMessage").value("시간표 사진"))
                .andExpect(jsonPath("$.schedules[0].sourceAssets.length()").value(1))
                .andExpect(jsonPath("$.schedules[0].sourceAssets[0].id")
                        .value(asset.id().toString()));
    }

    /** 남의 자산 id가 링크에 남아 있어도 그 메타데이터가 새어 나가지 않는다. */
    @Test
    void doesNotShowAnAssetThatBelongsToSomeoneElse() throws Exception {
        Asset strangers = assets.save(new Asset(
                UUID.randomUUID(),
                UUID.randomUUID(),
                AssetType.IMAGE,
                "stranger/a.jpg",
                "image/jpeg",
                2048,
                AssetStatus.UPLOADED));
        proposals.save(fromImages(List.of(strangers.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sourceAssets.length()").value(0));
    }

    /**
     * <b>지금 사용자 폰에 깔린 빌드가 보내는 요청이다.</b> 단수 targetScheduleId 하나만 담고 있어도
     * 그대로 그 일정에 반영돼야 한다 — 이 필드를 지우면 이미 나가 있는 클라이언트의 변경 수락이
     * 전부 "대상을 모른다"로 거절된다.
     */
    @Test
    void stillAcceptsTheOldRequestThatCarriesASingleTargetScheduleId() throws Exception {
        Schedule target = schedules.save(confirmed("주간 회의"));
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(target.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleId\":\"%s\"}".formatted(target.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].id").value(target.id().toString()))
                .andExpect(jsonPath("$.failures.length()").value(0));

        assertThat(mutated).containsExactly(target.id());
    }

    /** 여러 개를 고르면 전부에 같은 명령이 적용된다. 응답에도 반영된 일정이 전부 실린다. */
    @Test
    void appliesTheProposalToEveryTargetTheRequestPicked() throws Exception {
        Schedule first = schedules.save(confirmed("월요일 회의"));
        Schedule second = schedules.save(confirmed("수요일 회의"));
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(first.id(), second.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\",\"%s\"]}".formatted(first.id(), second.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules.length()").value(2))
                .andExpect(jsonPath("$.schedules[0].id").value(first.id().toString()))
                .andExpect(jsonPath("$.schedules[1].id").value(second.id().toString()));

        assertThat(mutated).containsExactly(first.id(), second.id());
    }

    /**
     * <b>취소를 수락하면 그 일정은 이미 없다.</b> 수락 응답을 만들면서 방금 지운 것을 다시 읽으면
     * 404가 나고, 사용자는 일정이 사라진 화면에서 오류를 본다 — 성공한 요청이 실패로 보인다.
     */
    @Test
    void answersWithoutTheScheduleItJustCancelled() throws Exception {
        Schedule target = schedules.save(confirmed("워크샵"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.CANCEL, List.of(target.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules.length()").value(0))
                .andExpect(jsonPath("$.failures.length()").value(0));

        assertThat(mutated).containsExactly(target.id());
    }

    /** 둘 다 오면 복수 쪽을 쓴다. 새 앱이 옛 필드를 함께 채워 보내도 고른 것이 전부 반영된다. */
    @Test
    void prefersThePluralTargetsWhenBothFieldsAreSent() throws Exception {
        Schedule first = schedules.save(confirmed("월요일 회의"));
        Schedule second = schedules.save(confirmed("수요일 회의"));
        ScheduleProposal proposal = proposals.save(offering(ProposalType.CANCEL, List.of(first.id(), second.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleId\":\"%s\",\"targetScheduleIds\":[\"%s\",\"%s\"]}"
                                .formatted(first.id(), first.id(), second.id())))
                .andExpect(status().isOk());

        assertThat(mutated).containsExactly(first.id(), second.id());
    }

    /**
     * 대상이 여럿인 제안도 옛 필드를 채워 내려보낸다. 지금 깔린 앱이 그 필드를 읽으므로 첫 대상이
     * 들어가고, 새 앱은 targetScheduleIds로 전부 본다.
     */
    @Test
    void showsEveryTargetWhileStillFillingTheOldSingularField() throws Exception {
        Schedule first = schedules.save(confirmed("월요일 회의"));
        Schedule second = schedules.save(confirmed("수요일 회의"));
        proposals.save(targeting(ProposalType.UPDATE, List.of(first.id(), second.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetScheduleIds.length()").value(2))
                .andExpect(
                        jsonPath("$[0].targetScheduleIds[0]").value(first.id().toString()))
                .andExpect(
                        jsonPath("$[0].targetScheduleIds[1]").value(second.id().toString()))
                .andExpect(jsonPath("$[0].targetScheduleId").value(first.id().toString()));
    }

    /** 생성 제안에는 가리킬 것이 없다. 빈 배열이고 옛 필드는 비어 있다. */
    @Test
    void leavesTheTargetsEmptyForACreateProposal() throws Exception {
        proposals.save(pending());

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetScheduleIds").isArray())
                .andExpect(jsonPath("$[0].targetScheduleIds.length()").value(0))
                .andExpect(jsonPath("$[0].targetScheduleId").doesNotExist());
    }

    /**
     * <b>무엇을 추가하는지 보여주지 못하면 수락이 수락이 아니다.</b> 이 칸이 없을 때 앱은 "하위 작업을
     * 추가할까요"라고만 묻고 내용을 그리지 못했다.
     */
    @Test
    void showsWhichStepsTheProposalWouldAdd() throws Exception {
        Schedule target = schedules.save(confirmed("제안서 내기"));
        proposals.save(addingSteps(target.id(), List.of("자료 모으기", "초안 쓰기", "검토 받기")));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("ADD_STEPS"))
                .andExpect(jsonPath("$[0].proposedSteps.length()").value(3))
                .andExpect(jsonPath("$[0].proposedSteps[0]").value("자료 모으기"))
                .andExpect(jsonPath("$[0].proposedSteps[2]").value("검토 받기"))
                .andExpect(
                        jsonPath("$[0].targetScheduleIds[0]").value(target.id().toString()));
    }

    /** 하위 작업을 채우지 않는 조치에서는 빈 배열이다. null이 아니다 — 앱이 매번 가려 읽게 된다. */
    @Test
    void leavesTheStepsEmptyForEveryOtherProposal() throws Exception {
        proposals.save(pending());

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proposedSteps").isArray())
                .andExpect(jsonPath("$[0].proposedSteps.length()").value(0));
    }

    /** 사용자가 "추가하기"를 눌렀을 때 실제로 얹히는가. */
    @Test
    void addsTheStepsWhenTheUserAcceptsThem() throws Exception {
        Schedule target = schedules.save(confirmed("제안서 내기"));
        ScheduleProposal proposal = proposals.save(addingSteps(target.id(), List.of("자료 모으기", "초안 쓰기")));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failures.length()").value(0));
    }

    /** 무시도 되어야 한다. 버릴 길이 없으면 카드가 인박스에 영영 남는다. */
    @Test
    void letsTheUserThrowTheStepsAway() throws Exception {
        Schedule target = schedules.save(confirmed("제안서 내기"));
        ScheduleProposal proposal = proposals.save(addingSteps(target.id(), List.of("자료 모으기", "초안 쓰기")));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/reject", proposal.id()))
                .andExpect(status().isNoContent());
    }

    /**
     * 못 찾은 제안은 <b>까닭과 비슷한 일정</b>을 싣는다. 비슷한 일정의 원소는 고를 후보와 같은 모양이고, 반복
     * 여부와 종류가 함께 간다 — 앱은 할 일이 아닌 일정을 흐리게 그린다.
     */
    @Test
    void showsWhyTheTargetWasNotFoundAndTheClosestSchedules() throws Exception {
        Schedule weekly = schedules.save(confirmed("필라테스", todoCategory.id(), ScheduleRecurrence.WEEKLY));
        Schedule plain = schedules.save(confirmed("요가"));
        proposals.save(
                notFound(ProposalType.UPDATE, TargetNotFoundReason.NO_CLOSE_MATCH, List.of(weekly.id(), plain.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reviewReason").value("TARGET_NOT_FOUND"))
                .andExpect(jsonPath("$[0].notFoundReason").value("NO_CLOSE_MATCH"))
                .andExpect(jsonPath("$[0].targetCandidates.length()").value(0))
                .andExpect(jsonPath("$[0].weakCandidates.length()").value(2))
                .andExpect(
                        jsonPath("$[0].weakCandidates[0].id").value(weekly.id().toString()))
                .andExpect(jsonPath("$[0].weakCandidates[0].title").value("필라테스"))
                .andExpect(jsonPath("$[0].weakCandidates[0].recurring").value(true))
                .andExpect(jsonPath("$[0].weakCandidates[0].categoryKind").value("TODO"))
                .andExpect(jsonPath("$[0].weakCandidates[1].recurring").value(false))
                .andExpect(jsonPath("$[0].weakCandidates[1].categoryKind").doesNotExist())
                .andExpect(jsonPath("$[0].targetRecurring").value(false));
    }

    /** 말한 날에는 없고 가까운 날에서 찾은 비슷한 일정이면 그렇다고 싣는다. 옛 제안과 그 밖의 제안은 거짓이다. */
    @Test
    void saysWhenTheCloseSchedulesCameFromAWiderRange() throws Exception {
        Schedule dayAfter = schedules.save(confirmed("발표 준비"));
        ScheduleProposal widened =
                notFound(ProposalType.UPDATE, TargetNotFoundReason.NO_CLOSE_MATCH, List.of(dayAfter.id()));
        proposals.save(widened.withTargetSearch(new TargetSearch(
                widened.targetSearch().reference(),
                InterpretationOrigin.direct(),
                TargetNotFoundReason.NO_CLOSE_MATCH,
                List.of(dayAfter.id()),
                true)));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].notFoundReason").value("NO_CLOSE_MATCH"))
                .andExpect(jsonPath("$[0].searchWidened").value(true))
                .andExpect(jsonPath("$[0].weakCandidates[0].id")
                        .value(dayAfter.id().toString()));
    }

    /** 검색어가 공휴일·가져온 일정을 가리켰으면 그것을 싣는다. 그 밖에는 비어 있다. */
    @Test
    void showsTheBlockedScheduleTheQueryNamed() throws Exception {
        ScheduleProposal missed = notFound(ProposalType.CANCEL, TargetNotFoundReason.NOTHING_THERE, List.of());
        proposals.save(missed.withTargetSearch(new TargetSearch(
                missed.targetSearch().reference(),
                InterpretationOrigin.direct(),
                TargetNotFoundReason.NOTHING_THERE,
                List.of(),
                false,
                BlockedMatch.imported("강남 헤어살롱", "네이버 예약"))));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].blockedMatch.kind").value("IMPORTED"))
                .andExpect(jsonPath("$[0].blockedMatch.title").value("강남 헤어살롱"))
                .andExpect(jsonPath("$[0].blockedMatch.provider").value("네이버 예약"));
    }

    @Test
    void leavesSearchWidenedFalseForAnOrdinaryMiss() throws Exception {
        proposals.save(notFound(ProposalType.UPDATE, TargetNotFoundReason.NOTHING_THERE, List.of()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].searchWidened").value(false))
                .andExpect(jsonPath("$[0].blockedMatch").doesNotExist());
    }

    /** 해낸 할 일(회차가 하나뿐인 할 일에 완료 기록이 있음)은 후보 원소에 completed로 표시한다. */
    @Test
    void marksACompletedTodoAmongTheCandidates() throws Exception {
        ScheduleCategory todo = scheduleCategories.save(
                ScheduleCategory.createUserCategory(USER_ID, "할 일", "#22C55E", CategoryType.TODO, 1));
        Schedule done = schedules.save(confirmed("보고서 제출", todo.id(), ScheduleRecurrence.NONE));
        Schedule open = schedules.save(confirmed("보고서 검토", todo.id(), ScheduleRecurrence.NONE));
        Schedule plain = schedules.save(confirmed("보고서 회의"));
        completions.complete(done.id(), START_AT.toLocalDate(), NOW);
        completions.complete(plain.id(), START_AT.toLocalDate(), NOW);
        proposals.save(offering(ProposalType.UPDATE, List.of(done.id(), open.id(), plain.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetCandidates[0].completed").value(true))
                .andExpect(jsonPath("$[0].targetCandidates[1].completed").value(false))
                .andExpect(jsonPath("$[0].targetCandidates[2].completed").value(false));
    }

    /** 새 앱이 청했고 그사이 대상이 옮겨졌으면 409 TARGET_CHANGED와 무엇이 어떻게 바뀌었는지를 싣는다. */
    @Test
    void answersTargetChangedWithTheDetailsWhenTheAppAsksToCheck() throws Exception {
        Schedule meeting = schedules.save(confirmed("회의"));
        ScheduleProposal proposal = targeting(ProposalType.UPDATE, List.of(meeting.id()));
        proposals.save(proposal.withTargetSearch(new TargetSearch(
                null,
                null,
                null,
                List.of(),
                false,
                null,
                Map.of(meeting.id(), new TargetSnapshot(START_AT.minusHours(1), START_AT, false)))));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkStale\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TARGET_CHANGED"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(
                        jsonPath("$.details[0].scheduleId").value(meeting.id().toString()))
                .andExpect(jsonPath("$.details[0].before.startAt").value("2026-09-01T08:00:00Z"))
                .andExpect(jsonPath("$.details[0].before.allDay").value(false))
                .andExpect(jsonPath("$.details[0].now.startAt").value("2026-09-01T09:00:00Z"))
                .andExpect(jsonPath("$.details[0].now.endAt").value("2026-09-01T10:00:00Z"));
        assertThat(mutated).isEmpty();

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkStale\":false}"))
                .andExpect(status().isOk());
        assertThat(mutated).containsExactly(meeting.id());
    }

    /**
     * 반복 대상의 회차는 찾을 때 고정한다. 목록은 그 날짜를 싣고(읽을 때마다 다시 세지 않는다), 수락 본문이 다른 날짜를 보내면
     * 409 OCCURRENCE_MISMATCH이고 아무것도 반영되지 않는다.
     */
    @Test
    void pinsTheOccurrenceAndRefusesADifferentDate() throws Exception {
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        java.time.LocalDate pinned = java.time.LocalDate.of(2026, 9, 29);
        ScheduleProposal proposal = targeting(ProposalType.CANCEL, List.of(weekly.id()));
        proposals.save(proposal.withTargetSearch(new TargetSearch(
                null,
                null,
                null,
                List.of(),
                false,
                null,
                Map.of(
                        weekly.id(),
                        new TargetSnapshot(
                                START_AT,
                                START_AT.plusHours(1),
                                false,
                                pinned,
                                START_AT.plusWeeks(4),
                                START_AT.plusWeeks(4).plusHours(1),
                                false)))));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetRecurring").value(true))
                .andExpect(jsonPath("$[0].occurrenceScope").value("THIS"))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-09-29"));
        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"occurrenceScope\":\"THIS\",\"occurrenceDates\":{\"" + weekly.id()
                                + "\":\"2026-10-06\"}}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OCCURRENCE_MISMATCH"));
        assertThat(mutated).isEmpty();
    }

    /** 옛 앱은 checkStale을 보내지 않는다. 옮겨졌어도 지금처럼 반영되고, 오류 본문에 details가 붙지도 않는다. */
    @Test
    void appliesAsBeforeForAnOldAppThatSendsNoCheck() throws Exception {
        Schedule meeting = schedules.save(confirmed("회의"));
        ScheduleProposal proposal = targeting(ProposalType.UPDATE, List.of(meeting.id()));
        proposals.save(proposal.withTargetSearch(new TargetSearch(
                null,
                null,
                null,
                List.of(),
                false,
                null,
                Map.of(meeting.id(), new TargetSnapshot(START_AT.minusHours(1), START_AT, false)))));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_RESOLVED"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    /**
     * 취소를 수락하면 되돌릴 기한이 실리고, 되돌리면 지운 일정이 새 id로 돌아온다. 되돌린 제안은 옛 앱이 모르는
     * REVERTED 대신 REJECTED + revertedAt으로 나간다.
     */
    @Test
    void undoesAnAcceptedCancelAndShowsItAsRevertedWithoutANewStatus() throws Exception {
        Schedule meeting = schedules.save(confirmed("주간 회의"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.CANCEL, List.of(meeting.id())));
        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v1/schedule-proposals").param("status", "ACCEPTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$[0].undoableUntil").value("2026-09-07T00:00:00Z"))
                .andExpect(jsonPath("$[0].revertedAt").doesNotExist());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/undo", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules.length()").value(1))
                .andExpect(jsonPath("$.schedules[0].title").value("주간 회의"))
                .andExpect(jsonPath("$.schedules[0].id")
                        .value(org.hamcrest.Matchers.not(meeting.id().toString())));

        mockMvc.perform(get("/v1/schedule-proposals").param("status", "REVERTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("REJECTED"))
                .andExpect(jsonPath("$[0].revertedAt").value("2026-08-31T00:00:00Z"))
                .andExpect(jsonPath("$[0].undoableUntil").doesNotExist());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/undo", proposal.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REVERTED"));
    }

    /**
     * 대화에서 고쳐 말해 고친 제안이 생긴 옛 제안({@code CORRECTED})은 대기가 아니다 — 수락도 무시도 다른 끝난 상태와 같은 409이고, 대기
     * 목록에 나오지 않는다. 상태를 물으면 고친 제안의 id와 함께 나온다.
     */
    @Test
    void treatsACorrectedProposalAsResolved() throws Exception {
        ScheduleProposal old = proposals.save(pending());
        ScheduleProposal fresh = proposals.save(pending());
        proposals.markCorrected(old.id(), USER_ID, fresh.id());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", old.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_RESOLVED"));
        mockMvc.perform(post("/v1/schedule-proposals/{id}/reject", old.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_RESOLVED"));
        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(fresh.id().toString()));
        mockMvc.perform(get("/v1/schedule-proposals").param("status", "CORRECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("CORRECTED"))
                .andExpect(jsonPath("$[0].correctedById").value(fresh.id().toString()));
    }

    @Test
    void refusesToUndoWhatWasNotAnAppliedCancel() throws Exception {
        ScheduleProposal waiting = proposals.save(targeting(ProposalType.CANCEL, List.of(UUID.randomUUID())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/undo", waiting.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_UNDOABLE"));
        mockMvc.perform(post("/v1/schedule-proposals/{id}/undo", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void refusesToUndoAfterTheWindow() throws Exception {
        ScheduleProposal expired = proposals.save(accepted(targeting(ProposalType.CANCEL, List.of(UUID.randomUUID())))
                .withUndo(
                        UndoRecord.of(List.of(new CancelledSchedule(UUID.randomUUID(), "copy")), NOW.minusSeconds(1))));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/undo", expired.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("UNDO_EXPIRED"));
    }

    /** 되돌리기 기한은 반영된 취소에만 싣는다. 대기 중인 취소와 다른 조치에는 없다. */
    @Test
    void leavesTheUndoWindowOutOfEverythingElse() throws Exception {
        proposals.save(targeting(ProposalType.CANCEL, List.of(UUID.randomUUID())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].undoableUntil").doesNotExist())
                .andExpect(jsonPath("$[0].revertedAt").doesNotExist());
    }

    /** 잘린 "전부" 취소는 남은 수를 싣고, 이어서 불러오면 다음 묶음이 새 대기 제안으로 온다. */
    @Test
    void continuesATruncatedCancelWithTheNextBatch() throws Exception {
        List<Schedule> week = java.util.stream.IntStream.range(0, 7)
                .mapToObj(hour -> schedules.save(confirmed("회의 " + hour)))
                .toList();
        findable = week.stream()
                .map(schedule -> new ScheduleTargetCandidate(
                        schedule.id(),
                        schedule.title(),
                        null,
                        schedule.startAt(),
                        InterpretationOrigin.direct(),
                        false))
                .toList();
        ScheduleProposal first = proposals.save(truncatedCancel(week.subList(0, 5), 2));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].remainingCount").value(2));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/continue", first.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id")
                        .value(org.hamcrest.Matchers.not(first.id().toString())))
                .andExpect(jsonPath("$.type").value("CANCEL"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.reviewReason").value("AUTOMATION_MODE"))
                .andExpect(jsonPath("$.targetScheduleIds.length()").value(2))
                .andExpect(jsonPath("$.targetScheduleIds[0]")
                        .value(week.get(5).id().toString()))
                .andExpect(jsonPath("$.groupId").isNotEmpty())
                .andExpect(jsonPath("$.remainingCount").doesNotExist());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/continue", first.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTHING_LEFT"));
    }

    @Test
    void refusesToContinueWhatIsNotACancel() throws Exception {
        ScheduleProposal update = proposals.save(targeting(ProposalType.UPDATE, List.of(UUID.randomUUID())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/continue", update.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_CONTINUABLE"));
    }

    private static ScheduleProposal truncatedCancel(List<Schedule> shown, int remaining) {
        ScheduleReference thisWeek = new ScheduleReference(
                ReferenceScope.ALL, null, START_AT.minusDays(1), START_AT.plusDays(6), null, null);
        return targeting(ProposalType.CANCEL, shown.stream().map(Schedule::id).toList())
                .withTargetSearch(new TargetSearch(
                        thisWeek, InterpretationOrigin.direct(), null, List.of(), false, null, Map.of(), remaining));
    }

    private static ScheduleProposal accepted(ScheduleProposal pending) {
        return pending.accepted();
    }

    /**
     * 반복 계열 후보는 계열의 첫 회차가 아니라 가리킨 회차의 시각으로 싣는다. 기간을 말했으면 그 안의 첫 회차,
     * 아니면 지금 이후 다음 회차다. 길이는 계열과 같다.
     */
    @Test
    void showsTheOccurrenceARecurringCandidateMatched() throws Exception {
        // START_AT(2026-09-01, 화요일)에 시작한 매주 회의. NOW는 2026-08-31이라 지금 이후 첫 회차는 첫 회차 그대로다.
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        Schedule birthday = schedules.save(Schedule.createFromInterpretation(
                USER_ID,
                new NewSchedule(
                        "엄마 생신",
                        null,
                        OffsetDateTime.parse("2026-02-09T00:00:00+09:00"),
                        OffsetDateTime.parse("2026-02-10T00:00:00+09:00"),
                        true,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.YEARLY,
                        null),
                UUID.randomUUID(),
                ScheduleOrigin.none()));
        ScheduleProposal ranged =
                notFound(ProposalType.UPDATE, TargetNotFoundReason.NO_CLOSE_MATCH, List.of(weekly.id()));
        proposals.save(ranged.withTargetSearch(new TargetSearch(
                new ScheduleReference(
                        ReferenceScope.ONE,
                        "회의",
                        OffsetDateTime.parse("2026-09-14T00:00:00Z"),
                        OffsetDateTime.parse("2026-09-21T00:00:00Z"),
                        null,
                        null),
                InterpretationOrigin.direct(),
                TargetNotFoundReason.NO_CLOSE_MATCH,
                List.of(weekly.id()))));
        ScheduleProposal undated =
                notFound(ProposalType.CANCEL, TargetNotFoundReason.NO_CLOSE_MATCH, List.of(birthday.id()));
        proposals.save(undated.withTargetSearch(new TargetSearch(
                new ScheduleReference(ReferenceScope.ONE, "생신", null, null, null, null),
                InterpretationOrigin.direct(),
                TargetNotFoundReason.NO_CLOSE_MATCH,
                List.of(birthday.id()))));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].weakCandidates[0].startAt")
                        .value("2026-09-15T09:00:00Z"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].weakCandidates[0].endAt")
                        .value("2026-09-15T10:00:00Z"))
                .andExpect(jsonPath("$[?(@.type == 'CANCEL')].weakCandidates[0].startAt")
                        .value("2027-02-09T00:00:00+09:00"))
                .andExpect(jsonPath("$[?(@.type == 'CANCEL')].weakCandidates[0].endAt")
                        .value("2027-02-10T00:00:00+09:00"));
    }

    /** 까닭은 못 찾았을 때만 싣는다. 고를 후보가 있는 제안에서는 비어 있다. */
    @Test
    void leavesTheReasonOutWhenTheTargetWasNotMissing() throws Exception {
        Schedule candidate = schedules.save(confirmed("회의"));
        proposals.save(offering(ProposalType.UPDATE, List.of(candidate.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].notFoundReason").doesNotExist())
                .andExpect(jsonPath("$[0].weakCandidates.length()").value(0))
                .andExpect(jsonPath("$[0].targetCandidates[0].recurring").value(false));
    }

    /** 정해진 대상이 반복 계열이면 알린다. 바꾸면 모든 회차가 함께 바뀐다. */
    @Test
    void marksAProposalWhoseTargetIsARecurringSeries() throws Exception {
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        proposals.save(targeting(ProposalType.CANCEL, List.of(weekly.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetRecurring").value(true));
    }

    /**
     * 함께 편집하는 일정을 분석한 제안도 대상 정보를 싣는다 — 대상은 부른 사람이 볼 수 있는 일정(소유 + 함께하는 것)에서 찾는다.
     * 함께하지 않는 남의 일정은 싣지 않는다(아래 시험).
     */
    @Test
    void marksARecurringTargetTheCallerEditsWithTheOwner() throws Exception {
        UUID ownerId = UUID.randomUUID();
        Schedule shared = schedules.save(owned(ownerId, "주간 헬스"));
        members.join(shared.id(), USER_ID, ScheduleRole.EDITOR);
        proposals.save(targeting(ProposalType.UPDATE, List.of(shared.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetRecurring").value(true))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-09-01"));
    }

    @Test
    void leavesOutAScheduleTheCallerDoesNotShare() throws Exception {
        Schedule stranger = schedules.save(owned(UUID.randomUUID(), "남의 회의"));
        proposals.save(targeting(ProposalType.UPDATE, List.of(stranger.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].targetRecurring").value(false));
    }

    private static Schedule owned(UUID ownerId, String title) {
        return Schedule.createFromInterpretation(
                ownerId,
                new NewSchedule(
                        title,
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null),
                UUID.randomUUID(),
                ScheduleOrigin.none());
    }

    /**
     * 반복 계열을 가리킨 제안은 이번 회차만인지 전부인지와 그 회차의 날짜를 싣는다(3-7). 말하지 않았으면 이번 회차만이다.
     * NOW(8/31) 이후 첫 회차는 9/1이다.
     */
    @Test
    void saysWhichOccurrenceOfARecurringTargetIsMeant() throws Exception {
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        proposals.save(targeting(ProposalType.CANCEL, List.of(weekly.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].occurrenceScope").value("THIS"))
                .andExpect(jsonPath("$[0].occurrenceDate").value("2026-09-01"));
    }

    @Test
    void carriesAnAllOccurrencesScopeTheModelSaid() throws Exception {
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        proposals.save(targeting(ProposalType.CANCEL, List.of(weekly.id()))
                .withTargetSearch(new TargetSearch(
                        new ScheduleReference(
                                ReferenceScope.ONE,
                                "주간 회의",
                                null,
                                null,
                                null,
                                null,
                                null,
                                com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope.ALL),
                        InterpretationOrigin.direct(),
                        null,
                        List.of())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].occurrenceScope").value("ALL"));
    }

    /**
     * 대기 중인 변경은 대상마다 반영하면 어떻게 되는지(targetAfter)를 싣는다 — 반복이 아니면 범위 없이 하나, 반복 계열이면 모든 회차와
     * 이번 회차만 둘이고 가리킨 회차(9/1)의 날짜가 키다. 취소에는 없다.
     */
    @Test
    void showsWhatEachTargetBecomesForEachScope() throws Exception {
        Schedule once = schedules.save(confirmed("회의"));
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        proposals.save(targeting(ProposalType.UPDATE, List.of(once.id(), weekly.id())));
        proposals.save(targeting(ProposalType.CANCEL, List.of(once.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'CANCEL')].targetAfter[*]").isEmpty())
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter.length()")
                        .value(3))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[0].scheduleId")
                        .value(once.id().toString()))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[0].occurrenceScope")
                        .value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[0].startAt")
                        .value("2026-09-01T09:00:00Z"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[0].endAt")
                        .value("2026-09-01T10:00:00Z"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[0].allDay")
                        .value(false))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[1].scheduleId")
                        .value(weekly.id().toString()))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[1].occurrenceScope")
                        .value("ALL"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[1].occurrenceDate")
                        .value("2026-09-01"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[2].occurrenceScope")
                        .value("THIS"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[2].occurrenceDate")
                        .value("2026-09-01"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].targetAfter[2].startAt")
                        .value("2026-09-01T09:00:00Z"));
    }

    /**
     * 변경이 대상에서 애매해 물은 제안은 까닭(changeUnclearReason)을 싣는다. 반복 계열에 날짜를 못 박았으면 모델이 전부라고 읽었어도
     * 카드의 기본 범위는 이번 회차만이다 — 범위 없이 수락하면 그렇게 반영된다. 다른 까닭의 제안에는 없다.
     */
    @Test
    void saysWhyAChangeWasUnclearAndDefaultsAFixedSeriesDateToThisOccurrence() throws Exception {
        Schedule weekly = schedules.save(confirmed("주간 회의", null, ScheduleRecurrence.WEEKLY));
        ScheduleProposal unclear = targeting(ProposalType.UPDATE, List.of(weekly.id()));
        proposals.save(ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(weekly.id()),
                        List.of(),
                        ProposalReviewReason.CHANGE_UNCLEAR,
                        0.9,
                        false,
                        "주간 회의 전부 10월 5일로",
                        List.of(),
                        unclear.proposedSchedule(),
                        InterpretationTrace.unknown())
                .withTargetSearch(new TargetSearch(
                                new ScheduleReference(
                                        ReferenceScope.ONE,
                                        "주간 회의",
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope.ALL),
                                InterpretationOrigin.direct(),
                                null,
                                List.of())
                        .withChangeUnclear(
                                com.jaeychoi.omnime.domain.interpretation.proposal.ChangeUnclearReason
                                        .SERIES_DATE_FIXED)));
        proposals.save(targeting(ProposalType.CANCEL, List.of(weekly.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].reviewReason").value("CHANGE_UNCLEAR"))
                .andExpect(
                        jsonPath("$[?(@.type == 'UPDATE')].changeUnclearReason").value("SERIES_DATE_FIXED"))
                .andExpect(jsonPath("$[?(@.type == 'UPDATE')].occurrenceScope").value("THIS"))
                .andExpect(jsonPath("$[?(@.type == 'CANCEL')].changeUnclearReason")
                        .value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())));
    }

    @Test
    void leavesTheOccurrenceOutForAOneOffTarget() throws Exception {
        Schedule once = schedules.save(confirmed("회의"));
        proposals.save(targeting(ProposalType.CANCEL, List.of(once.id())));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].occurrenceScope").doesNotExist())
                .andExpect(jsonPath("$[0].occurrenceDate").doesNotExist());
    }

    /** 변경의 새 칸(3-3·3-6)이 응답에 실린다. 변경의 종류는 categoryId가 아니라 newCategoryId다. */
    @Test
    void showsTheMinuteShiftTheNewTitleTheCategoryAndHowTheTargetWasPicked() throws Exception {
        Schedule target = schedules.save(confirmed("치과"));
        UUID exercise = UUID.randomUUID();
        ScheduleDraft draft = new ScheduleDraft(
                "치과", null, null, null, null, null, null, null, null, exercise, null, null, null, null, null, -15,
                "스케일링", null);
        ScheduleDraft missed = draft.withCategory(null, "수영");
        proposals.save(ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(target.id()),
                        List.of(),
                        ProposalReviewReason.AUTOMATION_MODE,
                        0.9,
                        false,
                        "방금 만든 거 스케일링으로 바꾸고 15분 당겨줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .withTargetSearch(new TargetSearch(
                        new ScheduleReference(ReferenceScope.ONE, null, null, null, null, null, true, null),
                        InterpretationOrigin.direct(),
                        null,
                        List.of(),
                        false,
                        null,
                        Map.of(),
                        0,
                        com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy.RECENT_AI)));
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.UPDATE,
                List.of(target.id()),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "치과 수영으로 옮겨줘",
                List.of(),
                missed,
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.targetPickedBy == 'RECENT_AI')].proposedSchedule.timeShiftMinutes")
                        .value(-15))
                .andExpect(jsonPath("$[?(@.targetPickedBy == 'RECENT_AI')].proposedSchedule.newTitle")
                        .value("스케일링"))
                .andExpect(jsonPath("$[?(@.targetPickedBy == 'RECENT_AI')].proposedSchedule.newCategoryId")
                        .value(exercise.toString()))
                .andExpect(jsonPath("$[?(@.targetPickedBy == 'RECENT_AI')].proposedSchedule.title")
                        .value("치과"))
                .andExpect(jsonPath("$[?(@.categoryNotFound == '수영')].proposedSchedule.newCategoryId")
                        .value(org.hamcrest.Matchers.contains(org.hamcrest.Matchers.nullValue())));
    }

    /** 다시 보낸 요청에서 나온 제안은 보탠 설명을 원문과 갈라 싣는다. */
    @Test
    void separatesTheUsersCorrectionFromTheOriginalMessage() throws Exception {
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                UserCorrection.appendTo("발표 준비에 팀원 미팅 넣어줘", "내일 있는 일정이야"),
                List.of(),
                new ScheduleDraft(
                        "회의", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].originalMessage").value("발표 준비에 팀원 미팅 넣어줘"))
                .andExpect(jsonPath("$[0].userCorrection").value("내일 있는 일정이야"))
                .andExpect(jsonPath("$[0].hint").value("내일 있는 일정이야"));
    }

    /** 처음 보낸 요청에서 나온 제안에는 보탠 설명이 없다. */
    @Test
    void leavesTheCorrectionEmptyForAFirstRequest() throws Exception {
        proposals.save(pending());

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userCorrection").doesNotExist());
    }

    /** 서버가 정하지 못한 제안은 검색에서 고른 내 일정도 받는다. */
    @Test
    void acceptsAScheduleTheUserFoundOutsideTheOffer() throws Exception {
        Schedule searched = schedules.save(confirmed("필라테스"));
        ScheduleProposal proposal =
                proposals.save(notFound(ProposalType.UPDATE, TargetNotFoundReason.NOTHING_THERE, List.of()));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\"]}".formatted(searched.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].id").value(searched.id().toString()));

        assertThat(mutated).containsExactly(searched.id());
    }

    /** "그거"로 가리켜 서버가 최근 기록에서 짚은 대상은 사용자가 다른 일정으로 바꿔 수락할 수 있다. */
    @Test
    void replacesARecentPickWithTheScheduleTheUserChose() throws Exception {
        Schedule recent = schedules.save(confirmed("방금 만든 회의"));
        Schedule chosen = schedules.save(confirmed("실제 회의"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.UPDATE, List.of(recent.id()))
                .withTargetSearch(new TargetSearch(
                        null,
                        InterpretationOrigin.direct(),
                        null,
                        List.of(),
                        false,
                        null,
                        Map.of(),
                        0,
                        com.jaeychoi.omnime.domain.interpretation.proposal.TargetPickedBy.RECENT_EDIT)));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\"]}".formatted(chosen.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedules[0].id").value(chosen.id().toString()));

        assertThat(mutated).containsExactly(chosen.id());
    }

    /** 조건으로 찾아 서버가 정한 대상은 지금처럼 바꿀 수 없다. */
    @Test
    void refusesToReplaceATargetTheServerFoundByItsConditions() throws Exception {
        Schedule found = schedules.save(confirmed("회의"));
        Schedule other = schedules.save(confirmed("다른 회의"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.UPDATE, List.of(found.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\"]}".formatted(other.id())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TARGET_ALREADY_CHOSEN"));

        assertThat(mutated).isEmpty();
    }

    /** 남의 일정이나 없는 일정은 그대로 409다. */
    @Test
    void refusesAScheduleThatIsNotTheUsers() throws Exception {
        ScheduleProposal proposal =
                proposals.save(notFound(ProposalType.CANCEL, TargetNotFoundReason.NOTHING_THERE, List.of()));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\"]}".formatted(UUID.randomUUID())))
                .andExpect(status().isConflict());

        assertThat(mutated).isEmpty();
    }

    /** 하위 작업을 할 일이 아닌 일정에 넣으려 하면 까닭이 분명한 422다. 앱은 종류를 바꾼 뒤 다시 수락한다. */
    @Test
    void refusesToPutStepsIntoAScheduleThatIsNotATodo() throws Exception {
        Schedule todo = schedules.save(confirmed("발표 준비"));
        ScheduleProposal proposal =
                proposals.save(notFound(ProposalType.ADD_STEPS, TargetNotFoundReason.NOT_A_TODO, List.of(todo.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetScheduleIds\":[\"%s\"]}".formatted(todo.id())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.code").value("TARGET_NOT_A_TODO"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        assertThat(mutated).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 찾다가 고장 난 제안을 같은 조건으로 다시 찾고, 갱신된 제안을 목록과 같은 모양으로 돌려준다. */
    @Test
    void searchesTheTargetAgainAndAnswersWithTheUpdatedProposal() throws Exception {
        Schedule meeting = schedules.save(confirmed("회의"));
        findable = List.of(new ScheduleTargetCandidate(
                meeting.id(), "회의", null, meeting.startAt(), InterpretationOrigin.direct(), false));
        ScheduleProposal proposal =
                proposals.save(notFound(ProposalType.UPDATE, TargetNotFoundReason.LOOKUP_FAILED, List.of()));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/resolve-target", proposal.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(proposal.id().toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.targetScheduleIds[0]").value(meeting.id().toString()))
                .andExpect(jsonPath("$.reviewReason").value("AUTOMATION_MODE"))
                .andExpect(jsonPath("$.notFoundReason").doesNotExist())
                .andExpect(jsonPath("$.weakCandidates.length()").value(0));

        assertThat(mutated).as("다시 찾기는 반영하지 않는다").isEmpty();
    }

    /** 서버가 이미 정한 제안은 다시 찾지 않는다. */
    @Test
    void refusesToSearchAgainWhenTheTargetIsAlreadyDecided() throws Exception {
        Schedule target = schedules.save(confirmed("회의"));
        ScheduleProposal proposal = proposals.save(targeting(ProposalType.UPDATE, List.of(target.id())));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/resolve-target", proposal.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TARGET_ALREADY_CHOSEN"));
    }

    @Test
    void refusesToSearchAgainOnceTheProposalIsResolved() throws Exception {
        ScheduleProposal proposal =
                proposals.save(notFound(ProposalType.UPDATE, TargetNotFoundReason.LOOKUP_FAILED, List.of())
                        .rejected());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/resolve-target", proposal.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROPOSAL_ALREADY_RESOLVED"));
    }

    /** 조건을 남기기 전의 제안은 다시 찾을 재료가 없다. */
    @Test
    void refusesToSearchAgainWithoutAStoredCondition() throws Exception {
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of()));

        mockMvc.perform(post("/v1/schedule-proposals/{id}/resolve-target", proposal.id()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SEARCHABLE"));
    }

    @Test
    void hidesAnotherUsersProposalFromTheSearchAgain() throws Exception {
        mockMvc.perform(post("/v1/schedule-proposals/{id}/resolve-target", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    /** 대상을 못 찾은 제안. 다시 찾을 조건(검색어 없이 그날)과 까닭, 비슷한 일정을 든다. */
    private static ScheduleProposal notFound(ProposalType type, TargetNotFoundReason reason, List<UUID> weak) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                type == ProposalType.UPDATE ? START_AT.plusHours(2) : null,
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
                null,
                null,
                null);
        ScheduleReference reference = new ScheduleReference(
                ReferenceScope.ONE, null, START_AT.minusHours(9), START_AT.plusHours(15), null, null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        type,
                        List.of(),
                        List.of(),
                        ProposalReviewReason.TARGET_NOT_FOUND,
                        0.9,
                        false,
                        "회의 4시로 미뤄줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown(),
                        type.touchesSteps() ? List.of("팀원 미팅") : List.of(),
                        StepEdits.none(),
                        null,
                        0)
                .withTargetSearch(new TargetSearch(reference, InterpretationOrigin.direct(), reason, weak));
    }

    private Schedule confirmed(String title, UUID categoryId, ScheduleRecurrence recurrence) {
        return Schedule.createFromInterpretation(
                USER_ID,
                new NewSchedule(
                        title,
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        categoryId,
                        List.of(),
                        recurrence,
                        null),
                UUID.randomUUID(),
                ScheduleOrigin.none());
    }

    /** 다시 찾기의 조건에 검색어가 없어 잴 일이 없다. 불리면 시험이 틀린 것이다. */
    private static final class NoEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "none";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("검색어 없는 조건은 임베딩을 부르지 않는다");
        }
    }

    /** 하위 작업을 채우는 제안. 초안은 비어 있고 채울 것은 제안이 들고 있다. */
    private static ScheduleProposal addingSteps(UUID targetScheduleId, List<String> steps) {
        return new ScheduleProposal(
                UuidV7.generate(),
                USER_ID,
                null,
                ProposalType.ADD_STEPS,
                List.of(targetScheduleId),
                List.of(),
                ProposalStatus.PENDING,
                ProposalReviewReason.AUTOMATION_MODE,
                1.0,
                false,
                "자료 모으고 초안 쓰고 검토 받기",
                List.of(),
                ScheduleDraft.empty(),
                steps,
                InterpretationTrace.unknown());
    }

    private Schedule confirmed(String title) {
        return Schedule.createFromInterpretation(
                USER_ID,
                new NewSchedule(
                        title,
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        null,
                        null),
                UUID.randomUUID(),
                ScheduleOrigin.none());
    }

    /** 서버가 대상을 정하지 못해 후보만 실어 보낸 제안. 사용자가 그중에서 고른다. */
    private static ScheduleProposal offering(ProposalType type, List<UUID> candidateIds) {
        return proposalOf(type, List.of(), candidateIds);
    }

    /** 서버가 대상을 정한 제안. */
    private static ScheduleProposal targeting(ProposalType type, List<UUID> targetScheduleIds) {
        return proposalOf(type, targetScheduleIds, List.of());
    }

    private static ScheduleProposal proposalOf(
            ProposalType type, List<UUID> targetScheduleIds, List<UUID> candidateIds) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                type,
                targetScheduleIds,
                candidateIds,
                targetScheduleIds.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : null,
                0.92,
                false,
                "회의 4시로 미뤄졌어요",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private static Asset image() {
        UUID id = UUID.randomUUID();
        return new Asset(
                id, USER_ID, AssetType.IMAGE, USER_ID + "/" + id + ".jpg", "image/jpeg", 2048, AssetStatus.UPLOADED);
    }

    private static ScheduleProposal fromImages(List<UUID> assetIds) {
        ScheduleDraft draft = new ScheduleDraft(
                "국어",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.9,
                false,
                "시간표 사진",
                assetIds,
                draft,
                InterpretationTrace.unknown());
    }

    private static ScheduleProposal pending() {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.92,
                false,
                "내일 3시에 강남에서 미팅",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }
}

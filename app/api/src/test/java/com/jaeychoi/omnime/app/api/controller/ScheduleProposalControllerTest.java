package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.app.api.config.InterpretationProvenanceLookup;
import com.jaeychoi.omnime.app.api.config.ProposalTargetCandidateLookup;
import com.jaeychoi.omnime.domain.asset.Asset;
import com.jaeychoi.omnime.domain.asset.AssetRepository;
import com.jaeychoi.omnime.domain.asset.AssetStatus;
import com.jaeychoi.omnime.domain.asset.AssetType;
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.support.common.CursorPage;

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

    private final FakeProposals proposals = new FakeProposals();
    private final FakeSchedules schedules = new FakeSchedules();
    private final FakeAssets assets = new FakeAssets();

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
    };

    private final ScheduleProposalController controller = new ScheduleProposalController(
            new ListScheduleProposals(proposals),
            new AcceptScheduleProposal(proposals, categories, confirmedSchedules, confirmedScheduleMutations),
            new RejectScheduleProposal(proposals),
            new GetSchedule(schedules),
            new InterpretationProvenanceLookup(proposals, assets),
            new ProposalTargetCandidateLookup(schedules),
            proposal -> Optional.of(REQUEST_ID));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper()
                    .findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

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

        assertThat(schedules.stored).as("실패한 수락은 일정을 만들지 않는다").isEmpty();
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
                DraftRecurrence.WEEKLY,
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
                "회의", START_AT, null, null, null, START_AT.plusHours(1), null, "강남", null, null, null, null);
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
                "국어", START_AT, null, null, null, START_AT.plusHours(1), null, null, null, null, null, null);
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
                "회의", START_AT, null, null, null, START_AT.plusHours(1), null, "강남", null, null, null, null);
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

    private record FixedAccessToken(UUID userId) implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return Jwt.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return Jwt.withTokenValue("access")
                    .header("alg", "HS256")
                    .subject(userId.toString())
                    .issuedAt(NOW)
                    .expiresAt(NOW.plus(Duration.ofMinutes(30)))
                    .build();
        }
    }

    private static final class FakeProposals implements ScheduleProposalRepository {

        private final Map<UUID, ScheduleProposal> stored = new LinkedHashMap<>();

        @Override
        public ScheduleProposal save(ScheduleProposal proposal) {
            stored.put(proposal.id(), proposal);
            return proposal;
        }

        @Override
        public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(stored.get(id))
                    .filter(proposal -> proposal.userId().equals(userId));
        }

        @Override
        public Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids) {
            return findGroupMembers(userId, ids).stream()
                    .collect(Collectors.toMap(ScheduleProposal::id, proposal -> 1L));
        }

        @Override
        public List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids) {
            return ids.stream()
                    .map(stored::get)
                    .filter(proposal -> proposal != null && proposal.userId().equals(userId))
                    .toList();
        }

        @Override
        public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
            return new ArrayList<>(stored.values())
                    .stream()
                            .filter(proposal -> proposal.userId().equals(userId) && proposal.status() == status)
                            .sorted(Comparator.comparing(ScheduleProposal::id).reversed())
                            .toList();
        }
    }

    private static final class FakeAssets implements AssetRepository {

        private final Map<UUID, Asset> stored = new LinkedHashMap<>();

        @Override
        public Asset save(Asset asset) {
            stored.put(asset.id(), asset);
            return asset;
        }

        @Override
        public Optional<Asset> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(stored.get(id))
                    .filter(asset -> asset.ownerId().equals(userId));
        }

        @Override
        public Optional<Asset> findByObjectKeyAndUserId(String objectKey, UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Asset> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
            return ids.stream()
                    .map(id -> findByIdAndUserId(id, userId))
                    .flatMap(Optional::stream)
                    .toList();
        }
    }

    /** 수락 경로가 쓰는 것은 저장과 단건 조회뿐이다. 나머지는 이 테스트의 계약 밖이라 부르면 실패한다. */
    private static final class FakeSchedules implements ScheduleRepository {

        @Override
        public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
            return ids.stream()
                    .map(id -> findByIdAndUserId(id, userId))
                    .flatMap(Optional::stream)
                    .toList();
        }

        @Override
        public Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds) {
            return Map.of();
        }

        private final Map<UUID, Schedule> stored = new LinkedHashMap<>();

        @Override
        public Schedule save(Schedule schedule) {
            stored.put(schedule.id(), schedule);
            return schedule;
        }

        @Override
        public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(stored.get(id))
                    .filter(schedule -> schedule.userId().equals(userId));
        }

        @Override
        public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView> findTargetCandidates(
                UUID userId, com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery query) {
            return java.util.List.of();
        }

        @Override
        public CursorPage<Schedule> search(
                UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CursorPage<Schedule> searchAfterCursor(
                UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteById(UUID id) {
            stored.remove(id);
        }
    }
}

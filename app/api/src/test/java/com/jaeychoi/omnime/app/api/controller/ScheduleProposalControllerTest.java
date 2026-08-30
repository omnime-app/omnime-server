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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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
import com.jaeychoi.omnime.domain.category.CategoryNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.AcceptScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ListScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.RejectScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleCategoryChecker;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.model.CursorPage;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;

/**
 * 수락의 HTTP 계약. 카테고리를 고르는 본문은 <b>선택</b>이라, 이미 나가 있는 클라이언트가 보내는
 * 본문 없는 수락이 그대로 동작해야 한다.
 */
class ScheduleProposalControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID MY_CATEGORY_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final FakeProposals proposals = new FakeProposals();
    private final FakeSchedules schedules = new FakeSchedules();

    /**
     * 내 카테고리 하나만 통과시킨다. 없는 것과 남의 것을 어떻게 가려내는지는 실제 구현과
     * {@code OwnedScheduleCategoryCheckerTest}가 고정하고, 여기서는 거절이 HTTP로 어떻게 나가는지만 본다.
     */
    private final ScheduleCategoryChecker categories = (userId, categoryId) -> {
        if (!MY_CATEGORY_ID.equals(categoryId)) {
            throw new CategoryNotFoundException(categoryId);
        }
    };

    private final ConfirmedScheduleCreator confirmedSchedules = (proposal, categoryId) -> schedules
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
                            categoryId,
                            List.of(),
                            null,
                            null),
                    proposal.id()))
            .id();

    private final ScheduleProposalController controller = new ScheduleProposalController(
            new ListScheduleProposals(proposals),
            new AcceptScheduleProposal(proposals, categories, confirmedSchedules),
            new RejectScheduleProposal(proposals),
            new GetSchedule(schedules));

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
                .andExpect(jsonPath("$.title").value("회의"))
                .andExpect(jsonPath("$.source").value("AI"))
                .andExpect(jsonPath("$.categoryId").doesNotExist());
    }

    @Test
    void treatsAnEmptyJsonBodyLikeNoBody() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").doesNotExist());
    }

    @Test
    void putsTheConfirmedScheduleInTheCategoryTheUserPicked() throws Exception {
        ScheduleProposal proposal = proposals.save(pending());

        mockMvc.perform(post("/v1/schedule-proposals/{id}/accept", proposal.id())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"categoryId\":\"%s\"}".formatted(MY_CATEGORY_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(MY_CATEGORY_ID.toString()));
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
                "스터디", START_AT, START_AT.plusHours(2), false, null, null, null, DraftRecurrence.WEEKLY, null);
        proposals.save(ScheduleProposal.pending(
                USER_ID,
                groupId,
                ProposalType.CREATE,
                0.8,
                true,
                "오늘부터 오후 4시 스터디 매주",
                draft,
                InterpretationTrace.unknown()));

        mockMvc.perform(get("/v1/schedule-proposals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].proposedSchedule.recurrence").value("WEEKLY"))
                .andExpect(jsonPath("$[0].groupId").value(groupId.toString()))
                .andExpect(jsonPath("$[0].truncated").value(true));
    }

    private static ScheduleProposal pending() {
        ScheduleDraft draft =
                new ScheduleDraft("회의", START_AT, START_AT.plusHours(1), false, "강남", null, null, null, null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                0.92,
                false,
                "내일 3시에 강남에서 미팅",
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
        public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
            return new ArrayList<>(stored.values())
                    .stream()
                            .filter(proposal -> proposal.userId().equals(userId) && proposal.status() == status)
                            .sorted(Comparator.comparing(ScheduleProposal::id).reversed())
                            .toList();
        }
    }

    /** 수락 경로가 쓰는 것은 저장과 단건 조회뿐이다. 나머지는 이 테스트의 계약 밖이라 부르면 실패한다. */
    private static final class FakeSchedules implements ScheduleRepository {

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
            throw new UnsupportedOperationException();
        }
    }
}

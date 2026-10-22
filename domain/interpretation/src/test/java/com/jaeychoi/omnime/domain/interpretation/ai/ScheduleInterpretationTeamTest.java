package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleCreator;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetChangeCheck;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;

/**
 * 모임 연동에서 온 요청의 해석(2026-10-05 연동 모임 서버 설계 7·8절) — 새 일정만, 종류 없이, 멤버 모두가 함께 보는 모임 제안으로.
 * 확신이 높고 정책이 자동이어도 모임 일정을 저절로 만들지 않고 언제나 "AI가 찾은 일정"으로 올린다(2026-10-05 사용자 결정).
 */
class ScheduleInterpretationTeamTest {

    private static final UUID CONNECTOR_ID = UUID.randomUUID();
    private static final UUID TEAM_ID = UUID.randomUUID();
    private static final UUID CONNECTION_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-08-31T00:00:00Z");
    private static final TeamRoute TEAM = new TeamRoute(TEAM_ID, "slack", "C123", "general");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleProposal> personalCreated = new ArrayList<>();
    private boolean duplicateInTeam;
    private final List<String> askedCategories = new ArrayList<>();

    @Test
    void aTeamJobProposesOnlyNewSchedulesAsOneSharedTeamProposal() {
        List<ScheduleProposal> found = interpret(service(confirm(), event("CREATE", 0.95), update(0.95)), TEAM)
                .proposals();

        assertThat(found).singleElement().satisfies(proposal -> {
            assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
            assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
            assertThat(proposal.userId()).as("제안은 연동한 사람(모임장)의 줄이다").isEqualTo(CONNECTOR_ID);
            assertThat(proposal.team().teamId()).isEqualTo(TEAM_ID);
            assertThat(proposal.team().providerKey()).isEqualTo("slack");
            assertThat(proposal.team().roomId()).isEqualTo("C123");
            assertThat(proposal.team().roomName()).isEqualTo("general");
        });
        assertThat(proposals.findPendingByTeamIds(List.of(TEAM_ID))).hasSize(1);
        assertThat(proposals.findByUserIdAndStatus(CONNECTOR_ID, ProposalStatus.PENDING))
                .as("모임 제안은 개인 인박스 조회에 잡히지 않는다")
                .isEmpty();
    }

    /** 변경·취소만 말한 메시지는 모임 연동에서 아무것도 올리지 않는다(제안 P1). */
    @Test
    void aTeamJobWithOnlyAChangeIsEmptyHanded() {
        assertThatThrownBy(() -> interpret(service(confirm(), update(0.95)), TEAM))
                .isInstanceOf(NoScheduleFoundException.class);
    }

    /** 정책이 자동이고 확실해도 모임 일정을 만들지 않는다 — 대기 제안으로 올리고, 개인 일정도 만들지 않고, 종류를 묻지 않는다. */
    @Test
    void evenAConfidentAutomaticTeamProposalStaysPending() {
        ScheduleProposal proposal = interpret(service(automatic(), event("CREATE", 0.95)), TEAM)
                .proposals()
                .getFirst();

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(proposals.findPendingByTeamIds(List.of(TEAM_ID)))
                .extracting(ScheduleProposal::id)
                .containsExactly(proposal.id());
        assertThat(personalCreated).isEmpty();
        assertThat(askedCategories).as("모임 일정에는 종류가 없다").isEmpty();
    }

    /** 같은 방의 재공지는 그 모임의 모임 일정과 견준다. */
    @Test
    void aRepeatOfATeamScheduleFromTheSameRoomIsAsked() {
        duplicateInTeam = true;

        ScheduleProposal proposal = interpret(service(automatic(), event("CREATE", 0.95)), TEAM)
                .proposals()
                .getFirst();

        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.DUPLICATE_SUSPECTED);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
    }

    /** 신뢰도가 낮으면 그 까닭을 그대로 둔다 — 카드가 왜 물었는지를 잃지 않는다. */
    @Test
    void lowConfidenceStaysForReview() {
        ScheduleProposal proposal = interpret(service(automatic(), event("CREATE", 0.5)), TEAM)
                .proposals()
                .getFirst();

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.BELOW_CONFIDENCE);
    }

    /** 모임이 아닌 요청은 전처럼 개인 제안이고 종류를 고른다. */
    @Test
    void aPersonalRequestIsUnchanged() {
        ScheduleProposal proposal = interpret(service(automatic(), event("CREATE", 0.95)), null)
                .proposals()
                .getFirst();

        assertThat(proposal.ofTeam()).isFalse();
        assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(personalCreated).hasSize(1);
    }

    /**
     * AI 대화에서 모임 둘을 골라 새 일정을 말하면 모임마다 제안 하나다 — 같은 묶음, 요청한 사람만 보는 모임 제안(개인 목록에 있고 모임의
     * "AI가 찾은 일정"에는 없다), 저절로 만들지 않는다.
     */
    @Test
    void aNewScheduleBecomesOneAskedProposalPerPickedTeam() {
        UUID running = UUID.randomUUID();
        UUID reading = UUID.randomUUID();

        List<ScheduleProposal> found = asked(
                        service(automatic(), event("CREATE", 0.95)), new AskedTeams(List.of(running, reading), true))
                .proposals();

        assertThat(found).hasSize(2);
        assertThat(found).extracting(proposal -> proposal.team().teamId()).containsExactly(running, reading);
        assertThat(found).allSatisfy(proposal -> {
            assertThat(proposal.team().asked()).isTrue();
            assertThat(proposal.team().providerKey()).isNull();
            assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
            assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        });
        assertThat(found.get(0).groupId()).isNotNull().isEqualTo(found.get(1).groupId());
        assertThat(proposals.findByUserIdAndStatus(CONNECTOR_ID, ProposalStatus.PENDING))
                .as("대화에서 나온 카드라 요청한 사람의 목록에 있다")
                .hasSize(2);
        assertThat(proposals.findPendingByTeamIds(List.of(running, reading)))
                .as("다른 멤버의 \"AI가 찾은 일정\"에는 오르지 않는다")
                .isEmpty();
        assertThat(personalCreated).isEmpty();
        assertThat(askedCategories).isEmpty();
    }

    /** 모임을 골랐는데 만들 수 있는 모임이 하나도 없으면 새 일정을 개인 일정으로 바꿔 내지 않는다. */
    @Test
    void aNewScheduleForTeamsThatAreGoneIsDropped() {
        assertThatThrownBy(() -> asked(service(automatic(), event("CREATE", 0.95)), new AskedTeams(List.of(), true)))
                .isInstanceOfSatisfying(NoScheduleFoundException.class, nothing -> assertThat(nothing.reason())
                        .isEqualTo(InterpretationFailureReason.TEAM_UNAVAILABLE));
        assertThat(personalCreated).isEmpty();
    }

    private InterpretationAnswer asked(ScheduleInterpretationService service, AskedTeams teams) {
        return service.interpret(
                CONNECTOR_ID,
                List.of(new SentMessage("@러닝 크루 @독서 모임 내일 9시 회의", List.of(), NOW)),
                List.of(),
                null,
                null,
                null,
                true,
                true,
                EarlierConversation.none(),
                List.of(),
                null,
                teams);
    }

    private InterpretationAnswer interpret(ScheduleInterpretationService service, TeamRoute team) {
        return service.interpret(
                CONNECTOR_ID,
                List.of(new SentMessage("내일 9시 회의해요", List.of(), NOW, "A")),
                List.of(),
                InterpretationSource.of("slack"),
                "C123",
                CONNECTION_ID,
                false,
                false,
                EarlierConversation.none(),
                List.of(),
                team);
    }

    private ScheduleInterpretationService service(ProposalReviewPolicy policy, String... events) {
        String body = "{\"events\":[%s]}".formatted(String.join(",", events));
        ConfirmedScheduleCreator personal = (proposal, choices) -> {
            personalCreated.add(proposal);
            return UUID.randomUUID();
        };
        TeamDuplicateLookup duplicates = (teamId, origin, startAt) -> duplicateInTeam;
        return new ScheduleInterpretationService(
                input -> new ScheduleReader.Reading(body, "model", "test"),
                proposals,
                policy,
                personal,
                new UnusedMutations(),
                new ResolveScheduleTarget(
                        (userId, reference, limit) -> List.of(),
                        new UnusedEmbeddings(),
                        Duration.ofDays(7),
                        0.6,
                        0.7,
                        0.1,
                        20,
                        5,
                        5),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> ZoneId.of("Asia/Seoul"),
                new com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup(),
                5,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                CategoryNameLookup.NONE,
                new AnswerCalendarView(new com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup()),
                (userId, proposalIds) -> Map.of(),
                (userId, kind) -> {
                    askedCategories.add(String.valueOf(kind));
                    return Optional.of(UUID.randomUUID());
                },
                ItineraryCourses.NONE,
                TargetChangeCheck.NONE,
                duplicates);
    }

    private static ProposalReviewPolicy confirm() {
        return (userId, source, type, confidence, connectionId) ->
                ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE);
    }

    private static ProposalReviewPolicy automatic() {
        return (userId, source, type, confidence, connectionId) -> confidence < 0.85
                ? ProposalReview.requiring(ProposalReviewReason.BELOW_CONFIDENCE)
                : ProposalReview.automatic();
    }

    private static String event(String action, double confidence) {
        return ("{\"action\":\"%s\",\"confidence\":%s,\"schedule\":{\"title\":\"회의\","
                        + "\"startAt\":\"2026-09-01T09:00:00+09:00\",\"endAt\":\"2026-09-01T10:00:00+09:00\"}}")
                .formatted(action, confidence);
    }

    private static String update(double confidence) {
        return ("{\"action\":\"UPDATE\",\"confidence\":%s,\"reference\":{\"scope\":\"ONE\",\"query\":\"주간 회의\","
                        + "\"from\":\"2026-09-02T00:00:00+09:00\",\"to\":\"2026-09-03T00:00:00+09:00\"},"
                        + "\"changes\":{\"timeOfDay\":\"16:00\"}}")
                .formatted(confidence);
    }

    private static final class UnusedEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "unused";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("새 일정만 다루는데 임베딩을 불렀다");
        }
    }

    private static final class UnusedMutations implements ConfirmedScheduleMutator {

        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("모임 연동은 변경하지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("모임 연동은 취소하지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("모임 연동은 하위 작업을 고치지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("모임 연동은 하위 작업을 고치지 않는다");
        }
    }
}

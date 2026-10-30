package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledSchedules;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;

/**
 * 에이전트의 제안 도구가 낸 일이 해석 길과 같은 규칙으로 제안이 되는지 — 대상은 찾지 않고(모델이 골랐고 도구가 풀었다), 고칠 수
 * 있는지만 다시 본다. JSON은 대상을 정할 수 없다.
 */
class AgentProposalBridgeTest {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-27T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 종류마다 카테고리가 하나뿐인 사람 — 새 일정이 묻지 않고 들어갈 수 있다. */
    private static final UUID SOLE_CATEGORY = UUID.randomUUID();

    private static final ProposalReviewPolicy AUTOMATIC =
            (userId, source, type, confidence, connectionId) -> ProposalReview.automatic();

    private final ObjectMapper json = new ObjectMapper();
    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleReference> writableAsked = new ArrayList<>();
    private final List<UUID> created = new ArrayList<>();
    private final List<UUID> updated = new ArrayList<>();
    private boolean writable = true;
    /** 고른 일정이 다른 사람에게도 닿는다(모임 일정·함께하는 일정). */
    private boolean reachesOthers;

    private final ScheduleTargetFinder finder = new ScheduleTargetFinder() {
        @Override
        public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
            throw new AssertionError("에이전트가 고른 대상은 다시 찾지 않는다");
        }

        @Override
        public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
            writableAsked.add(reference);
            if (!writable) {
                return Optional.empty();
            }
            return Optional.of(new WritableTarget(
                    new ScheduleTargetCandidate(
                            reference.scheduleId(),
                            "주간 회의",
                            null,
                            OffsetDateTime.parse("2026-11-05T10:00+09:00"),
                            OffsetDateTime.parse("2026-11-05T11:00+09:00"),
                            false,
                            null,
                            false,
                            false),
                    false,
                    reachesOthers));
        }
    };

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            updated.add(targetId);
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("취소는 묻는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError();
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError();
        }
    };

    private ScheduleInterpretationService service() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        return new ScheduleInterpretationService(
                proposals,
                AUTOMATIC,
                (proposal, choices) -> {
                    UUID id = UUID.randomUUID();
                    created.add(id);
                    return id;
                },
                mutations,
                new CheckFixedScheduleTarget(finder),
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                3,
                clock,
                new InMemoryCancelledSchedules(),
                new UndoWindow(Duration.ofDays(7), clock),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                (userId, kind) -> Optional.of(SOLE_CATEGORY));
    }

    private JsonNode event(String text) throws Exception {
        return json.readTree(text);
    }

    @Test
    void aNewScheduleGoesThroughTheSameReviewAndIsAppliedInAutomaticMode() throws Exception {
        List<ScheduleProposal> made = service()
                .proposeForAgent(
                        USER_ID,
                        null,
                        null,
                        "다음 주 화요일 저녁 러닝",
                        AgentPlannedEvent.creating(
                                event(
                                        """
                                {"action":"CREATE","confidence":0.92,"schedule":{"title":"러닝",
                                 "startAt":"2026-11-03T19:00+09:00","endAt":"2026-11-03T20:00+09:00"}}
                                """)),
                        "agent:schedule@1",
                        "test-model");

        assertThat(made).singleElement().satisfies(proposal -> {
            assertThat(proposal.type()).isEqualTo(ProposalType.CREATE);
            assertThat(proposal.originalMessage()).isEqualTo("다음 주 화요일 저녁 러닝");
            assertThat(proposal.trace().promptVersion()).isEqualTo("agent:schedule@1");
            assertThat(proposal.status()).isEqualTo(ProposalStatus.ACCEPTED);
        });
        assertThat(created).hasSize(1);
    }

    /** 사진으로 만든 일정은 그 사진을 근거로 든다 — 사진으로 되돌아갈 수 있게(해석 길과 같다). */
    @Test
    void aProposalFromPhotosKeepsThemAsItsSource() throws Exception {
        UUID photo = UUID.randomUUID();
        AgentPlannedEvent planned = AgentPlannedEvent.creating(
                        event("{\"action\":\"CREATE\",\"confidence\":0.92,\"schedule\":{\"title\":\"전시\","
                                + "\"startAt\":\"2026-11-03T19:00+09:00\"}}"))
                .withPhotos(
                        List.of(new InterpretationImage(photo, java.net.URI.create("https://assets.example/p.jpg"))));

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "(photos attached: 1)", planned, "agent:schedule", "agent")
                .getFirst();

        assertThat(proposal.sourceAssetIds()).containsExactly(photo);
    }

    @Test
    void aChangeIsPinnedToTheChosenScheduleAndFollowsAutomation() throws Exception {
        UUID target = UUID.randomUUID();
        AgentPlannedEvent planned = new AgentPlannedEvent(
                event("{\"action\":\"UPDATE\",\"confidence\":0.99,\"changes\":{\"timeOfDay\":\"16:00\"}}"),
                Optional.of(target),
                Optional.of(OffsetDateTime.parse("2026-11-05T00:00+09:00")),
                Optional.of(OffsetDateTime.parse("2026-11-06T00:00+09:00")),
                false);

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "목요일 회의 4시로", planned, "agent:schedule@1", "m")
                .getFirst();

        assertThat(proposal.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(proposal.targetScheduleIds()).containsExactly(target);
        assertThat(proposal.status())
                .as("에이전트가 고른 대상은 확실한 대상이다 — 자동 모드면 바로 반영(10-28 결정)")
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(updated).containsExactly(target);
        assertThat(writableAsked).as("미리 한 번, 제안을 만들며 한 번 — 둘 다 고른 일정만 본다").allSatisfy(reference -> {
            assertThat(reference.scheduleId()).isEqualTo(target);
            assertThat(reference.occurrenceScope()).isEqualTo(OccurrenceScope.THIS);
            assertThat(reference.from()).isEqualTo(OffsetDateTime.parse("2026-11-05T00:00+09:00"));
        });
    }

    /** 새 칸(새 제목·종류·분 이동)을 쓰는 변경은 자동 모드여도 묻는다 — 그 규칙은 그대로다. */
    /** 모임 일정·함께하는 사람이 있는 일정을 바꾸면 그 사람들에게도 닿는다 — 확신이 높아도 자동으로 반영하지 않고 묻는다. */
    @Test
    void aChangeToAScheduleThatReachesOthersAsks() throws Exception {
        reachesOthers = true;
        UUID target = UUID.randomUUID();
        AgentPlannedEvent planned = new AgentPlannedEvent(
                event("{\"action\":\"UPDATE\",\"confidence\":0.99,\"changes\":{\"timeOfDay\":\"16:00\"}}"),
                Optional.of(target),
                Optional.empty(),
                Optional.empty(),
                false);

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "목요일 회의 4시로", planned, "agent:schedule@1", "m")
                .getFirst();

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(updated).isEmpty();
    }

    /** 모임 일정을 지우면 멤버 모두의 달력에서 사라진다 — 확신이 1이어도 카드로 묻는다. */
    @Test
    void aCancelOfAScheduleThatReachesOthersAsks() throws Exception {
        reachesOthers = true;
        UUID target = UUID.randomUUID();
        AgentPlannedEvent planned = new AgentPlannedEvent(
                event("{\"action\":\"CANCEL\",\"confidence\":1.0}"),
                Optional.of(target),
                Optional.empty(),
                Optional.empty(),
                false);

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "모임 회의 취소해 줘", planned, "agent:schedule@1", "m")
                .getFirst();

        assertThat(proposal.type()).isEqualTo(ProposalType.CANCEL);
        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
    }

    /**
     * 남의 글을 읽은 턴의 에이전트가 낸 일은 자동 모드·확신 0.99여도 카드다({@link AgentPlannedEvent#alwaysAsk}) — 숨은 지시가 바로 바꾸지 못한다. 같은
     * 일을 표시 없이 내면 바로 반영된다(위 시험).
     */
    @Test
    void aChangeFromATurnThatReadSomeoneElsesTextAlwaysAsks() throws Exception {
        UUID target = UUID.randomUUID();
        AgentPlannedEvent planned = new AgentPlannedEvent(
                        event("{\"action\":\"UPDATE\",\"confidence\":0.99,\"changes\":{\"timeOfDay\":\"16:00\"}}"),
                        Optional.of(target),
                        Optional.of(OffsetDateTime.parse("2026-11-05T00:00+09:00")),
                        Optional.of(OffsetDateTime.parse("2026-11-06T00:00+09:00")),
                        false)
                .askingFirst(true);

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "목요일 회의 4시로", planned, "agent:schedule@1", "m")
                .getFirst();

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(proposal.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(updated).isEmpty();
    }

    @Test
    void aRenameToTheChosenScheduleStillAsks() throws Exception {
        UUID target = UUID.randomUUID();
        AgentPlannedEvent planned = new AgentPlannedEvent(
                event("{\"action\":\"UPDATE\",\"confidence\":0.99,\"changes\":{\"newTitle\":\"팀 회의\"}}"),
                Optional.of(target),
                Optional.empty(),
                Optional.empty(),
                false);

        ScheduleProposal proposal = service()
                .proposeForAgent(USER_ID, null, null, "회의 이름 팀 회의로", planned, "agent:schedule", "m")
                .getFirst();

        assertThat(proposal.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(updated).isEmpty();
    }

    @Test
    void aChosenScheduleTheUserCannotChangeMakesNoProposal() throws Exception {
        writable = false;
        AgentPlannedEvent planned = new AgentPlannedEvent(
                event("{\"action\":\"CANCEL\",\"confidence\":0.9}"),
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                Optional.empty(),
                true);

        assertThatThrownBy(() -> service().proposeForAgent(USER_ID, null, null, "취소", planned, "v", "m"))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .isEmpty();
    }

    @Test
    void theEventJsonCannotChooseATarget() throws Exception {
        UUID someoneElses = UUID.randomUUID();
        AgentPlannedEvent planned = AgentPlannedEvent.creating(event(
                "{\"action\":\"CANCEL\",\"confidence\":0.9,\"reference\":{\"scheduleId\":\"" + someoneElses + "\"}}"));

        assertThatThrownBy(() -> service().proposeForAgent(USER_ID, null, null, "취소", planned, "v", "m"))
                .isInstanceOf(NoScheduleFoundException.class);
        assertThat(writableAsked).isEmpty();
    }

    private static final class NoEmbeddings implements EmbeddingGateway {
        @Override
        public String model() {
            return "unused";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("에이전트 길은 임베딩을 부르지 않는다");
        }
    }
}

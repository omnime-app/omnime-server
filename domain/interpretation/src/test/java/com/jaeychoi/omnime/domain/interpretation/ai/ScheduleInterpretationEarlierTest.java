package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierConversation;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierEntry;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItem;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierItemKind;
import com.jaeychoi.omnime.domain.interpretation.earlier.EarlierTurn;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ConfirmedScheduleMutator;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleStepsLookup;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReview;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewPolicy;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.domain.interpretation.view.AnswerCalendarView;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;

/**
 * 대화의 앞 턴 번호를 푸는 규칙 — 번호가 일정이면 그 일정 하나로 못 박고(고칠 수 있는지는 대상 찾기가 본다), 대기 중인 새 일정
 * 제안이면 초안을 고친 새 제안을 내고 옛 제안을 {@code CORRECTED}로 둔다. 풀 수 없는 번호는 버리고 함께 온 조건이나 "최근 일정"으로
 * 찾는다. 모델의 답은 변경 지시문이 {@code target.ref}로 답한 것을 리더가 옮긴 모양이다.
 */
class ScheduleInterpretationEarlierTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 서울 2026-09-28(월) 12:00. */
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final Map<UUID, UUID> created = new HashMap<>();
    /** 이 사람이 고칠 수 있는 일정. 함께하는 일정은 {@code shared}다. */
    private final Map<UUID, ScheduleTargetCandidate> writable = new HashMap<>();

    /** 볼 수는 있지만 바꿀 수 없는 고른 일정과 그 까닭. */
    private final Map<UUID, BlockedMatch> refused = new HashMap<>();

    private final List<ScheduleReference> searched = new ArrayList<>();
    private final List<ScheduleProposal> applied = new ArrayList<>();

    /**
     * "아니 4시로"가 대기 중인 새 일정을 가리키면 찾을 일정이 없다 — 초안을 고친 새 일정 제안이 이 요청의 것으로 나고(길이는 지킨다),
     * 옛 제안은 고쳐졌다고 남아 새 제안을 가리킨다. 옛 제안의 근거 사진과 하위 작업은 옮긴다. 자동 모드여도 묻는다.
     */
    @Test
    void correctsAPendingCreateIntoANewCreateAndMarksTheOldOneCorrected() {
        UUID photo = UUID.randomUUID();
        ScheduleProposal old = proposals.save(ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "내일 3시 치과",
                List.of(photo),
                draft("치과", "2026-09-29T15:00+09:00", "2026-09-29T16:00+09:00"),
                InterpretationTrace.unknown(),
                List.of("보험증 챙기기"),
                com.jaeychoi.omnime.domain.interpretation.proposal.StepEdits.none(),
                null,
                0));

        List<ScheduleProposal> made = interpret(
                """
                {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE"},
                            "changes":{"timeOfDay":"16:00"}}]}
                """,
                earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, old.id())),
                (userId, source, type, confidence, connectionId) -> ProposalReview.automatic());

        ScheduleProposal fresh = made.getFirst();
        assertThat(made).hasSize(1);
        assertThat(fresh.type()).isEqualTo(ProposalType.CREATE);
        assertThat(fresh.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(fresh.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(fresh.proposedSchedule().title()).isEqualTo("치과");
        assertThat(fresh.proposedSchedule().startAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-29T16:00+09:00").toInstant());
        assertThat(fresh.proposedSchedule().endAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-29T17:00+09:00").toInstant());
        assertThat(fresh.sourceAssetIds()).containsExactly(photo);
        assertThat(fresh.proposedSteps()).containsExactly("보험증 챙기기");
        assertThat(fresh.originalMessage()).isEqualTo("아니 4시로");
        ScheduleProposal corrected =
                proposals.findByIdAndUserId(old.id(), USER_ID).orElseThrow();
        assertThat(corrected.status()).isEqualTo(ProposalStatus.CORRECTED);
        assertThat(corrected.correctedById()).isEqualTo(fresh.id());
        assertThat(searched).as("대기 중인 제안에는 찾을 일정이 없다").isEmpty();
        assertThat(applied).isEmpty();
    }

    /** 앞 턴을 그린 뒤 사용자가 그 제안을 수락했으면 만든 일정을 가리킨다 — 그 일정의 변경이다. */
    @Test
    void pointsAtTheCreatedScheduleWhenThePendingCreateWasAcceptedMeanwhile() {
        ScheduleProposal accepted = proposals.save(ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        List.of(),
                        List.of(),
                        ProposalReviewReason.AUTOMATION_MODE,
                        0.9,
                        false,
                        "내일 3시 치과",
                        List.of(),
                        draft("치과", "2026-09-29T15:00+09:00", "2026-09-29T16:00+09:00"),
                        InterpretationTrace.unknown())
                .accepted());
        UUID dentist = owned("치과");
        created.put(accepted.id(), dentist);

        ScheduleProposal update = interpret(
                        """
                        {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE"},
                                    "changes":{"timeOfDay":"16:00"}}]}
                        """,
                        earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, accepted.id())),
                        (userId, source, type, confidence, connectionId) -> ProposalReview.automatic())
                .getFirst();

        assertThat(update.type()).isEqualTo(ProposalType.UPDATE);
        assertThat(update.targetScheduleIds()).containsExactly(dentist);
        assertThat(update.targetSearch().reference().isFixed()).isTrue();
        assertThat(update.reviewReason())
                .as("번호로 정한 대상은 자동으로 반영하지 않는다")
                .isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(applied).isEmpty();
    }

    /** #으로 고른 일정은 그 일정 하나로 못 박고, 사용자가 정한 대상이지만 처음 쓰는 길이라 확인을 받는다. */
    @Test
    void pinsThePickedSchedule() {
        UUID dentist = owned("치과");

        ScheduleProposal update = interpret(
                        """
                        {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE","query":"치과"},
                                    "changes":{"timeOfDay":"16:00"}}]}
                        """,
                        picked(new EarlierItem(1, EarlierItemKind.PICKED, dentist)),
                        (userId, source, type, confidence, connectionId) -> ProposalReview.automatic())
                .getFirst();

        assertThat(update.targetScheduleIds()).containsExactly(dentist);
        assertThat(update.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(searched).as("고른 일정은 찾지 않는다").isEmpty();
        assertThat(applied).isEmpty();
    }

    /**
     * 고른 일정이 지워졌으면 함께 온 이름("치과")으로 다른 일정을 찾지 않는다 — 앞 턴 번호와 다르다. "선택한 일정을 찾지 못했어요"로
     * 끝난다.
     */
    @Test
    void doesNotSearchForAnotherScheduleWhenThePickedOneIsGone() {
        UUID gone = UUID.randomUUID();

        ScheduleProposal update = interpret(
                        """
                        {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE","query":"치과"},
                                    "changes":{"timeOfDay":"16:00"}}]}
                        """,
                        picked(new EarlierItem(1, EarlierItemKind.PICKED, gone)),
                        (userId, source, type, confidence, connectionId) -> ProposalReview.automatic())
                .getFirst();

        assertThat(update.targetScheduleIds()).isEmpty();
        assertThat(update.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(update.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.PICKED_GONE);
        assertThat(searched).isEmpty();
    }

    /** 볼 수 있지만 바꿀 수 없는 고른 일정은 까닭을 막힌 일정으로 싣는다 — "‘한강 러닝’ 일정은 만든 사람만 수정할 수 있어요". */
    @Test
    void carriesWhyThePickedScheduleCannotBeChanged() {
        UUID run = UUID.randomUUID();
        refused.put(run, BlockedMatch.refused(BlockedMatch.Kind.EDIT_NOT_ALLOWED, "한강 러닝"));

        ScheduleProposal update = interpret(
                        """
                        {"events":[{"action":"UPDATE","confidence":0.95,"ref":1,"reference":{"scope":"ONE"},
                                    "changes":{"timeOfDay":"08:00"}}]}
                        """,
                        picked(new EarlierItem(1, EarlierItemKind.PICKED, run)),
                        (userId, source, type, confidence, connectionId) -> ProposalReview.automatic())
                .getFirst();

        assertThat(update.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(update.targetSearch().blockedMatch())
                .isEqualTo(BlockedMatch.refused(BlockedMatch.Kind.EDIT_NOT_ALLOWED, "한강 러닝"));
        assertThat(searched).isEmpty();
    }

    /**
     * "그거 넣지 마"가 대기 중인 새 일정 카드를 가리키면 취소 제안을 내지 않고(찾을 일정이 아직 없다) 그 카드를 닫으라고 답에 싣는다.
     * 닫는 일은 요청 id를 아는 잡이 하므로 여기서는 카드가 아직 대기다. 닫기만 한 답도 빈손이 아니고, 찾지 않는다.
     */
    @Test
    void handsAPendingCreateOverForDismissalInsteadOfSearching() {
        ScheduleProposal old = proposals.save(pendingCreate("치과"));

        InterpretationAnswer answer = answer(
                """
                {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}}]}
                """,
                earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, old.id())));

        assertThat(answer.proposals()).isEmpty();
        assertThat(answer.viewAnswer()).isEmpty();
        assertThat(answer.dismissals()).extracting(ScheduleProposal::id).containsExactly(old.id());
        assertThat(proposals.findByIdAndUserId(old.id(), USER_ID).orElseThrow().status())
                .isEqualTo(ProposalStatus.PENDING);
        assertThat(searched).as("대기 중인 카드에는 찾을 일정이 없다").isEmpty();
    }

    /** 닫기와 추가를 섞어 말하면 둘 다 든다. 같은 카드를 두 번 가리켜도 한 번만 닫는다. */
    @Test
    void keepsTheNewProposalBesideTheDismissalAndDismissesACardOnce() {
        ScheduleProposal old = proposals.save(pendingCreate("치과"));

        InterpretationAnswer answer = answer(
                """
                {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}},
                           {"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}},
                           {"confidence":0.9,"schedule":{"title":"안과","startAt":"2026-09-30T15:00:00+09:00"}}]}
                """,
                earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, old.id())));

        assertThat(answer.dismissals()).extracting(ScheduleProposal::id).containsExactly(old.id());
        assertThat(answer.proposals()).singleElement().satisfies(created -> assertThat(
                        created.proposedSchedule().title())
                .isEqualTo("안과"));
    }

    /** 이미 무시했거나 고쳐진 카드는 닫을 것이 없다 — 번호를 버리고 번호 없는 "그거"처럼 최근 일정으로 찾는다. */
    @Test
    void dropsTheNumberWhenCancellingACardThatIsNoLongerPending() {
        ScheduleProposal rejected = proposals.save(pendingCreate("치과").rejected());
        ScheduleProposal corrected = proposals.save(pendingCreate("안과"));
        proposals.markCorrected(corrected.id(), USER_ID, UUID.randomUUID());

        InterpretationAnswer answer = answer(
                """
                {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}},
                           {"action":"CANCEL","confidence":0.9,"ref":2,"reference":{"scope":"ONE"}}]}
                """,
                earlier(
                        new EarlierItem(1, EarlierItemKind.PROPOSAL, rejected.id()),
                        new EarlierItem(2, EarlierItemKind.PROPOSAL, corrected.id())));

        assertThat(answer.dismissals()).isEmpty();
        assertThat(answer.proposals()).hasSize(2).allSatisfy(cancel -> {
            assertThat(cancel.type()).isEqualTo(ProposalType.CANCEL);
            assertThat(cancel.targetScheduleIds()).isEmpty();
            assertThat(cancel.targetSearch().reference().pointsAtRecent()).isTrue();
        });
    }

    /** 그사이 수락한 카드의 취소는 만든 일정의 취소다 — 닫지 않고, 확인을 받는 취소 제안을 낸다. */
    @Test
    void cancelsTheCreatedScheduleWhenTheCardWasAcceptedMeanwhile() {
        ScheduleProposal accepted = proposals.save(pendingCreate("치과").accepted());
        UUID dentist = owned("치과");
        created.put(accepted.id(), dentist);

        InterpretationAnswer answer = answer(
                """
                {"events":[{"action":"CANCEL","confidence":0.9,"ref":1,"reference":{"scope":"ONE"}}]}
                """,
                earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, accepted.id())));

        assertThat(answer.dismissals()).isEmpty();
        ScheduleProposal cancel = answer.proposals().getFirst();
        assertThat(cancel.type()).isEqualTo(ProposalType.CANCEL);
        assertThat(cancel.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(cancel.targetScheduleIds()).containsExactly(dentist);
        assertThat(applied).as("번호로 정한 취소는 묻는다").isEmpty();
    }

    /** 대기 중인 카드의 하위 작업 조치는 하지 않는다 — 닫지도 고치지도 않고 번호를 버려, 번호 없는 "그거"처럼 최근 일정으로 찾는다. */
    @Test
    void neitherDismissesNorCorrectsAPendingCardForAStepAction() {
        ScheduleProposal old = proposals.save(pendingCreate("치과"));

        InterpretationAnswer answer = service(
                        """
                        {"events":[{"action":"STEPS","confidence":0.9,"ref":1,"reference":{"scope":"ONE"},
                                    "stepChanges":{"add":["보험증 챙기기"]}}]}
                        """,
                        (userId, source, type, confidence, connectionId) ->
                                ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE))
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("보험증 챙기기 추가", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        true,
                        false,
                        earlier(new EarlierItem(1, EarlierItemKind.PROPOSAL, old.id())),
                        List.of());

        assertThat(answer.dismissals()).isEmpty();
        assertThat(answer.proposals()).singleElement().satisfies(steps -> {
            assertThat(steps.type()).isEqualTo(ProposalType.ADD_STEPS);
            assertThat(steps.targetSearch().reference().pointsAtRecent()).isTrue();
        });
        assertThat(proposals.findByIdAndUserId(old.id(), USER_ID).orElseThrow().status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    private InterpretationAnswer answer(String answer, EarlierConversation earlier) {
        return service(
                        answer,
                        (userId, source, type, confidence, connectionId) ->
                                ProposalReview.requiring(ProposalReviewReason.AUTOMATION_MODE))
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("그거 넣지 마", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        earlier,
                        List.of());
    }

    private static ScheduleProposal pendingCreate(String title) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                List.of(),
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "내일 3시 " + title,
                List.of(),
                draft(title, "2026-09-29T15:00+09:00", "2026-09-29T16:00+09:00"),
                InterpretationTrace.unknown());
    }

    private List<ScheduleProposal> interpret(String answer, EarlierConversation earlier, ProposalReviewPolicy policy) {
        return service(answer, policy)
                .interpret(
                        USER_ID,
                        List.of(new SentMessage("아니 4시로", List.of(), NOW)),
                        List.of(),
                        null,
                        null,
                        null,
                        false,
                        false,
                        earlier,
                        List.of())
                .proposals();
    }

    private ScheduleInterpretationService service(String answer, ProposalReviewPolicy policy) {
        ScheduleTargetFinder finder = new ScheduleTargetFinder() {
            @Override
            public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
                searched.add(reference);
                return List.of();
            }

            @Override
            public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
                return Optional.ofNullable(writable.get(reference.scheduleId()))
                        .map(candidate -> new WritableTarget(candidate, false));
            }

            @Override
            public Optional<BlockedMatch> refusalOf(UUID userId, UUID scheduleId, ProposalType type) {
                return Optional.ofNullable(refused.get(scheduleId));
            }
        };
        ResolveScheduleTarget targets = new ResolveScheduleTarget(
                finder,
                new EmbeddingGateway() {
                    @Override
                    public String model() {
                        return "unused";
                    }

                    @Override
                    public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                        throw new AssertionError("후보가 없는데 임베딩을 불렀다");
                    }
                },
                Duration.ofDays(7),
                0.6,
                0.7,
                0.1,
                20,
                5,
                5);
        ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
            @Override
            public UUID update(ScheduleProposal proposal, UUID targetId) {
                applied.add(proposal);
                return targetId;
            }

            @Override
            public UUID cancel(ScheduleProposal proposal, UUID targetId) {
                applied.add(proposal);
                return targetId;
            }

            @Override
            public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
                throw new AssertionError("이 시험은 하위 작업을 건드리지 않는다");
            }

            @Override
            public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
                throw new AssertionError("이 시험은 하위 작업을 건드리지 않는다");
            }
        };
        return new ScheduleInterpretationService(
                AnsweringReader.of(request -> new AiResponse(answer, "test-model")),
                proposals,
                policy,
                (proposal, choices) -> {
                    applied.add(proposal);
                    return UUID.randomUUID();
                },
                mutations,
                targets,
                new DetectDuplicateSchedule(Duration.ofMinutes(10), (userId, reference, limit) -> List.of(), 10),
                userId -> SEOUL,
                new InMemoryScheduleStepsLookup(),
                5,
                Clock.fixed(NOW, ZoneOffset.UTC),
                new InMemoryCancelledScheduleArchive(),
                new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
                com.jaeychoi.omnime.domain.interpretation.proposal.CategoryNameLookup.NONE,
                new AnswerCalendarView(new FixedCalendarViewLookup()),
                this::createdOf,
                (userId, kind) -> java.util.Optional.empty());
    }

    private Map<UUID, UUID> createdOf(UUID userId, Collection<UUID> proposalIds) {
        return proposalIds.stream()
                .filter(created::containsKey)
                .collect(Collectors.toMap(Function.identity(), created::get));
    }

    private UUID owned(String title) {
        return writableSchedule(title, false);
    }

    private UUID shared(String title) {
        return writableSchedule(title, true);
    }

    private UUID writableSchedule(String title, boolean shared) {
        UUID id = UUID.randomUUID();
        OffsetDateTime start = OffsetDateTime.parse("2026-10-06T10:00+09:00");
        writable.put(
                id,
                new ScheduleTargetCandidate(
                        id,
                        title,
                        null,
                        start,
                        start.plusHours(1),
                        false,
                        InterpretationOrigin.direct(),
                        false,
                        false,
                        null,
                        shared));
        return id;
    }

    /** 고른 일정만 있는 번호 표. */
    private static EarlierConversation picked(EarlierItem... items) {
        return new EarlierConversation(
                List.of(),
                List.of(items).stream().map(item -> new EarlierEntry(item, "줄")).toList());
    }

    /** 표만 쓰는 앞 턴. 글은 번호를 푸는 데 쓰이지 않는다. */
    private static EarlierConversation earlier(EarlierItem... items) {
        return new EarlierConversation(List.of(new EarlierTurn(
                List.of("앞의 말"),
                List.of(items).stream().map(item -> new EarlierEntry(item, "줄")).toList())));
    }

    private static ScheduleDraft draft(String title, String start, String end) {
        return new ScheduleDraft(
                title,
                OffsetDateTime.parse(start),
                null,
                null,
                null,
                OffsetDateTime.parse(end),
                false,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null);
    }
}

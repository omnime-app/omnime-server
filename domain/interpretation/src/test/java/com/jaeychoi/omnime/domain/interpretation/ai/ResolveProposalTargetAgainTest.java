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
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetNotFoundReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotSearchableException;

/**
 * 찾다가 고장 난 제안을 <b>같은 조건으로 다시 찾는다.</b> AI는 부르지 않는다 — 저장해 둔 조건으로 조회와 판정만
 * 다시 돈다.
 */
class ResolveProposalTargetAgainTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T00:00:00Z");
    private static final OffsetDateTime DAY_START = OffsetDateTime.parse("2026-09-25T00:00:00+09:00");
    private static final ScheduleReference TOMORROW =
            new ScheduleReference(ReferenceScope.ONE, null, DAY_START, DAY_START.plusDays(1), null, null);

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleReference> looked = new ArrayList<>();
    private List<ScheduleTargetCandidate> onTheCalendar = List.of();

    private final ResolveProposalTargetAgain again = new ResolveProposalTargetAgain(
            proposals,
            new ResolveScheduleTarget(
                    (userId, reference, limit) -> {
                        looked.add(reference);
                        return onTheCalendar;
                    },
                    new NoEmbeddings(),
                    Duration.ofDays(7),
                    0.6,
                    0.7,
                    0.1,
                    20,
                    5,
                    5),
            userId -> ZoneId.of("Asia/Seoul"),
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void searchesAgainWithTheStoredConditionAndAsksBeforeApplying() {
        UUID meeting = UUID.randomUUID();
        onTheCalendar = List.of(candidate(meeting, false));
        ScheduleProposal failed = proposals.save(lookupFailed(ProposalType.UPDATE));

        ScheduleProposal found = again.resolve(USER_ID, failed.id());

        assertThat(looked).containsExactly(TOMORROW);
        assertThat(found.targetScheduleIds()).containsExactly(meeting);
        assertThat(found.status()).as("찾았어도 반영하지 않는다 — 사용자가 카드를 보고 수락한다").isEqualTo(ProposalStatus.PENDING);
        assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(found.targetSearch().notFoundReason()).isNull();
        assertThat(found.targetSearch().reference()).as("조건은 그대로 남는다").isEqualTo(TOMORROW);
        assertThat(proposals
                        .findByIdAndUserId(failed.id(), USER_ID)
                        .orElseThrow()
                        .targetScheduleIds())
                .containsExactly(meeting);
    }

    /** 다시 찾아도 여럿이면 고르게 한다. 후보가 제안에 실린다. */
    @Test
    void offersCandidatesWhenTheSearchStillCannotDecide() {
        onTheCalendar = List.of(candidate(UUID.randomUUID(), false), candidate(UUID.randomUUID(), false));

        ScheduleProposal found = again.resolve(
                USER_ID, proposals.save(lookupFailed(ProposalType.CANCEL)).id());

        assertThat(found.targetScheduleIds()).isEmpty();
        assertThat(found.targetCandidateIds()).hasSize(2);
        assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_AMBIGUOUS);
    }

    /** 다시 찾아도 없으면 까닭을 새로 적는다. 고장이 아니라 정말 없는 것이었다. */
    @Test
    void recordsTheNewReasonWhenThereIsStillNothing() {
        ScheduleProposal found = again.resolve(
                USER_ID, proposals.save(lookupFailed(ProposalType.UPDATE)).id());

        assertThat(found.reviewReason()).isEqualTo(ProposalReviewReason.TARGET_NOT_FOUND);
        assertThat(found.targetSearch().notFoundReason()).isEqualTo(TargetNotFoundReason.NOTHING_THERE);
    }

    /** 서버가 이미 정한 대상은 다시 찾지 않는다. 사용자가 본 대상이 말없이 바뀌면 안 된다. */
    @Test
    void refusesAProposalWhoseTargetIsAlreadyDecided() {
        ScheduleProposal decided =
                proposals.save(proposal(ProposalType.UPDATE, List.of(UUID.randomUUID()), null, searchable(null)));

        assertThatThrownBy(() -> again.resolve(USER_ID, decided.id()))
                .isInstanceOf(ScheduleProposalTargetAlreadyChosenException.class);
        assertThat(looked).isEmpty();
    }

    @Test
    void refusesAProposalThatIsNoLongerPending() {
        ScheduleProposal rejected =
                proposals.save(lookupFailed(ProposalType.UPDATE).rejected());

        assertThatThrownBy(() -> again.resolve(USER_ID, rejected.id()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
    }

    /** 조건을 남기기 전의 제안은 다시 찾을 재료가 없다. 원문을 다시 해석하지 않는다 — 그것은 AI를 부르는 일이다. */
    @Test
    void refusesAProposalThatKeptNoCondition() {
        ScheduleProposal old = proposals.save(
                proposal(ProposalType.UPDATE, List.of(), ProposalReviewReason.TARGET_NOT_FOUND, TargetSearch.none()));

        assertThatThrownBy(() -> again.resolve(USER_ID, old.id()))
                .isInstanceOf(ScheduleProposalTargetNotSearchableException.class);
    }

    @Test
    void hidesAnotherUsersProposal() {
        ScheduleProposal mine = proposals.save(lookupFailed(ProposalType.UPDATE));

        assertThatThrownBy(() -> again.resolve(UUID.randomUUID(), mine.id()))
                .isInstanceOf(ScheduleProposalNotFoundException.class);
    }

    private static ScheduleProposal lookupFailed(ProposalType type) {
        return proposal(
                type, List.of(), ProposalReviewReason.TARGET_NOT_FOUND, searchable(TargetNotFoundReason.LOOKUP_FAILED));
    }

    private static TargetSearch searchable(TargetNotFoundReason reason) {
        return new TargetSearch(TOMORROW, InterpretationOrigin.direct(), reason, List.of());
    }

    private static ScheduleProposal proposal(
            ProposalType type, List<UUID> targets, ProposalReviewReason reason, TargetSearch search) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                type == ProposalType.UPDATE ? DAY_START.plusHours(16) : null,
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
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        type,
                        targets,
                        List.of(),
                        reason,
                        0.9,
                        false,
                        "내일 회의 4시로",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .withTargetSearch(search);
    }

    private static ScheduleTargetCandidate candidate(UUID id, boolean recurring) {
        return new ScheduleTargetCandidate(
                id, "회의", null, DAY_START.plusHours(15), InterpretationOrigin.direct(), recurring);
    }

    /** 검색어가 없는 조건이라 잴 일이 없다. 불리면 시험이 틀린 것이다. */
    private static final class NoEmbeddings implements EmbeddingGateway {

        @Override
        public String model() {
            return "none";
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
            throw new AssertionError("다시 찾기에 검색어가 없으면 임베딩을 부르지 않는다");
        }
    }
}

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
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.TargetSearch;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotContinuableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNothingLeftException;

/**
 * "전부" 취소가 상한에서 잘렸을 때 남은 것을 다음 묶음으로 꺼낸다. AI는 부르지 않는다 — 저장한 조건으로 찾기만 다시
 * 돌고, 같은 묶음이 이미 가리킨 일정은 뺀다.
 */
class ContinueScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T00:00:00Z");
    private static final OffsetDateTime WEEK_START = OffsetDateTime.parse("2026-09-21T00:00:00+09:00");

    /** "이번 주 일정 전부 취소". 검색어가 없어 조건을 통과한 것이 곧 대상이다. */
    private static final ScheduleReference THIS_WEEK =
            new ScheduleReference(ReferenceScope.ALL, null, WEEK_START, WEEK_START.plusDays(7), null, null);

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private List<ScheduleTargetCandidate> onTheCalendar = List.of();

    private final ContinueScheduleProposal continuing = new ContinueScheduleProposal(
            proposals,
            new ResolveScheduleTarget(
                    (userId, reference, limit) ->
                            onTheCalendar.stream().limit(limit).toList(),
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
    void makesTheNextBatchWithoutWhatTheFirstProposalAlreadyShows() {
        List<UUID> meetings = meetings(8);
        ScheduleProposal first = proposals.save(truncatedCancel(meetings.subList(0, 5), 3));

        ScheduleProposal next = continuing.next(USER_ID, first.id());

        assertThat(next.id()).isNotEqualTo(first.id());
        assertThat(next.type()).isEqualTo(ProposalType.CANCEL);
        assertThat(next.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(next.reviewReason()).as("여러 건을 지우는 취소는 언제나 묻는다").isEqualTo(ProposalReviewReason.AUTOMATION_MODE);
        assertThat(next.targetScheduleIds()).containsExactlyElementsOf(meetings.subList(5, 8));
        assertThat(next.targetSearch().remainingCount()).isZero();
        assertThat(next.truncated()).isFalse();
        assertThat(next.targetSearch().reference()).isEqualTo(THIS_WEEK);
        assertThat(next.groupId()).isNotNull();
        assertThat(proposals
                        .findByIdAndUserId(first.id(), USER_ID)
                        .orElseThrow()
                        .groupId())
                .as("혼자였던 원래 제안도 같은 묶음에 든다 — 기록에서 한 요청의 결과로 보인다")
                .isEqualTo(next.groupId());
    }

    /** 다음 묶음도 상한을 넘으면 다시 잘리고, 남은 수를 싣는다. 한 번 더 이어서 불러올 수 있다. */
    @Test
    void cutsTheNextBatchAtTheLimitTooAndCanGoOn() {
        List<UUID> meetings = meetings(12);
        ScheduleProposal first = proposals.save(truncatedCancel(meetings.subList(0, 5), 7));

        ScheduleProposal second = continuing.next(USER_ID, first.id());
        ScheduleProposal third = continuing.next(USER_ID, second.id());

        assertThat(second.targetScheduleIds()).containsExactlyElementsOf(meetings.subList(5, 10));
        assertThat(second.targetSearch().remainingCount()).isEqualTo(2);
        assertThat(second.truncated()).isTrue();
        assertThat(third.targetScheduleIds()).containsExactlyElementsOf(meetings.subList(10, 12));
        assertThat(third.groupId()).isEqualTo(second.groupId());
    }

    /** 수락해 지운 일정은 이미 달력에 없다. 원래 제안을 수락한 뒤에도 이어서 불러올 수 있다. */
    @Test
    void continuesAfterTheFirstBatchWasAccepted() {
        List<UUID> meetings = meetings(7);
        ScheduleProposal first = proposals.save(truncatedCancel(List.of(), 2).accepted());
        onTheCalendar = onTheCalendar.subList(5, 7);

        ScheduleProposal next = continuing.next(USER_ID, first.id());

        assertThat(next.targetScheduleIds()).containsExactlyElementsOf(meetings.subList(5, 7));
    }

    @Test
    void saysNothingIsLeftWhenTheProposalWasNotCut() {
        meetings(3);
        ScheduleProposal whole = proposals.save(truncatedCancel(List.of(UUID.randomUUID()), 0));

        assertThatThrownBy(() -> continuing.next(USER_ID, whole.id()))
                .isInstanceOf(ScheduleProposalNothingLeftException.class);
    }

    /** 그 사이 남은 것을 사용자가 다 지웠다. */
    @Test
    void saysNothingIsLeftWhenEverythingIsAlreadyShown() {
        List<UUID> meetings = meetings(5);
        ScheduleProposal first = proposals.save(truncatedCancel(meetings, 3));

        assertThatThrownBy(() -> continuing.next(USER_ID, first.id()))
                .isInstanceOf(ScheduleProposalNothingLeftException.class);
    }

    @Test
    void refusesWhatCannotBeContinued() {
        ScheduleProposal update = proposals.save(proposal(ProposalType.UPDATE, List.of(), 3));
        ScheduleProposal rejected = proposals.save(truncatedCancel(List.of(), 3).rejected());
        ScheduleProposal noCondition = proposals.save(proposal(ProposalType.CANCEL, List.of(), 0));

        assertThatThrownBy(() -> continuing.next(USER_ID, update.id()))
                .isInstanceOf(ScheduleProposalNotContinuableException.class);
        assertThatThrownBy(() -> continuing.next(USER_ID, rejected.id()))
                .isInstanceOf(ScheduleProposalNotContinuableException.class);
        assertThatThrownBy(() -> continuing.next(USER_ID, noCondition.id()))
                .isInstanceOf(ScheduleProposalNotContinuableException.class);
        assertThatThrownBy(() -> continuing.next(UUID.randomUUID(), update.id()))
                .isInstanceOf(ScheduleProposalNotFoundException.class);
    }

    /** 달력에 이번 주 일정 {@code count}건을 놓고 그 id를 차례대로 돌려준다. */
    private List<UUID> meetings(int count) {
        List<ScheduleTargetCandidate> placed = new ArrayList<>();
        IntStream.range(0, count)
                .forEach(day -> placed.add(new ScheduleTargetCandidate(
                        UUID.randomUUID(),
                        "회의 " + day,
                        null,
                        WEEK_START.plusHours(9 + day),
                        InterpretationOrigin.direct(),
                        false)));
        onTheCalendar = List.copyOf(placed);
        return placed.stream().map(ScheduleTargetCandidate::scheduleId).toList();
    }

    private static ScheduleProposal truncatedCancel(List<UUID> targets, int remaining) {
        return proposal(ProposalType.CANCEL, targets, remaining)
                .withTargetSearch(new TargetSearch(
                        THIS_WEEK,
                        InterpretationOrigin.direct(),
                        null,
                        List.of(),
                        false,
                        null,
                        java.util.Map.of(),
                        remaining));
    }

    private static ScheduleProposal proposal(ProposalType type, List<UUID> targets, int remaining) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                type,
                targets,
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                remaining > 0,
                "이번 주 일정 전부 취소",
                List.of(),
                new ScheduleDraft(
                        "회의", null, null, null, null, null, null, "강남", null, null, null, null, null, null, null),
                InterpretationTrace.unknown());
    }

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
}

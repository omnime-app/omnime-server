package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.OccurrenceScope;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.OccurrenceTargetException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalOccurrenceMismatchException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;

/**
 * 반복 대상의 "이번 회차만"({@code THIS}) 수락. 범위는 수락 본문이 정하고(없으면 ALL — 옛 앱), 회차는 찾을 때 고정한 날짜 또는 앱이
 * 보낸 날짜다. 두 도메인을 잇는 실제 반영은 {@code app:api}가 하고, 여기서는 누구에게 무엇을 넘기는지를 본다.
 */
class AcceptOccurrenceScopeTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final LocalDate PINNED = LocalDate.of(2026, 9, 28);
    private static final OffsetDateTime SERIES_START = OffsetDateTime.parse("2026-09-21T10:00:00+09:00");
    private static final OffsetDateTime OCCURRENCE_START = OffsetDateTime.parse("2026-09-28T10:00:00+09:00");
    private static final java.time.Instant NOW = java.time.Instant.parse("2026-09-27T00:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();

    /** 반영할 때 받은 회차. 계열 반영이면 {@code SERIES}다. */
    private final List<String> applied = new ArrayList<>();

    private final Map<UUID, DomainFailure> failing = new HashMap<>();

    /** 날짜를 모르는 대상에 어댑터가 제안 조건으로 정해 줄 회차. */
    private final Map<UUID, LocalDate> resolvable = new HashMap<>();

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            applied.add("update SERIES");
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            applied.add("cancel SERIES");
            return targetId;
        }

        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
            failIfAsked(targetId);
            applied.add("update " + occurrence.date());
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId, Occurrence occurrence) {
            failIfAsked(targetId);
            applied.add("cancel " + occurrence.date());
            return targetId;
        }

        @Override
        public Optional<LocalDate> occurrenceFor(ScheduleProposal proposal, UUID targetId) {
            return Optional.ofNullable(resolvable.get(targetId));
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            return targetId;
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            return targetId;
        }

        private void failIfAsked(UUID targetId) {
            DomainFailure failure = failing.get(targetId);
            if (failure != null) {
                throw new OccurrenceTargetException(targetId, failure.kind());
            }
        }
    };

    private record DomainFailure(OccurrenceTargetException.Kind kind) {}

    /** 뜬 사본의 종류 — 계열 사본인지 회차 사본인지. */
    private final List<String> copies = new ArrayList<>();

    private final CancelledScheduleArchive archive = new CancelledScheduleArchive() {
        @Override
        public CancelledSchedule copyOf(UUID userId, UUID scheduleId) {
            copies.add("series");
            return new CancelledSchedule(scheduleId, "{}");
        }

        @Override
        public CancelledSchedule copyOfOccurrence(UUID userId, UUID scheduleId, LocalDate occurrenceDate) {
            copies.add("occurrence " + occurrenceDate);
            return new CancelledSchedule(scheduleId, "{\"kind\":\"occurrence\"}");
        }

        @Override
        public UUID restore(UUID userId, CancelledSchedule cancelled) {
            return cancelled.scheduleId();
        }
    };

    /** 그 회차의 지금 시각. 빈 값이면 그 회차가 지워졌다. */
    private final Map<UUID, Optional<TargetSnapshot>> occurrencesNow = new HashMap<>();

    private final TargetTimesLookup targetTimes = new TargetTimesLookup() {
        @Override
        public Map<UUID, TargetSnapshot> timesOf(UUID userId, java.util.Collection<UUID> scheduleIds) {
            return Map.of(TARGET, new TargetSnapshot(SERIES_START, SERIES_START.plusHours(1), false));
        }

        @Override
        public Map<UUID, Optional<TargetSnapshot>> occurrenceTimesOf(UUID userId, Map<UUID, LocalDate> occurrences) {
            return occurrencesNow;
        }
    };

    private final AcceptScheduleProposal accept = new AcceptScheduleProposal(
            proposals,
            (userId, categoryId) -> {},
            (proposal, choices) -> UUID.randomUUID(),
            mutations,
            new InMemoryScheduleStepsLookup(),
            (userId, scheduleIds) -> Map.of(),
            targetTimes,
            archive,
            new UndoWindow(java.time.Duration.ofDays(7), java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC)));

    /** 옛 앱은 범위를 보내지 않는다 — 모든 회차에 반영한다. 그 카드는 "모든 회차가 함께 바뀌어요"를 보여 준다. */
    @Test
    void withoutAScopeTheWholeSeriesChanges() {
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.CANCEL));

        accept.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(applied).containsExactly("cancel SERIES");
        assertThat(copies).containsExactly("series");
    }

    /** THIS면 찾을 때 고정한 회차에 반영하고, 되돌리기 사본은 그 회차의 것이다. */
    @Test
    void thisOccurrenceUsesThePinnedDate() {
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.CANCEL));

        accept.accept(USER_ID, proposal.id(), scope(OccurrenceScope.THIS, Map.of()));

        assertThat(applied).containsExactly("cancel " + PINNED);
        assertThat(copies).containsExactly("occurrence " + PINNED);
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .undo()
                        .hasCopies())
                .isTrue();
    }

    /** 고정한 날짜가 시간이 지나도 바뀌지 않는다 — 일요일에 받은 "회의 취소"를 화요일에 수락해도 같은 회차다. */
    @Test
    void theSameDateHoldsWheneverItIsAccepted() {
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.UPDATE));

        accept.accept(USER_ID, proposal.id(), scope(OccurrenceScope.THIS, Map.of(TARGET, PINNED)));

        assertThat(applied).containsExactly("update " + PINNED);
    }

    /** 고정하지 못한 대상은 앱이 카드에 보여 준 날짜를 쓴다. */
    @Test
    void anUnpinnedTargetUsesTheDateTheAppSent() {
        ScheduleProposal proposal = proposals.save(
                withSnapshot(ProposalType.UPDATE, new TargetSnapshot(SERIES_START, SERIES_START.plusHours(1), false)));

        accept.accept(USER_ID, proposal.id(), scope(OccurrenceScope.THIS, Map.of(TARGET, LocalDate.of(2026, 10, 5))));

        assertThat(applied).containsExactly("update 2026-10-05");
    }

    /**
     * 고정도 안 됐고 앱도 날짜를 보내지 않은 대상(검색에서 고른 일정)은 제안 조건으로 회차를 정한다 — "어느 회차인지 알 수
     * 없어요"로 떨어지지 않는다. 앱이 날짜를 보내면 그것이 이긴다.
     */
    @Test
    void resolvesTheOccurrenceOfAChosenTargetWhenNoDateCame() {
        resolvable.put(TARGET, LocalDate.of(2026, 10, 12));
        ScheduleProposal unpinned = proposals.save(
                withSnapshot(ProposalType.CANCEL, new TargetSnapshot(SERIES_START, SERIES_START.plusHours(1), false)));
        ScheduleProposal sent = proposals.save(
                withSnapshot(ProposalType.CANCEL, new TargetSnapshot(SERIES_START, SERIES_START.plusHours(1), false)));

        accept.accept(USER_ID, unpinned.id(), scope(OccurrenceScope.THIS, Map.of()));
        accept.accept(USER_ID, sent.id(), scope(OccurrenceScope.THIS, Map.of(TARGET, LocalDate.of(2026, 10, 5))));

        assertThat(applied).containsExactly("cancel 2026-10-12", "cancel 2026-10-05");
        assertThat(copies).containsExactly("occurrence 2026-10-12", "occurrence 2026-10-05");
    }

    /** 고정한 날짜와 다른 날짜가 오면 반영하지 않는다 — 앱이 오래된 카드를 보고 있다. 제안은 대기 그대로다. */
    @Test
    void refusesADateThatDiffersFromThePinnedOne() {
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.CANCEL));

        assertThatThrownBy(() -> accept.accept(
                        USER_ID, proposal.id(), scope(OccurrenceScope.THIS, Map.of(TARGET, LocalDate.of(2026, 10, 5)))))
                .isInstanceOf(ScheduleProposalOccurrenceMismatchException.class);
        assertThat(applied).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 회차 단위로 견준다 — 그 회차가 옮겨졌으면 409이고 details에 원래 날짜가 실린다. */
    @Test
    void checksStalenessPerOccurrence() {
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.UPDATE));
        occurrencesNow.put(
                TARGET,
                Optional.of(new TargetSnapshot(OCCURRENCE_START.plusHours(4), OCCURRENCE_START.plusHours(5), false)));

        assertThatThrownBy(() -> accept.accept(USER_ID, proposal.id(), staleChecked(OccurrenceScope.THIS)))
                .isInstanceOfSatisfying(ScheduleProposalTargetChangedException.class, e -> {
                    assertThat(e.changes()).hasSize(1);
                    assertThat(e.changes().getFirst().occurrenceDate()).isEqualTo(PINNED);
                    assertThat(e.changes().getFirst().occurrenceCancelled()).isFalse();
                });
    }

    /** 그 회차가 그사이 지워졌으면 변경 제안은 묻고(now 없이), 취소 제안은 바라던 상태라 묻지 않는다. */
    @Test
    void aCancelledOccurrenceIsAChangeForUpdatesButNotForCancels() {
        occurrencesNow.put(TARGET, Optional.empty());
        ScheduleProposal update = proposals.save(pinned(ProposalType.UPDATE));
        ScheduleProposal cancel = proposals.save(pinned(ProposalType.CANCEL));

        assertThatThrownBy(() -> accept.accept(USER_ID, update.id(), staleChecked(OccurrenceScope.THIS)))
                .isInstanceOfSatisfying(ScheduleProposalTargetChangedException.class, e -> {
                    assertThat(e.changes().getFirst().now()).isNull();
                    assertThat(e.changes().getFirst().occurrenceCancelled()).isTrue();
                });
        accept.accept(USER_ID, cancel.id(), staleChecked(OccurrenceScope.THIS));
        assertThat(applied).containsExactly("cancel " + PINNED);
    }

    /** ALL이면 회차가 아니라 계열 시각으로 견준다 — 계열이 그대로면 반영한다. */
    @Test
    void allOccurrencesComparesTheSeries() {
        occurrencesNow.put(TARGET, Optional.empty());
        ScheduleProposal proposal = proposals.save(pinned(ProposalType.UPDATE));

        accept.accept(USER_ID, proposal.id(), staleChecked(OccurrenceScope.ALL));

        assertThat(applied).containsExactly("update SERIES");
    }

    /** 회차에 반영하지 못한 까닭은 사용자에게 보일 말로 실패 목록에 실린다. 대상이 모두 실패하면 그 예외가 나간다. */
    @Test
    void reportsWhyAnOccurrenceCouldNotBeChanged() {
        UUID other = UUID.randomUUID();
        failing.put(TARGET, new DomainFailure(OccurrenceTargetException.Kind.CATEGORY_ONLY));
        ScheduleProposal proposal = proposals.save(proposalOf(ProposalType.UPDATE, List.of(TARGET, other), Map.of()));

        ScheduleProposalAcceptResult result = accept.accept(
                USER_ID, proposal.id(), scope(OccurrenceScope.THIS, Map.of(TARGET, PINNED, other, PINNED)));

        assertThat(result.appliedScheduleIds()).containsExactly(other);
        assertThat(result.failures()).extracting(FailedScheduleTarget::reason).containsExactly("종류는 회차마다 바꿀 수 없어요.");

        failing.put(other, new DomainFailure(OccurrenceTargetException.Kind.UNKNOWN));
        ScheduleProposal again = proposals.save(proposalOf(ProposalType.UPDATE, List.of(other), Map.of()));
        assertThatThrownBy(() -> accept.accept(USER_ID, again.id(), scope(OccurrenceScope.THIS, Map.of())))
                .isInstanceOf(OccurrenceTargetException.class);
        assertThat(proposals
                        .findByIdAndUserId(again.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    private static ScheduleAcceptChoices scope(OccurrenceScope scope, Map<UUID, LocalDate> dates) {
        return new ScheduleAcceptChoices(null, List.of(), List.of(), List.of(), false, scope, dates);
    }

    private static ScheduleAcceptChoices staleChecked(OccurrenceScope scope) {
        return new ScheduleAcceptChoices(null, List.of(), List.of(), List.of(), true, scope, Map.of());
    }

    /** 찾을 때 9/28 회차를 고정한 제안. */
    /**
     * 반복 계열에 날짜를 못 박은 변경({@code SERIES_DATE_FIXED}, 결정 11)은 범위 없이 수락하면 이번 회차만이다 — 옛 앱도 이 길이라 계열
     * 전체가 옮겨져 앞 회차가 사라지는 일이 없다.
     */
    @Test
    void aFixedDateOnASeriesWithoutAScopeChangesOnlyThePinnedOccurrence() {
        ScheduleProposal proposal = proposals.save(seriesDateFixed());

        accept.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(applied).containsExactly("update " + PINNED);
    }

    /** 앱이 모든 회차를 골라 보내면 계열 전체다. */
    @Test
    void aFixedDateOnASeriesWithAnAllScopeChangesTheSeries() {
        ScheduleProposal proposal = proposals.save(seriesDateFixed());

        accept.accept(USER_ID, proposal.id(), scope(OccurrenceScope.ALL, Map.of()));

        assertThat(applied).containsExactly("update SERIES");
    }

    private ScheduleProposal seriesDateFixed() {
        ScheduleProposal pinned = pinned(ProposalType.UPDATE);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(TARGET),
                        List.of(),
                        ProposalReviewReason.CHANGE_UNCLEAR,
                        0.92,
                        false,
                        "회의 10월 5일로",
                        List.of(),
                        new ScheduleDraft(
                                "회의",
                                null,
                                LocalDate.of(2026, 10, 5),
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
                                null),
                        InterpretationTrace.unknown())
                .withTargetSearch(pinned.targetSearch().withChangeUnclear(ChangeUnclearReason.SERIES_DATE_FIXED));
    }

    private static ScheduleProposal pinned(ProposalType type) {
        return withSnapshot(
                type,
                new TargetSnapshot(
                        SERIES_START,
                        SERIES_START.plusHours(1),
                        false,
                        PINNED,
                        OCCURRENCE_START,
                        OCCURRENCE_START.plusHours(1),
                        false));
    }

    private static ScheduleProposal withSnapshot(ProposalType type, TargetSnapshot snapshot) {
        return proposalOf(type, List.of(TARGET), Map.of(TARGET, snapshot));
    }

    private static ScheduleProposal proposalOf(
            ProposalType type, List<UUID> targets, Map<UUID, TargetSnapshot> snapshots) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", null, null, null, null, null, null, "회의실 B", null, null, null, null, null, null, null);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        type,
                        targets,
                        List.of(),
                        null,
                        0.92,
                        false,
                        "이번 주 회의만 취소",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .withTargetSearch(new TargetSearch(null, null, null, List.of(), false, null, snapshots));
    }
}

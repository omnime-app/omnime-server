package com.jaeychoi.omnime.domain.interpretation.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InvalidInterpretationHistoryCursorException;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.RoomJobs;
import com.jaeychoi.omnime.domain.interpretation.proposal.DismissedProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.FixedCalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.domain.interpretation.view.NumberedEntry;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.UserLimit;

/**
 * 오늘의 AI 대화 — 어느 요청이 턴이 되는지, "오늘"이 사용자 시간대의 0시부터인지, 턴마다 무엇이 실리는지, 그리고 한 페이지가 제안을
 * 턴마다 따로 묻지 않는지.
 */
class ListAiConversationTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 서울 12시. 서울의 오늘 0시는 전날 15:00Z다 — UTC의 날짜 경계와 아홉 시간 어긋난다. */
    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");

    private static final Instant TODAY_START = Instant.parse("2026-09-27T15:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryScheduleProposals stored = new InMemoryScheduleProposals();
    private final CountingProposals proposals = new CountingProposals(stored);
    private final InterpretationQuota quota = new InterpretationQuota(
            jobs, new CalendarMonthQuotaPeriods(userId -> SEOUL, Clock.fixed(NOW, ZoneOffset.UTC)), (UserLimit)
                    userId -> 10);
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();
    private final ListAiConversation conversation = new ListAiConversation(
            jobs,
            new ListRequestProposals(jobs, proposals),
            quota,
            new ConversationWindow(jobs, userId -> SEOUL, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofHours(1)),
            new ListRequestViews(views, calendar),
            proposals);

    /**
     * 대화는 서울의 오늘 0시부터다 — UTC로는 전날 15:00Z라 UTC 날짜로 자르면 아홉 시간이 어긋난다. 어제 밤 9시의 말은 오늘 0시의
     * 말과 세 시간 떨어져 있어 다른 대화다. 어디까지 늘리는지는 {@link ConversationWindowTest}가 본다.
     */
    @Test
    void showsOnlyTheCurrentConversationInTheUsersTimezone() {
        jobs.save(typed("어제 밤", TODAY_START.minus(Duration.ofHours(3))));
        InterpretationJob midnight = jobs.save(typed("자정", TODAY_START));
        InterpretationJob noon = jobs.save(typed("점심", NOW));

        assertThat(conversation.today(USER_ID, null).content())
                .extracting(turn -> turn.request().id())
                .containsExactly(noon.id(), midnight.id());
    }

    /** 자정을 넘겨 이어진 대화는 한 대화다 — 어제 23:50의 말이 오늘 00:05의 말과 함께 나온다. */
    @Test
    void keepsAChatThatRanAcrossMidnightTogether() {
        InterpretationJob beforeMidnight = jobs.save(typed("23:50", TODAY_START.minus(Duration.ofMinutes(10))));
        InterpretationJob afterMidnight = jobs.save(typed("00:05", TODAY_START.plus(Duration.ofMinutes(5))));

        assertThat(conversation.today(USER_ID, null).content())
                .extracting(turn -> turn.request().id())
                .containsExactly(afterMidnight.id(), beforeMidnight.id());
    }

    @Test
    void pagesTenTurnsAtATimeNewestFirst() {
        List<UUID> sent = IntStream.range(0, 12)
                .mapToObj(index -> jobs.save(typed("말 " + index, NOW)).id())
                .toList();

        CursorPage<AiConversationTurn> first = conversation.today(USER_ID, null);
        CursorPage<AiConversationTurn> second = conversation.today(USER_ID, first.nextCursor());

        assertThat(first.content()).hasSize(ListAiConversation.PAGE_SIZE);
        assertThat(first.hasNext()).isTrue();
        assertThat(first.content().getFirst().request().id()).isEqualTo(sent.getLast());
        assertThat(second.content()).extracting(turn -> turn.request().id()).containsExactly(sent.get(1), sent.get(0));
        assertThat(second.hasNext()).isFalse();
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void refusesACursorItDidNotMake() {
        assertThatThrownBy(() -> conversation.today(USER_ID, "not-a-cursor"))
                .isInstanceOf(InvalidInterpretationHistoryCursorException.class);
    }

    /** 대화 화면에서 한 일만 턴이다 — 글·사진·음성·메모, 기다리는 묶음, 붙잡힌 것, AI 분석. */
    @Test
    void includesWhatWasSentFromTheAiScreenAndTheAnalyzeButton() {
        UUID scheduleId = UUID.randomUUID();
        List<InterpretationJob> turns = List.of(
                typed("글", NOW),
                sent(
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, null, List.of("me/a.png"), List.of(), NOW, null)),
                sent(
                        InterpretationEntryPoint.VOICE,
                        new InterpretationMessage(null, "말", List.of(), List.of(), NOW, null)),
                sent(
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(
                                null,
                                null,
                                List.of(),
                                List.of(new WrittenNote("메모", NOW.minusSeconds(600))),
                                NOW,
                                null)),
                typed("기다리는 것", NOW).waiting(),
                typed("붙잡힌 것", NOW).held(),
                InterpretationJob.analysis(USER_ID, scheduleId, "메모", NOW));
        turns.forEach(jobs::save);

        assertThat(turns).allMatch(InterpretationJob::inConversation);
        assertThat(conversation.today(USER_ID, null).content())
                .extracting(turn -> turn.request().id())
                .containsExactlyInAnyOrderElementsOf(
                        turns.stream().map(InterpretationJob::id).toList());
    }

    /** 공유하기·메신저·다시 보내기는 기록 화면의 것이다. */
    @Test
    void leavesOutSharesMessengerAndRetries() {
        InterpretationJob original = jobs.save(typed("원본", NOW));
        List<InterpretationJob> others = List.of(
                sent(
                        InterpretationEntryPoint.SHARE,
                        new InterpretationMessage(null, "공유", List.of(), List.of(), NOW, null)),
                RoomJobs.single(USER_ID, "slack", "단톡방", NOW),
                InterpretationJob.retryOf(original, "보충", NOW));
        others.forEach(jobs::save);

        assertThat(others).noneMatch(InterpretationJob::inConversation);
        assertThat(conversation.today(USER_ID, null).content())
                .extracting(turn -> turn.request().id())
                .containsExactly(original.id());
    }

    /** 앞의 것을 읽는 동안 보낸 말은 한 턴에 보낸 차례로 모인다. */
    @Test
    void carriesEveryMessageOfABundleInTheOrderSent() {
        InterpretationJob bundle = jobs.save(typed("내일 3시 회의", NOW)
                .waiting()
                .gathering(new InterpretationMessage(null, "장소는 강남", List.of(), List.of(), NOW.plusSeconds(5), null)));

        AiConversationTurn turn = onlyTurn();

        assertThat(turn.request().id()).isEqualTo(bundle.id());
        assertThat(turn.request().status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(turn.request().messages())
                .extracting(InterpretationMessage::text)
                .containsExactly("내일 3시 회의", "장소는 강남");
        assertThat(turn.resetsAt()).isNull();
    }

    /** 붙잡힌 턴은 한도가 다시 차는 때를 든다 — 보관함이 주는 값과 같다. 다른 턴에는 없다. */
    @Test
    void tellsAHeldTurnWhenTheQuotaComesBack() {
        InterpretationJob held = jobs.save(typed("붙잡힌 것", NOW).held());
        InterpretationJob sentLater = jobs.save(typed("보낸 것", NOW));

        List<AiConversationTurn> turns = conversation.today(USER_ID, null).content();

        assertThat(turns).extracting(turn -> turn.request().id()).containsExactly(sentLater.id(), held.id());
        assertThat(turns.getLast().resetsAt()).isEqualTo(quota.resetsAt(USER_ID));
        assertThat(turns.getFirst().resetsAt()).isNull();
    }

    @Test
    void showsWhyATurnEndedWithoutProposals() {
        InterpretationJob chat = jobs.save(typed("안녕", NOW));
        jobs.claim(chat.id(), NOW);
        jobs.finishNoSchedule(chat.id(), InterpretationFailureReason.NOT_SCHEDULE_TALK, NOW);

        AiConversationTurn turn = onlyTurn();

        assertThat(turn.request().status()).isEqualTo(InterpretationJobStatus.NO_SCHEDULE);
        assertThat(turn.request().failureReason()).isEqualTo(InterpretationFailureReason.NOT_SCHEDULE_TALK);
        assertThat(turn.proposals()).isEmpty();
        assertThat(turn.truncated()).isFalse();
    }

    /** 수락·거절한 것도 대화에 남은 답이다. 찾은 것이 내민 것보다 많았으면 그렇다고 말한다. */
    @Test
    void keepsEveryProposalWhateverItsStatusAndSaysWhenTheAnswerWasCut() {
        UUID groupId = UUID.randomUUID();
        ScheduleProposal accepted = stored.save(proposal(groupId, true));
        ScheduleProposal rejected = stored.save(proposal(groupId, true));
        ScheduleProposal pending = stored.save(proposal(groupId, true));
        stored.compareAndSetStatus(accepted.id(), USER_ID, ProposalStatus.PENDING, ProposalStatus.ACCEPTED);
        stored.compareAndSetStatus(rejected.id(), USER_ID, ProposalStatus.PENDING, ProposalStatus.REJECTED);
        done(typed("시간표", NOW), accepted.id());

        AiConversationTurn turn = onlyTurn();

        assertThat(turn.proposals())
                .extracting(ScheduleProposal::id, ScheduleProposal::status)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(accepted.id(), ProposalStatus.ACCEPTED),
                        org.assertj.core.groups.Tuple.tuple(rejected.id(), ProposalStatus.REJECTED),
                        org.assertj.core.groups.Tuple.tuple(pending.id(), ProposalStatus.PENDING));
        assertThat(turn.truncated()).isTrue();
    }

    /** 턴이 몇이든 제안은 한 번에 묻는다 — 턴마다 물으면 한 페이지가 N+1이다. 제안은 제 턴에만 붙는다. */
    @Test
    void readsTheProposalsOfTheWholePageAtOnce() {
        List<UUID> firsts = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            UUID groupId = UUID.randomUUID();
            ScheduleProposal first = stored.save(proposal(groupId, false));
            stored.save(proposal(groupId, false));
            done(typed("요청 " + index, NOW), first.id());
            firsts.add(first.id());
        }
        ScheduleProposal single = stored.save(proposal(null, false));
        done(typed("한 건", NOW), single.id());

        List<AiConversationTurn> turns = conversation.today(USER_ID, null).content();

        assertThat(proposals.groupMemberReads).isEqualTo(1);
        assertThat(turns.getFirst().proposals())
                .extracting(ScheduleProposal::id)
                .containsExactly(single.id());
        assertThat(turns.subList(1, turns.size())).allSatisfy(turn -> {
            assertThat(turn.proposals()).hasSize(2);
            assertThat(turn.proposals())
                    .extracting(ScheduleProposal::id)
                    .contains(turn.request().interpretationId());
        });
    }

    /**
     * 달력에 물은 턴은 답을 <b>지금 모습으로</b> 싣는다. 답을 남긴 뒤 옮긴 일정은 옮긴 시각이고, 지워진 일정의 줄은 빠지되 남은 줄의
     * 번호는 그대로다 — 사용자가 본 "3번"은 계속 3번이다.
     */
    @Test
    void drawsAViewWithCurrentValuesAndKeepsNumbersWhenAnItemIsGone() {
        CalendarEntry dentist = entry("치과", "2026-10-06T10:00:00+09:00");
        CalendarEntry lunch = entry("점심", "2026-10-06T12:00:00+09:00");
        CalendarEntry meeting = entry("회의", "2026-10-06T15:00:00+09:00");
        calendar.with(dentist).with(lunch).with(meeting);
        InterpretationJob asked = typed("10월 6일 일정 뭐 있어?", NOW);
        done(asked, null);
        views.save(asked.id(), answer(7, dentist.item(), lunch.item(), meeting.item()));
        calendar.remove(lunch.item());
        CalendarEntry moved = entry(meeting.scheduleId(), "회의", "2026-10-06T17:00:00+09:00");
        calendar.remove(meeting.item());
        calendar.with(moved);

        AiConversationTurn turn = onlyTurn();

        assertThat(turn.request().status()).isEqualTo(InterpretationJobStatus.DONE);
        assertThat(turn.proposals()).isEmpty();
        assertThat(turn.view().total()).isEqualTo(7);
        assertThat(turn.view().conditions().from()).isEqualTo(java.time.LocalDate.of(2026, 10, 6));
        assertThat(turn.view().items()).extracting(NumberedEntry::number).containsExactly(1, 3);
        assertThat(turn.view().items().get(1).entry().startAt())
                .isEqualTo(OffsetDateTime.parse("2026-10-06T17:00:00+09:00"));
    }

    /** 턴이 몇이든 보기의 답은 한 번, 그 줄들의 지금 모습도 한 번에 읽는다. 묻지 않은 턴에는 답이 없다. */
    @Test
    void readsTheViewsOfTheWholePageAtOnce() {
        for (int index = 0; index < 4; index++) {
            CalendarEntry found = entry("일정 " + index, "2026-10-06T10:00:00+09:00");
            calendar.with(found);
            InterpretationJob asked = typed("물음 " + index, NOW);
            done(asked, null);
            views.save(asked.id(), answer(1, found.item()));
        }
        ScheduleProposal single = stored.save(proposal(null, false));
        done(typed("한 건", NOW), single.id());

        List<AiConversationTurn> turns = conversation.today(USER_ID, null).content();

        assertThat(views.reads()).hasSize(1);
        assertThat(calendar.rendered()).singleElement().satisfies(items -> assertThat(items)
                .hasSize(4));
        assertThat(turns.getFirst().view()).isNull();
        assertThat(turns.subList(1, turns.size()))
                .allSatisfy(turn -> assertThat(turn.view().items()).hasSize(1));
    }

    /**
     * "그거 넣지 마"로 앞 턴의 대기 카드를 닫은 턴은 닫은 카드(id·제목)를 든다. 앞 턴은 그 제안을 거절된 모습으로 그대로 든다. 턴이 몇이든
     * 닫은 카드는 페이지 전체를 한 번에 읽고, 닫지 않은 턴은 빈 목록이다.
     */
    @Test
    void carriesTheCardsATurnDismissedReadForTheWholePageAtOnce() {
        ScheduleProposal dentist = stored.save(proposal(null, false));
        InterpretationJob added = typed("내일 3시 치과", NOW);
        done(added, dentist.id());
        InterpretationJob dropped = typed("그거 넣지 마", NOW);
        done(dropped, null);
        stored.markDismissed(dentist.id(), USER_ID, dropped.id());
        done(typed("아무 말", NOW), null);

        List<AiConversationTurn> turns = conversation.today(USER_ID, null).content();

        assertThat(proposals.dismissedReads).isEqualTo(1);
        AiConversationTurn dismissing = turns.stream()
                .filter(turn -> turn.request().id().equals(dropped.id()))
                .findFirst()
                .orElseThrow();
        assertThat(dismissing.dismissed()).containsExactly(new DismissedProposal(dentist.id(), "회의"));
        assertThat(dismissing.proposals()).isEmpty();
        AiConversationTurn earlier = turns.stream()
                .filter(turn -> turn.request().id().equals(added.id()))
                .findFirst()
                .orElseThrow();
        assertThat(earlier.proposals()).extracting(ScheduleProposal::status).containsExactly(ProposalStatus.REJECTED);
        assertThat(earlier.dismissed()).isEmpty();
    }

    /** 남의 대화는 보이지 않는다. */
    @Test
    void showsOnlyTheCallersOwnTurns() {
        jobs.save(InterpretationJob.userSubmitted(
                UUID.randomUUID(),
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "남의 말", List.of(), List.of(), NOW, null),
                false,
                false));

        assertThat(conversation.today(USER_ID, null).content()).isEmpty();
    }

    private AiConversationTurn onlyTurn() {
        List<AiConversationTurn> turns = conversation.today(USER_ID, null).content();
        assertThat(turns).hasSize(1);
        return turns.getFirst();
    }

    private void done(InterpretationJob job, UUID interpretationId) {
        jobs.save(job);
        jobs.claim(job.id(), NOW);
        jobs.finishDone(job.id(), interpretationId, NOW);
    }

    private static CalendarEntry entry(String title, String startAt) {
        return entry(UUID.randomUUID(), title, startAt);
    }

    private static CalendarEntry entry(UUID scheduleId, String title, String startAt) {
        OffsetDateTime start = OffsetDateTime.parse(startAt);
        return new CalendarEntry(
                scheduleId, null, title, start, start.plusHours(1), false, ViewKind.PLAIN, false, false);
    }

    private static CalendarViewAnswer answer(int total, ViewItem... items) {
        return new CalendarViewAnswer(
                new ViewConditions(
                        java.time.LocalDate.of(2026, 10, 6),
                        java.time.LocalDate.of(2026, 10, 7),
                        null,
                        null,
                        null,
                        false),
                total,
                List.of(items));
    }

    private static InterpretationJob typed(String text, Instant at) {
        return sent(
                InterpretationEntryPoint.DIRECT, new InterpretationMessage(null, text, List.of(), List.of(), at, null));
    }

    private static InterpretationJob sent(InterpretationEntryPoint entryPoint, InterpretationMessage message) {
        return InterpretationJob.userSubmitted(USER_ID, entryPoint, message, false, false);
    }

    private static ScheduleProposal proposal(UUID groupId, boolean truncated) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                OffsetDateTime.of(2026, 9, 29, 6, 0, 0, 0, ZoneOffset.UTC),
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
                USER_ID,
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

    /** 묶음 읽기를 몇 번 불렀는지 센다. 나머지는 그대로 넘긴다. */
    private static final class CountingProposals implements ScheduleProposalRepository {

        private final ScheduleProposalRepository delegate;
        private int groupMemberReads;
        private int dismissedReads;

        private CountingProposals(ScheduleProposalRepository delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean markCorrected(UUID id, UUID userId, UUID correctedById) {
            return delegate.markCorrected(id, userId, correctedById);
        }

        @Override
        public List<ScheduleProposal> findPendingByTeamIds(java.util.Collection<UUID> teamIds) {
            return delegate.findPendingByTeamIds(teamIds);
        }

        @Override
        public List<ScheduleProposal> findTeamGroupMembers(UUID teamId, UUID proposalId) {
            return delegate.findTeamGroupMembers(teamId, proposalId);
        }

        @Override
        public java.util.Optional<ScheduleProposal> lockTeamProposal(UUID id, UUID teamId) {
            return delegate.lockTeamProposal(id, teamId);
        }

        @Override
        public boolean resolveTeamProposal(UUID id, UUID teamId, ProposalStatus next, UUID resolvedBy) {
            return delegate.resolveTeamProposal(id, teamId, next, resolvedBy);
        }

        @Override
        public Optional<ScheduleProposal> lockAskedTeamProposal(UUID id, UUID teamId, UUID userId) {
            return delegate.lockAskedTeamProposal(id, teamId, userId);
        }

        @Override
        public boolean resolveAskedTeamProposal(UUID id, UUID teamId, UUID userId, ProposalStatus next) {
            return delegate.resolveAskedTeamProposal(id, teamId, userId, next);
        }

        @Override
        public boolean markDismissed(UUID id, UUID userId, UUID requestId) {
            return delegate.markDismissed(id, userId, requestId);
        }

        @Override
        public Map<UUID, List<DismissedProposal>> findDismissedBy(UUID userId, Collection<UUID> requestIds) {
            dismissedReads++;
            return delegate.findDismissedBy(userId, requestIds);
        }

        @Override
        public List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids) {
            groupMemberReads++;
            return delegate.findGroupMembers(userId, ids);
        }

        @Override
        public ScheduleProposal save(ScheduleProposal proposal) {
            return delegate.save(proposal);
        }

        @Override
        public boolean compareAndSetStatus(UUID id, UUID userId, ProposalStatus expected, ProposalStatus next) {
            return delegate.compareAndSetStatus(id, userId, expected, next);
        }

        @Override
        public boolean acceptEdited(UUID id, UUID userId) {
            return delegate.acceptEdited(id, userId);
        }

        @Override
        public Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId) {
            return delegate.findByIdAndUserId(id, userId);
        }

        @Override
        public List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status) {
            return delegate.findByUserIdAndStatus(userId, status);
        }

        @Override
        public Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids) {
            return delegate.countGroupMembers(userId, ids);
        }

        @Override
        public void assignGroup(UUID id, UUID userId, UUID groupId) {
            delegate.assignGroup(id, userId, groupId);
        }
    }
}

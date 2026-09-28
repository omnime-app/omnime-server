package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.InMemoryCalendarViews;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushRecipientPolicy;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;

/**
 * 이 자리가 하는 판단은 둘이다 — <b>알릴 것인가</b>와 <b>어느 갈래인가</b>. 앞을 틀리면 연동에서
 * 흘러드는 잡담이 알림으로 쏟아지고, 뒤를 틀리면 사용자가 끈 스위치가 다른 알림을 막는다.
 */
class InterpretationResultPushNotifierTest {

    private static final UUID USER_ID = UUID.fromString("0f5d5b7a-1b2c-4d3e-8f90-a1b2c3d4e5f6");
    private static final UUID JOB_ID = UUID.fromString("1a2b3c4d-5e6f-4a8b-9c0d-1e2f3a4b5c6d");
    private static final UUID PROPOSAL_ID = UUID.fromString("2b3c4d5e-6f70-4b9c-8d1e-2f3a4b5c6d7e");
    private static final Instant NOW = Instant.parse("2026-09-10T06:00:00Z");

    private final List<PushNotification> sent = new ArrayList<>();
    private final List<NotificationCategory> asked = new ArrayList<>();
    private final StubJobs jobs = new StubJobs();
    private final StubSubscriber subscriber = new StubSubscriber();
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();

    InterpretationResultPushNotifierTest() {
        new InterpretationResultPushNotifier(subscriber, jobs, sender(), views).start();
    }

    @Test
    void tellsTheUserWhenAConnectedConversationYieldedASchedule() {
        completed(job("slack", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(asked).containsExactly(NotificationCategory.CONNECTED_SOURCE);
        assertThat(sent).singleElement().satisfies(push -> assertThat(push.title())
                .isEqualTo("새로운 일정을 찾았어요"));
    }

    /**
     * 메신저를 물리면 빈손으로 끝나는 잡이 대다수다. 그것까지 보내면 사용자는 하루 종일 "일정을 찾지
     * 못했어요"를 받는다.
     */
    @Test
    void staysQuietWhenAConnectedConversationWasJustChatter() {
        completed(job("slack", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(sent).isEmpty();
    }

    @Test
    void tellsTheUserTheirOwnRequestIsDone() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
    }

    /**
     * 달력에 물은 말만 한 요청은 제안 없이 DONE이다. 맞은 일정이 없을 수도 있으니 "일정을 찾았어요"라고 하지 않고 한 일을 그대로
     * 말한다. 찾은 요청은 지금 문구 그대로다.
     */
    @Test
    void saysItLookedWhenTheRequestOnlyAskedAboutTheCalendar() {
        views.save(JOB_ID, emptyViewAnswer());
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).singleElement().satisfies(push -> {
            assertThat(push.title()).isEqualTo("분석이 끝났어요");
            assertThat(push.body()).isEqualTo("물어보신 일정을 찾아봤어요.");
        });
    }

    /**
     * 대화에서 "그거 넣지 마"로 카드를 닫기만 한 턴은 제안도 보기의 답도 없는 DONE이다. 사용자가 대화 안에서 직접 한 일이라 알리지
     * 않는다 — 보기의 문구를 보내면 묻지도 않은 것을 찾아봤다고 말한다.
     */
    @Test
    void staysQuietWhenTheTurnOnlyDismissedACard() {
        completed(job("text", InterpretationJobStatus.DONE, null));

        assertThat(sent).isEmpty();
    }

    @Test
    void keepsSayingItFoundSchedulesWhenTheRequestProposedSome() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .isEqualTo("보내신 내용에서 일정을 찾았어요."));
    }

    /** 기다리는 사람이 있는 요청은 빈손도 결과다. 아무 말이 없으면 아직 도는 줄로 읽힌다. */
    @Test
    void tellsTheUserTheirOwnRequestFoundNothing() {
        completed(job("share", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .contains("찾지 못했어요"));
    }

    /** 말로 한 요청도 사용자가 보낸 요청이다. 연동 잡담으로 분류되면 빈손일 때 아무 말이 없다. */
    @Test
    void treatsAVoiceRequestAsTheUsersOwnRequest() {
        completed(job("voice", InterpretationJobStatus.NO_SCHEDULE, null));

        assertThat(asked).containsExactly(NotificationCategory.REQUESTED_ANALYSIS);
        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .contains("찾지 못했어요"));
    }

    /** 실패는 "일정이 없었다"와 다른 말이다. 다시 해 볼 수 있다는 것을 알려야 한다. */
    @Test
    void separatesAFailureFromAnEmptyResult() {
        completed(job("image", InterpretationJobStatus.FAILED, null));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.title())
                .isEqualTo("분석을 마치지 못했어요"));
    }

    /**
     * 제안마다 나가는 사건은 화면을 갱신하라는 신호이지 사람을 부르는 소식이 아니다. 여기에 반응하면
     * 사진 한 장에서 일정 셋을 찾은 날 알림이 세 번 울린다.
     */
    @Test
    void ignoresTheEventThatFiresOncePerProposal() {
        jobs.stored = job("slack", InterpretationJobStatus.DONE, PROPOSAL_ID);

        subscriber.emit(event(InterpretationEventType.PROPOSAL_CREATED, PROPOSAL_ID));

        assertThat(sent).isEmpty();
    }

    /** 잡이 단위다. 같은 잡의 사건이 다시 와도 사용자에게는 한 번만 간다. */
    @Test
    void sendsOnlyOnceForTheSameJob() {
        jobs.stored = job("slack", InterpretationJobStatus.DONE, PROPOSAL_ID);

        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));

        assertThat(sent).hasSize(1);
    }

    /** 앱이 눌렀을 때 어디로 갈지는 SSE가 싣는 것과 같은 이름으로 온다. */
    @Test
    void carriesTheSameNamesTheStreamCarries() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent.getFirst().data())
                .containsEntry("type", "interpretation.completed")
                .containsEntry("jobId", JOB_ID.toString())
                .containsEntry("interpretationId", PROPOSAL_ID.toString());
    }

    /**
     * 알림 한 통을 놓치는 것과 알림이 통째로 멈추는 것은 크기가 다르다. 여기서 예외가 올라가면 구독이
     * 세워져 그다음 사건이 전부 조용해진다.
     */
    @Test
    void keepsListeningWhenTheJobCannotBeRead() {
        jobs.unavailable = true;
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, PROPOSAL_ID));

        jobs.unavailable = false;
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID));

        assertThat(sent).hasSize(1);
    }

    private static CalendarViewAnswer emptyViewAnswer() {
        return new CalendarViewAnswer(
                new ViewConditions(LocalDate.of(2026, 10, 6), LocalDate.of(2026, 10, 7), null, null, null, false),
                0,
                List.of());
    }

    private void completed(InterpretationJob job) {
        jobs.stored = job;
        subscriber.emit(event(InterpretationEventType.INTERPRETATION_COMPLETED, job.interpretationId()));
    }

    private static InterpretationEvent event(InterpretationEventType type, UUID interpretationId) {
        return new InterpretationEvent(type, USER_ID, JOB_ID, interpretationId);
    }

    private SendPushNotification sender() {
        PushRecipientPolicy recordingPolicy = (userId, category) -> asked.add(category);
        PushGateway gateway = (userId, notification) -> sent.add(notification);
        return new SendPushNotification(
                new InMemoryActiveUsers().with(USER_ID),
                recordingPolicy,
                new InMemoryLedger(),
                gateway,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static InterpretationJob job(String inputSource, InterpretationJobStatus status, UUID interpretationId) {
        return job(inputSource, status, interpretationId, InterpretationPurpose.INTERPRET);
    }

    private static InterpretationJob job(
            String inputSource, InterpretationJobStatus status, UUID interpretationId, InterpretationPurpose purpose) {
        return new InterpretationJob(
                JOB_ID,
                USER_ID,
                inputSource,
                List.of(InterpretationMessage.ofText("내일 3시에 회의", NOW)),
                null,
                null,
                0,
                status,
                1,
                null,
                null,
                interpretationId,
                NOW,
                NOW,
                NOW,
                NOW,
                NOW,
                purpose,
                null,
                false,
                false);
    }

    /**
     * 사용자가 부탁한 것은 "메모를 나눠 달라"이지 "일정을 찾아 달라"가 아니다. 해석 잡의 문구를 그대로
     * 쓰면 하위 작업을 부탁하고 "일정을 찾았어요"를 받는다.
     */
    @Test
    void saysItSplitTheNoteWhenThatIsWhatTheJobDid() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID, InterpretationPurpose.SPLIT_STEPS));

        assertThat(sent).singleElement().satisfies(push -> {
            assertThat(push.title()).isEqualTo("하위 작업으로 나눴어요");
            assertThat(push.body()).doesNotContain("일정을 찾");
        });
    }

    /** 빈손으로 끝난 것도 알린다 — 사용자가 버튼을 누르고 기다리고 있다. */
    @Test
    void tellsTheUserWhenThereWasNothingToSplit() {
        completed(job("text", InterpretationJobStatus.NO_SCHEDULE, null, InterpretationPurpose.SPLIT_STEPS));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.title())
                .isEqualTo("나눌 것을 찾지 못했어요"));
    }

    /** 일정 분석도 한 일을 그대로 말한다 — 부탁한 것은 "이 일정을 봐 달라"다. */
    @Test
    void saysItAnalyzedTheScheduleWhenThatIsWhatTheJobDid() {
        completed(job("text", InterpretationJobStatus.DONE, PROPOSAL_ID, InterpretationPurpose.ANALYZE));

        assertThat(sent).singleElement().satisfies(push -> {
            assertThat(push.title()).isEqualTo("분석이 끝났어요");
            assertThat(push.body()).doesNotContain("일정을 찾았");
        });
    }

    @Test
    void tellsTheUserWhenTheAnalysisHadNothingToSuggest() {
        completed(job("text", InterpretationJobStatus.NO_SCHEDULE, null, InterpretationPurpose.ANALYZE));

        assertThat(sent).singleElement().satisfies(push -> assertThat(push.body())
                .isEqualTo("이 일정에서 제안할 것을 찾지 못했어요."));
    }

    /** 구독한 리스너를 붙잡아 두고 시험이 직접 사건을 흘려 넣는다. 구독 배선까지 함께 지나간다. */
    private static final class StubSubscriber implements InterpretationEventSubscriber {

        private Consumer<InterpretationEvent> listener;

        @Override
        public void subscribe(Consumer<InterpretationEvent> listener) {
            this.listener = listener;
        }

        private void emit(InterpretationEvent event) {
            listener.accept(event);
        }
    }

    private static final class InMemoryLedger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey notificationKey, Instant now) {
            return claimed.add(userId + "|" + notificationKey.value());
        }

        @Override
        public void release(UUID userId, NotificationKey notificationKey) {
            claimed.remove(userId + "|" + notificationKey.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {}
    }

    /**
     * 이 시험이 쓰는 것은 {@code findById} 하나다. 나머지가 불리면 그것 자체가 잘못이므로 조용히
     * 기본값을 돌려주는 대신 곧바로 터뜨린다.
     */
    private static final class StubJobs implements InterpretationJobRepository {

        private InterpretationJob stored;
        private boolean unavailable;

        @Override
        public Optional<InterpretationJob> findById(UUID id) {
            if (unavailable) {
                throw new IllegalStateException("Job store is unavailable");
            }
            return Optional.ofNullable(stored).filter(job -> job.id().equals(id));
        }

        @Override
        public InterpretationJob save(InterpretationJob job) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveReceivedIfWithinBudget(
                InterpretationJob job, Instant startsAt, Instant resetsAt, AiCostBudget budget) {
            throw unexpected();
        }

        @Override
        public long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt) {
            throw unexpected();
        }

        @Override
        public void lockQuota(UUID userId) {
            throw unexpected();
        }

        @Override
        public <T> T withQuotaLock(UUID userId, java.util.function.Supplier<T> work) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findWaiting(UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean hasConversationInFlight(UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean promote(UUID id, Instant queuedAt) {
            throw unexpected();
        }

        @Override
        public List<UUID> findUserIdsWithIdleWaiting(int limit) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByClientMessageId(UUID userId, UUID clientMessageId) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit) {
            throw unexpected();
        }

        @Override
        public long countHeld(UUID userId) {
            throw unexpected();
        }

        @Override
        public List<UUID> findUserIdsWithHeldJobs(int limit) {
            throw unexpected();
        }

        @Override
        public void deleteById(UUID id) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId) {
            throw unexpected();
        }

        @Override
        public boolean claim(UUID id, Instant startedAt) {
            throw unexpected();
        }

        @Override
        public boolean release(UUID id, String lastError) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> saveIfWithinQuota(
                InterpretationJob job, int limit, Instant startsAt, Instant resetsAt) {
            throw unexpected();
        }

        @Override
        public boolean finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public boolean finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public boolean finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findConversationPage(UUID userId, Instant since, UUID afterId, int limit) {
            throw unexpected();
        }

        @Override
        public List<Instant> findConversationTimes(UUID userId, Instant since) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findFinishedConversationTurns(
                UUID userId, Instant since, UUID beforeId, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> findHistoryPage(
                UUID userId,
                Collection<String> directSources,
                InterpretationJobStatus statusForOthers,
                UUID afterId,
                int limit) {
            throw unexpected();
        }

        @Override
        public Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(
                UUID userId, Collection<UUID> interpretationIds) {
            throw unexpected();
        }

        @Override
        public Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds) {
            throw unexpected();
        }

        @Override
        public List<UUID> findStalePending(Instant createdBefore, int limit) {
            throw unexpected();
        }

        @Override
        public List<UUID> findStaleRunning(Instant startedBefore, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> failExhausted(int maxAttempts, Instant finishedAt, int limit) {
            throw unexpected();
        }

        @Override
        public List<InterpretationJob> failExpired(Instant queuedBefore, Instant finishedAt, int limit) {
            throw unexpected();
        }

        private static UnsupportedOperationException unexpected() {
            return new UnsupportedOperationException("Push notifier must only read the finished job");
        }
    }
}

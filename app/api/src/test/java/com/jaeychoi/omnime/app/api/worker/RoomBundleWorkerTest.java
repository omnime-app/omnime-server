package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.AcceptedDelivery;
import com.jaeychoi.omnime.domain.integration.message.ReceivedMessage;
import com.jaeychoi.omnime.domain.integration.message.RoomSpeaker;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.BundleContextMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.ClaimRoomBundles;
import com.jaeychoi.omnime.domain.integration.message.bundle.GatherRoomMessages;
import com.jaeychoi.omnime.domain.integration.message.bundle.InMemoryRoomBundleBin;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleRules;
import com.jaeychoi.omnime.domain.integration.message.membership.VerifyRoomMembership;
import com.jaeychoi.omnime.domain.interpretation.job.CalendarMonthQuotaPeriods;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationTextLimit;
import com.jaeychoi.omnime.domain.interpretation.job.RecordingInterpretationJobQueue;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;

/**
 * 방 묶음을 받는 사람마다 요청 하나로 나눠 주는 자리. 통(인메모리), 받아 둔 메시지, 해석 잡을 전부 실제 규칙대로 세우고 시계를 쥔다.
 * 통 자체의 원자성은 {@code RedisRoomBundleBinTest}가 본다.
 */
class RoomBundleWorkerTest {

    private static final Instant START = Instant.parse("2026-09-28T00:00:00Z");
    private static final String SLACK = "slack";
    private static final RoomBundleKey ROOM = new RoomBundleKey(SLACK, "C1");
    private static final RoomBundleRules RULES = new RoomBundleRules(
            Duration.ofMinutes(3),
            20,
            Duration.ofMinutes(10),
            3,
            Duration.ofDays(1),
            Duration.ofHours(1),
            Duration.ofMinutes(5));

    private final MutableClock clock = new MutableClock(START);
    private final IntegrationFixture.InMemoryConnections connections = new IntegrationFixture.InMemoryConnections();
    private final IntegrationFixture.InMemoryReceivedMessages messages =
            new IntegrationFixture.InMemoryReceivedMessages();
    private final IntegrationFixture.StubRoomMembership membership = new IntegrationFixture.StubRoomMembership(SLACK);
    private final InMemoryRoomBundleBin bin = new InMemoryRoomBundleBin();
    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    private final GatherRoomMessages gather = new GatherRoomMessages(bin, RULES, clock);
    private final ClaimRoomBundles claims = new ClaimRoomBundles(bin, RULES, clock, 50);
    private final StoreScreenedMessage screened = new StoreScreenedMessage(messages, connections, membershipCheck());
    private final FailingOnce handOff = new FailingOnce(new EnqueueInterpretation(
            jobs,
            queue,
            Runnable::run,
            new InterpretationQuota(jobs, new CalendarMonthQuotaPeriods(userId -> ZoneOffset.UTC, clock), 100),
            new InterpretationTextLimit(userId -> 10_000),
            clock));
    private final RoomBundleWorker worker =
            new RoomBundleWorker(claims, screened, handOff, TransactionOperations.withoutTransaction());

    private final UUID reader = connect(UUID.randomUUID());
    private final UUID colleague = connect(UUID.randomUUID());

    /**
     * 방이 3분 조용해지면 받는 사람마다 <b>요청 하나</b>다 — 묶음의 말 전부를 방에 올라온 차례로, 말마다 제 올라온 시각과 가명을 달고.
     * 연동·방·묶음은 요청이 든다. 쓸기 전에는 아무도 받지 않는다.
     */
    @Test
    void givesEverySubscriberOneJobHoldingTheWholeBundleOnceTheRoomIsQuiet() {
        Instant first = clock.instant();
        passed("m1", "U-kim", "목요일 저녁 회식 어때");
        clock.advance(Duration.ofSeconds(30));
        passed("m2", "U-lee", "목요일은 안 돼요 금요일?");
        clock.advance(Duration.ofSeconds(30));
        passed("m3", "U-kim", "ㅇㅋ 금요일 7시 강남");

        clock.advance(Duration.ofMinutes(2));
        worker.sweep();
        assertThat(allJobs()).as("아직 3분이 안 됐다").isEmpty();

        clock.advance(Duration.ofMinutes(1));
        worker.sweep();

        assertThat(allJobs()).hasSize(2);
        assertThat(allJobs())
                .extracting(job -> job.roomOrigin().connectionId())
                .containsExactlyInAnyOrder(reader, colleague);
        UUID bundleId = allJobs().getFirst().roomOrigin().bundleId();
        assertThat(allJobs()).allSatisfy(job -> {
            assertThat(job.inputSource()).isEqualTo(SLACK);
            assertThat(job.roomOrigin().externalRoomId()).isEqualTo("C1");
            assertThat(job.roomOrigin().bundleId()).isEqualTo(bundleId);
            assertThat(job.messages())
                    .extracting(InterpretationMessage::text, InterpretationMessage::sentAt, message -> message.post()
                            .speaker())
                    .containsExactly(
                            tuple("목요일 저녁 회식 어때", first, "A"),
                            tuple("목요일은 안 돼요 금요일?", first.plusSeconds(30), "B"),
                            tuple("ㅇㅋ 금요일 7시 강남", first.plusSeconds(60), "A"));
        });
        assertThat(queue.enqueued()).hasSize(2);
        assertThat(messages.saved).as("받는 사람마다 메시지 세 줄").hasSize(6);
        assertThat(bin.claimedCount()).as("끝을 알렸다").isZero();
    }

    /** 가득 차면 조용해지기를 기다리지 않는다 — 스무 번째 말에서 곧바로 나눠 준다. */
    @Test
    void deliversRightAwayWhenTheBundleIsFull() {
        for (int index = 0; index < 20; index++) {
            gather.gather(candidate("m" + index, "U-kim", "말 " + index), 0.4f).ifPresent(worker::flush);
        }

        assertThat(allJobs()).hasSize(2).allSatisfy(job -> assertThat(job.messages())
                .hasSize(20));
    }

    /** 대화가 쉬지 않고 이어져도 통이 열린 지 10분이면 끊어 나눠 준다. */
    @Test
    void deliversTenMinutesAfterTheBundleOpenedEvenIfTheTalkGoesOn() {
        for (int minute = 0; minute < 10; minute++) {
            passed("m" + minute, "U-kim", "말 " + minute);
            clock.advance(Duration.ofMinutes(1));
            worker.sweep();
            if (minute < 9) {
                assertThat(allJobs()).isEmpty();
            }
        }

        assertThat(allJobs()).hasSize(2).allSatisfy(job -> assertThat(job.messages())
                .hasSize(10));
    }

    /** 받는 사람이 지금도 그 방에 있는지는 나눠 줄 때 묻는다. 나간 사람은 받지 않고, 본문을 읽어 온 연동은 묻지 않는다. */
    @Test
    void checksMembershipWhenDeliveringAndSkipsWhoLeft() {
        UUID left = connect(UUID.randomUUID());
        membership.members.remove(left);
        passed("m1", "U-kim", "내일 3시 회의", reader, colleague, left);

        clock.advance(Duration.ofMinutes(3));
        worker.sweep();

        assertThat(allJobs())
                .extracting(job -> job.roomOrigin().connectionId())
                .containsExactlyInAnyOrder(reader, colleague);
        assertThat(membership.asked).containsExactlyInAnyOrder(colleague, left);
        assertThat(messages.saved).extracting(ReceivedMessage::connectionId).doesNotContain(left);
    }

    /**
     * 나눠 주다 한 사람 몫에서 죽었다. 끝을 알리지 않았으므로 묶음은 남아 있고, 잠시 뒤 쓸기가 이어받는다. 이미 나눠 준 사람은 두 번
     * 받지 않고, 실패한 사람은 이번에 받는다 — 사람마다 결과는 한 번이다.
     */
    @Test
    void recoversAStalledDeliveryWithoutGivingAnyoneASecondJob() {
        passed("m1", "U-kim", "내일 3시 회의");
        handOff.failFor = colleague;

        clock.advance(Duration.ofMinutes(3));
        worker.sweep();

        assertThat(allJobs()).extracting(job -> job.roomOrigin().connectionId()).containsExactly(reader);
        assertThat(bin.claimedCount()).as("끝을 알리지 않았다").isEqualTo(1);

        clock.advance(Duration.ofMinutes(4));
        worker.sweep();
        assertThat(allJobs()).as("아직 이어받을 때가 아니다").hasSize(1);

        clock.advance(Duration.ofMinutes(1));
        worker.sweep();

        assertThat(allJobs())
                .extracting(job -> job.roomOrigin().connectionId())
                .containsExactlyInAnyOrder(reader, colleague);
        assertThat(bin.claimedCount()).isZero();
    }

    /** 같은 묶음을 두 번 나눠 줘도(이어받기가 겹쳤다) 사람마다 요청은 하나다. */
    @Test
    void deliveringTheSameBundleTwiceCreatesNoSecondJob() {
        passed("m1", "U-kim", "내일 3시 회의");
        clock.advance(Duration.ofMinutes(3));
        var bundle = claims.claim(ROOM).orElseThrow();

        worker.deliver(bundle);
        worker.deliver(bundle);

        assertThat(allJobs()).hasSize(2);
        assertThat(queue.enqueued()).hasSize(2);
    }

    /**
     * 관문에서 떨어진 말은 DB에 닿지 않고 방의 최근 말로만 남는다. 다음 묶음이 열리면 그 앞의 문맥이 되어 묶음 id로 남는다 — 해석 잡의
     * 말에는 들지 않는다.
     */
    @Test
    void keepsRejectedContextOutOfTheDatabaseAndUnderTheBundleId() {
        gather.remember(candidate("r1", "U-lee", "그럼 금요일?"));
        clock.advance(Duration.ofSeconds(10));
        passed("m1", "U-kim", "그걸로 하죠 7시 강남");

        clock.advance(Duration.ofMinutes(3));
        worker.sweep();

        InterpretationJob job = allJobs().getFirst();
        assertThat(messages.saved).extracting(ReceivedMessage::body).containsOnly("그걸로 하죠 7시 강남");
        assertThat(job.messages()).extracting(InterpretationMessage::text).containsExactly("그걸로 하죠 7시 강남");
        assertThat(claims.contextOf(job.roomOrigin().bundleId()))
                .extracting(BundleContextMessage::speaker, BundleContextMessage::text)
                .containsExactly(tuple("B", "그럼 금요일?"));
    }

    /** 요청에 남는 것은 가명이다. 제공자의 사용자 id는 해석 잡에 없다. */
    @Test
    void storesPseudonymsNotProviderUserIds() {
        passed("m1", "U-kim-secret", "내일 3시 회의");
        passed("m2", "U-lee-secret", "좋아요");
        clock.advance(Duration.ofMinutes(3));

        worker.sweep();

        assertThat(allJobs()).allSatisfy(job -> assertThat(job.messages())
                .extracting(InterpretationMessage::post)
                .extracting(RoomPost::speaker)
                .containsExactly("A", "B"));
        assertThat(allJobs().toString()).doesNotContain("secret");
    }

    /** 만들어진 해석 잡 전부. 만들어진 잡은 커밋 뒤 곧바로 실리므로 실린 차례가 곧 만든 차례다. */
    private List<InterpretationJob> allJobs() {
        return queue.enqueued().stream()
                .map(id -> jobs.findById(id).orElseThrow())
                .toList();
    }

    private void passed(String messageId, String author, String text) {
        passed(messageId, author, text, reader, colleague);
    }

    private void passed(String messageId, String author, String text, UUID... recipients) {
        gather.gather(candidate(messageId, author, text, recipients), 0.4f).ifPresent(worker::flush);
    }

    private ScreeningCandidate candidate(String messageId, String author, String text) {
        return candidate(messageId, author, text, reader, colleague);
    }

    private ScreeningCandidate candidate(String messageId, String author, String text, UUID... recipients) {
        return new ScreeningCandidate(
                recipients[0],
                List.of(recipients),
                ROOM.externalRoomId(),
                messageId,
                text,
                clock.instant(),
                clock.instant(),
                new RoomSpeaker(SLACK, author));
    }

    private UUID connect(UUID userId) {
        UUID id = connections
                .save(IntegrationConnection.connect(
                        userId,
                        IntegrationFixture.TEAM_ID,
                        SLACK,
                        new IntegrationIdentity("slack-" + userId, "a@example.com", null),
                        new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90)),
                        START))
                .id();
        membership.members.add(id);
        return id;
    }

    private VerifyRoomMembership membershipCheck() {
        return new VerifyRoomMembership(
                List.of(membership),
                new IntegrationFixture.InMemoryRoomMemberships(clock::instant, Duration.ofSeconds(1)),
                new RefreshIntegrationConnection(
                        connections, new IntegrationFixture.StubOAuth(), Duration.ofMinutes(5), clock));
    }

    /** 한 사람 몫에서 한 번 죽는다 — 저장과 잡이 한 트랜잭션이라 그 사람 몫은 아무것도 남지 않는다(여기서는 저장을 되돌려 흉내 낸다). */
    private final class FailingOnce extends RoomPostHandOff {

        private UUID failFor;

        private FailingOnce(EnqueueInterpretation enqueue) {
            super(enqueue);
        }

        @Override
        void handOff(AcceptedDelivery delivery) {
            if (delivery.connectionId().equals(failFor)) {
                failFor = null;
                // 트랜잭션이 되돌린 것처럼 이 사람 몫으로 방금 쓴 메시지를 지운다.
                messages.saved.removeIf(saved -> saved.connectionId().equals(delivery.connectionId()));
                throw new IllegalStateException("database went away");
            }
            super.handOff(delivery);
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

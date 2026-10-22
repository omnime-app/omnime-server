package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;

/**
 * AI 대화의 줄 세우기 — 앞의 대화 요청을 읽는 동안 보낸 말은 기다리는 묶음에 모이고, 묶음 하나가 모델 호출 한 번·한도 한 칸이다.
 * 한가하면 기다리지 않고, 대화가 아닌 요청은 모이지도 줄을 막지도 않는다.
 */
class ConversationBundleTest {

    private static final Instant NOW = Instant.parse("2026-09-28T03:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TEAM_ID = UUID.randomUUID();

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final RecordingInterpretationJobQueue queue = new RecordingInterpretationJobQueue();

    @Test
    void sendsAMessageAtOnceWhenNothingIsBeingRead() {
        InterpretationJob job = send(NOW, "내일 3시 회의");

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(job.queuedAt()).isEqualTo(NOW);
        assertThat(queue.enqueued()).containsExactly(job.id());
    }

    @Test
    void gathersMessagesSentWhileThePreviousRequestIsReadIntoOneChargedBundle() {
        InterpretationJob first = send(NOW, "내일 3시 회의");

        InterpretationJob bundle = send(NOW.plusSeconds(1), "아 그리고 장소는 강남");
        InterpretationJob appended = send(NOW.plusSeconds(2), "민지도 와");

        assertThat(bundle.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(bundle.queuedAt()).as("시간 예산은 올라설 때부터 잰다").isNull();
        assertThat(appended.id()).as("기다리는 묶음에 붙는다").isEqualTo(bundle.id());
        assertThat(appended.messages())
                .extracting(InterpretationMessage::text)
                .containsExactly("아 그리고 장소는 강남", "민지도 와");
        assertThat(appended.messages())
                .extracting(InterpretationMessage::sentAt)
                .containsExactly(NOW.plusSeconds(1), NOW.plusSeconds(2));
        assertThat(quota(100).used(USER_ID)).as("묶음은 생길 때 한 칸, 붙이는 것은 공짜").isEqualTo(2);
        assertThat(queue.enqueued()).as("기다리는 묶음은 싣지 않는다").containsExactly(first.id());
        assertThat(jobs.findById(bundle.id()).orElseThrow().messages()).hasSize(2);
    }

    /** 한 번에 보낼 수 있는 글을 묶음이 넘기면 모델이 한 번에 읽는 글이 요금제보다 길어진다 — 넘치는 말은 새 묶음이 된다. */
    @Test
    void startsANewBundleWhenTheMessageWouldOverflowTheTextLimit() {
        EnqueueInterpretation tight = enqueue(NOW, quota(100), 10);
        tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "첫 요청", List.of(), List.of(), false, false);
        InterpretationJob bundle = tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "여섯글자다요", List.of(), List.of(), false, false);

        InterpretationJob overflow = tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "다섯글자요", List.of(), List.of(), false, false);

        assertThat(overflow.id()).isNotEqualTo(bundle.id());
        assertThat(overflow.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(jobs.findById(bundle.id()).orElseThrow().messages()).hasSize(1);
        assertThat(quota(100).used(USER_ID)).as("새 묶음은 한 칸을 깎는다").isEqualTo(3);
        assertThat(jobs.findWaiting(USER_ID))
                .extracting(InterpretationJob::id)
                .containsExactly(bundle.id(), overflow.id());
    }

    /** 새 말은 맨 뒤 묶음에 붙는다 — 앞의 묶음이 넘쳐서 새 묶음을 열었으면 그 뒤로 이어진다. */
    @Test
    void appendsToTheNewestBundle() {
        EnqueueInterpretation tight = enqueue(NOW, quota(100), 10);
        tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "첫 요청", List.of(), List.of(), false, false);
        tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "여섯글자다요", List.of(), List.of(), false, false);
        InterpretationJob newest = tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "다섯글자요", List.of(), List.of(), false, false);

        InterpretationJob appended = tight.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "응", List.of(), List.of(), false, false);

        assertThat(appended.id()).isEqualTo(newest.id());
    }

    /** 음성과 앱에서 적은 글은 자동화 모드와 글자 수 셈이 달라 한 묶음에 섞지 않는다. */
    @Test
    void doesNotMixVoiceIntoATypedBundle() {
        send(NOW, "첫 요청");
        InterpretationJob typed = send(NOW, "적은 글");

        InterpretationJob voice = enqueue(NOW, quota(100), 1000)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.VOICE, null, "말로 한 것", List.of(), List.of(), false, false);

        assertThat(voice.id()).isNotEqualTo(typed.id());
        assertThat(voice.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(voice.inputSource()).isEqualTo("voice");
    }

    /** 앱에서 적은 글 묶음에 사진이 붙으면 이미지 입력이 된다. 모달리티는 사진이 있는지로 정해진다. */
    @Test
    void aPhotoTurnsATypedBundleIntoAnImageBundle() {
        send(NOW, "첫 요청");
        InterpretationJob typed = send(NOW, "이거 봐");

        InterpretationJob withPhoto = enqueue(NOW, quota(100), 1000)
                .enqueueUserSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.DIRECT,
                        null,
                        null,
                        List.of("me/a.png"),
                        List.of(),
                        false,
                        false);

        assertThat(withPhoto.id()).isEqualTo(typed.id());
        assertThat(withPhoto.inputSource()).isEqualTo("image");
        assertThat(withPhoto.objectKeys()).containsExactly("me/a.png");
    }

    /** 고른 모임은 그 말 하나의 뜻이다 — 앞 묶음에 붙으면 고르지 않은 덧붙임까지 그 모임 일정으로 읽힌다. */
    @Test
    void aMessageWithAMentionStartsItsOwnBundle() {
        send(NOW, "첫 요청");
        InterpretationJob plain = send(NOW, "내일 3시 회의");

        InterpretationJob mentioned = sendMentioning(NOW, "@러닝 크루 토요일 7시", MessageMention.team(TEAM_ID, 0, 6));

        assertThat(mentioned.id()).isNotEqualTo(plain.id());
        assertThat(mentioned.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(mentioned.messages()).singleElement().satisfies(message -> assertThat(message.mentions())
                .containsExactly(MessageMention.team(TEAM_ID, 0, 6)));
        assertThat(quota(100).used(USER_ID)).as("제 묶음이라 한 칸을 깎는다").isEqualTo(3);
    }

    /** 고른 말의 묶음에는 다른 말이 붙지 않는다 — 붙으면 두 모임이 한 묶음에 섞이거나 덧붙임이 그 모임 일정이 된다. */
    @Test
    void nothingJoinsABundleThatHoldsAMention() {
        send(NOW, "첫 요청");
        InterpretationJob mentioned = sendMentioning(NOW, "@러닝 크루 토요일 7시", MessageMention.team(TEAM_ID, 0, 6));

        InterpretationJob after = send(NOW.plusSeconds(1), "아 장소는 한강");

        assertThat(after.id()).isNotEqualTo(mentioned.id());
        assertThat(jobs.findById(mentioned.id()).orElseThrow().messages()).hasSize(1);
    }

    @Test
    void holdsANewBundleWhenNoQuotaIsLeft() {
        EnqueueInterpretation limited = enqueue(NOW, quota(1), 1000);
        limited.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "첫 요청", List.of(), List.of(), false, false);

        InterpretationJob held = limited.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "이어서", List.of(), List.of(), false, false);

        assertThat(held.status()).isEqualTo(InterpretationJobStatus.HELD);
        assertThat(jobs.findWaiting(USER_ID)).isEmpty();
    }

    /** 이미 생긴 묶음에 붙는 것은 한도를 깎지 않으므로, 다 쓴 뒤에도 기다리는 묶음에는 붙는다. */
    @Test
    void stillAppendsToAnExistingBundleWhenTheQuotaIsUsedUp() {
        EnqueueInterpretation limited = enqueue(NOW, quota(2), 1000);
        limited.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "첫 요청", List.of(), List.of(), false, false);
        InterpretationJob bundle = limited.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "이어서", List.of(), List.of(), false, false);

        InterpretationJob appended = limited.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.DIRECT, null, "하나 더", List.of(), List.of(), false, false);

        assertThat(appended.id()).isEqualTo(bundle.id());
        assertThat(appended.status()).isEqualTo(InterpretationJobStatus.WAITING);
    }

    /** 공유하기는 다른 앱에서 넘긴 한 건이다. 대화 중에 끼어든 것이 아니라 모이지도 줄을 막지도 않는다. */
    @Test
    void neitherGathersNorWaitsBehindAShare() {
        EnqueueInterpretation enqueue = enqueue(NOW, quota(100), 1000);

        InterpretationJob share = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.SHARE, null, "공유한 글", List.of(), List.of(), false, false);
        InterpretationJob conversation = send(NOW, "내일 3시 회의");
        InterpretationJob secondShare = enqueue.enqueueUserSubmitted(
                USER_ID, InterpretationEntryPoint.SHARE, null, "또 공유한 글", List.of(), List.of(), false, false);

        assertThat(share.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(conversation.status()).as("공유하기가 돌고 있어도 대화는 막히지 않는다").isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(secondShare.status()).as("대화가 돌고 있어도 공유하기는 모이지 않는다").isEqualTo(InterpretationJobStatus.PENDING);
    }

    /** 메신저·분석·다시 보내기가 돌고 있어도 대화는 곧바로 간다. 셋 다 사용자가 대화로 보낸 말이 아니다. */
    @Test
    void doesNotWaitBehindMessengerAnalysisOrRetryJobs() {
        EnqueueInterpretation enqueue = enqueue(NOW, quota(100), 1000);
        enqueue.enqueueRoomPosts(USER_ID, "slack", RoomJobs.bundleOrigin(), List.of(RoomJobs.post("단톡방 메시지", NOW)));
        enqueue.enqueueAnalysis(USER_ID, UUID.randomUUID(), "메모");
        InterpretationJob original = jobs.save(InterpretationJob.userSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.DIRECT,
                        new InterpretationMessage(null, "원본", List.of(), List.of(), NOW, null),
                        false,
                        false)
                .held());
        jobs.save(InterpretationJob.retryOf(original, "보충", NOW));

        InterpretationJob job = send(NOW, "내일 3시 회의");

        assertThat(job.status()).isEqualTo(InterpretationJobStatus.PENDING);
    }

    /** 대화가 돌고 있어도 분석·메신저는 모이지 않고 곧바로 간다. */
    @Test
    void neverGathersAnalysisOrMessengerJobs() {
        send(NOW, "첫 요청");
        send(NOW, "기다리는 묶음");
        EnqueueInterpretation enqueue = enqueue(NOW, quota(100), 1000);

        InterpretationJob analysis = enqueue.enqueueAnalysis(USER_ID, UUID.randomUUID(), "메모");
        InterpretationJob received = enqueue.enqueueRoomPosts(
                        USER_ID, "slack", RoomJobs.bundleOrigin(), List.of(RoomJobs.post("단톡방", NOW)))
                .orElseThrow();

        assertThat(analysis.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(received.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(jobs.findWaiting(USER_ID).getFirst().messages()).hasSize(1);
    }

    /** 앞의 대화 요청이 읽히는 중에 보관함에서 풀면 줄 뒤에 선다 — 한도는 지금 깎고 싣지 않는다. */
    @Test
    void resumingAHeldConversationRequestWhileBusyMakesItWait() {
        InterpretationJob held = enqueue(NOW, quota(0), 1000)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "붙잡힌 것", List.of(), List.of(), false, false);
        InterpretationJob busy = send(NOW.plusSeconds(10), "지금 읽히는 것");

        InterpretationJob resumed = held(NOW.plusSeconds(20)).resume(USER_ID, held.id());

        assertThat(resumed.status()).isEqualTo(InterpretationJobStatus.WAITING);
        assertThat(resumed.chargedAt()).isEqualTo(NOW.plusSeconds(20));
        assertThat(resumed.queuedAt()).isNull();
        assertThat(queue.enqueued()).containsExactly(busy.id());
    }

    @Test
    void resumingAHeldConversationRequestWhileIdleSendsItAtOnce() {
        InterpretationJob held = enqueue(NOW, quota(0), 1000)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "붙잡힌 것", List.of(), List.of(), false, false);

        InterpretationJob resumed = held(NOW.plusSeconds(20)).resume(USER_ID, held.id());

        assertThat(resumed.status()).isEqualTo(InterpretationJobStatus.PENDING);
        assertThat(queue.enqueued()).containsExactly(held.id());
    }

    /** 보관함에서 푼 묶음은 만든 때가 한참 전이어도 줄에 선 때(한도를 깎은 때)로 차례를 받는다. 먼저 기다리던 묶음을 새치기하지 않는다. */
    @Test
    void aResumedBundleQueuesBehindTheBundlesAlreadyWaiting() {
        InterpretationJob held = enqueue(NOW, quota(0), 1000)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, "붙잡힌 것", List.of(), List.of(), false, false);
        send(NOW.plusSeconds(10), "지금 읽히는 것");
        InterpretationJob waiting = send(NOW.plusSeconds(11), "기다리는 것");

        held(NOW.plusSeconds(20)).resume(USER_ID, held.id());

        assertThat(jobs.findWaiting(USER_ID))
                .extracting(InterpretationJob::id)
                .containsExactly(waiting.id(), held.id());
    }

    private InterpretationJob send(Instant at, String text) {
        return enqueue(at, quota(100), 1000)
                .enqueueUserSubmitted(
                        USER_ID, InterpretationEntryPoint.DIRECT, null, text, List.of(), List.of(), false, false);
    }

    private InterpretationJob sendMentioning(Instant at, String text, MessageMention mention) {
        return enqueue(at, quota(100), 1000)
                .enqueueUserSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.DIRECT,
                        null,
                        text,
                        List.of(),
                        List.of(),
                        List.of(mention),
                        false,
                        false);
    }

    private EnqueueInterpretation enqueue(Instant at, InterpretationQuota quota, int maxTextLength) {
        return new EnqueueInterpretation(
                jobs,
                queue,
                Runnable::run,
                quota,
                new InterpretationTextLimit(anyone -> maxTextLength),
                Clock.fixed(at, ZoneOffset.UTC));
    }

    private HeldInterpretations held(Instant at) {
        return new HeldInterpretations(jobs, quota(100), queue, Runnable::run, Clock.fixed(at, ZoneOffset.UTC));
    }

    private InterpretationQuota quota(int monthlyLimit) {
        return new InterpretationQuota(
                jobs,
                new CalendarMonthQuotaPeriods(userId -> ZoneId.of("Asia/Seoul"), Clock.fixed(NOW, ZoneOffset.UTC)),
                monthlyLimit);
    }
}

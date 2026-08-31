package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.SettleMessageScreening;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceVerdict;
import com.jaeychoi.omnime.domain.interpretation.ai.ScreenMessageRelevance;
import com.jaeychoi.omnime.domain.interpretation.job.EnqueueInterpretation;

import lombok.extern.slf4j.Slf4j;

/**
 * 저장된 메시지가 정말 일정 얘기인지 판정하고, 그런 것만 해석으로 넘긴다.
 *
 * <p>수신 경로의 관문은 "남길 값어치가 있나"까지만 봤다. 그것을 통과했다고 곧바로 AI로 보내지 않는다 —
 * 해석은 요청 하나가 실제로 돈이고, 그 판정은 저장 여부보다 엄격해야 한다.
 *
 * <p>임베딩을 여기서 부르지 않는다. 벡터는 수신 시점에 떠서 메시지와 함께 저장돼 있고, 여기서 하는
 * 일은 앵커와의 코사인 계산뿐이다 — 워커가 일을 받았을 때 필요한 것이 이미 DB에 있다.
 *
 * <p><b>싣는 것이 먼저이고 표시가 그다음이다.</b> 순서를 뒤집으면 표시만 되고 잡이 없는 메시지가
 * 남아 영영 해석되지 않는다. 반대로 싣고 나서 표시가 실패하면 {@code PENDING}으로 남아 스윕이 다시
 * 집어 들고, 그때 {@code source_message_id} 유니크가 잡이 두 번 생기는 것을 막는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MessageScreeningWorker implements SmartLifecycle {

    private static final Duration FAILURE_BACKOFF = Duration.ofSeconds(1);

    private final MessageScreeningQueue queue;
    private final SettleMessageScreening screening;
    private final ScreenMessageRelevance relevance;
    private final EnqueueInterpretation enqueueInterpretation;
    private final Duration pollTimeout;
    private final Duration staleAfter;
    private final int batchSize;
    private final Clock clock;
    private final ExecutorService loop = Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("message-screening-worker").unstarted(runnable));

    private volatile boolean running;

    public MessageScreeningWorker(
            MessageScreeningQueue queue,
            SettleMessageScreening screening,
            ScreenMessageRelevance relevance,
            EnqueueInterpretation enqueueInterpretation,
            @Value("${omnime.worker.poll-timeout}") Duration pollTimeout,
            @Value("${omnime.worker.pending-timeout}") Duration staleAfter,
            @Value("${omnime.worker.batch-size}") int batchSize) {
        this.queue = queue;
        this.screening = screening;
        this.relevance = relevance;
        this.enqueueInterpretation = enqueueInterpretation;
        this.pollTimeout = pollTimeout;
        this.staleAfter = staleAfter;
        this.batchSize = batchSize;
        this.clock = Clock.systemUTC();
    }

    @Override
    public void start() {
        running = true;
        loop.submit(this::drainQueue);
        log.info("message screening worker started");
    }

    @Override
    public void stop() {
        running = false;
        loop.shutdownNow();
        log.info("message screening worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** 큐에서 사라진 메시지를 되찾는다. 싣기가 실패했거나 워커가 꺼낸 뒤 죽은 것들이 여기서 되살아난다. */
    @Scheduled(fixedDelayString = "${omnime.worker.sweep-interval}")
    void recoverLostMessages() {
        try {
            List<UUID> stale = screening.findStale(clock.instant().minus(staleAfter), batchSize);
            stale.forEach(queue::submit);
            if (!stale.isEmpty()) {
                log.info("screening sweep requeued {} message(s)", stale.size());
            }
        } catch (RuntimeException failure) {
            log.warn("screening sweep failed: {}", failure.toString());
        }
    }

    void screen(UUID messageId) {
        Optional<ScreeningCandidate> found = screening.find(messageId);
        if (found.isEmpty()) {
            // 이미 판정이 끝났거나 연동이 지워졌다. 큐가 같은 id를 두 번 줘도 여기서 멈춘다.
            return;
        }

        ScreeningCandidate candidate = found.get();
        RelevanceVerdict verdict = relevance.judge(candidate.embedding());
        // 판정하지 못한 것은 점수가 없다. NaN을 그대로 넣으면 나중에 분포를 볼 때 실제 점수와 섞인다.
        Float score = Float.isNaN(verdict.score()) ? null : verdict.score();

        if (!verdict.worthInterpreting()) {
            screening.reject(candidate.messageId(), score);
            return;
        }
        enqueueInterpretation.enqueueReceivedMessage(
                candidate.userId(), candidate.providerKey(), candidate.text(), candidate.messageId());
        screening.accept(candidate.messageId(), score);
    }

    private void drainQueue() {
        while (running) {
            try {
                queue.poll(pollTimeout).ifPresent(this::screen);
            } catch (RuntimeException failure) {
                // 큐나 DB가 답하지 않는다. 루프를 세우면 되살아난 뒤에도 아무도 메시지를 꺼내지 않는다.
                log.warn("message screening worker loop failed: {}", failure.toString());
                backOff();
            }
        }
    }

    private void backOff() {
        try {
            TimeUnit.MILLISECONDS.sleep(FAILURE_BACKOFF.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }
}

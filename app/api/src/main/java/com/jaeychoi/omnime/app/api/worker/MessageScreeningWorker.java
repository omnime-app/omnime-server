package com.jaeychoi.omnime.app.api.worker;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.ResidentLoops;
import com.jaeychoi.omnime.domain.integration.message.MessageScreeningQueue;
import com.jaeychoi.omnime.domain.integration.message.ScreeningCandidate;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.GatherRoomMessages;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceVerdict;
import com.jaeychoi.omnime.domain.interpretation.ai.ScreenMessageRelevance;

import lombok.extern.slf4j.Slf4j;

/**
 * 메신저에서 온 메시지가 정말 일정 얘기인지 판정하고, 그런 것만 저장해 해석으로 넘긴다.
 *
 * <p><b>관문은 여기 하나다.</b> 한때 수신 시점에 낮은 문턱이 하나 더 있어 애매한 메시지를 저장해
 * 두었지만, 그 밴드에 걸린 메시지를 다시 읽는 코드가 저장소에 없었다 — 값어치를 내지 않는 저장은
 * 남의 대화를 쌓아 두는 일일 뿐이라 없앴다.
 *
 * <p>임베딩도 여기서 뜬다. 수신 경로는 3초 안에 답해야 하는 제공자를 붙들고 있어 외부 호출을 태울
 * 자리가 아니고, 어차피 벡터가 필요한 것은 판정하는 이 자리뿐이다.
 *
 * <p><b>꺼내는 것은 방의 메시지 하나다.</b> 같은 방을 여러 사람이 골랐어도 본문은 수신 경로에서 한 번
 * 가져왔고 관문도 여기서 한 번 돈다. 사람마다 갈라지는 것은 통과한 뒤다({@code passedGate}).
 *
 * <p><b>방 단위로 받은 메시지는 통과하면 방 묶음 통으로 간다</b>({@link GatherRoomMessages}). 곧바로 사람마다 나누지 않고,
 * 방이 조용해지면 묶음 워커({@link RoomBundleWorker})가 받는 사람마다 묶음 하나를 요청 하나로 나눠 준다. 떨어진 메시지도 방의 최근
 * 말로 잠깐(Redis, 하루) 남는다 — 다음 묶음의 문맥이다. 연동 하나가 읽어 온 글(네이버 밴드)은 지금처럼 글 하나가 요청 하나다.
 *
 * <p><b>순서는 판정 → 저장 → 싣기다.</b> 저장이 판정 뒤에 있어야 걸린 메시지가 DB에 한 번도 닿지
 * 않고, 싣기가 저장 뒤에 있어야 아직 없는 메시지를 가리키는 잡이 생기지 않는다. 싣기가 실패해도
 * 해석 잡은 이미 {@code interpretation_jobs}에 {@code PENDING}으로 남아 그쪽 스윕이 되찾는다.
 *
 * <p>이 루프가 꺼낸 뒤 죽으면 그 메시지는 사라진다. 아직 저장 전이라 되찾을 곳이 없고, 그 유실을
 * 감수한 이유는 {@link MessageScreeningQueue}에 적어 뒀다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MessageScreeningWorker implements SmartLifecycle {

    /** 워커 표의 상주 워커 이름. 루프가 돌 때마다 메모리 한 칸을 고치고, 표에는 30초마다 한 번 쓴다({@link ResidentLoops}). */
    static final String LOOP_NAME = "MessageScreeningWorker.loop";

    private static final Duration FAILURE_BACKOFF = Duration.ofSeconds(1);

    private final MessageScreeningQueue queue;
    private final StoreScreenedMessage screened;
    private final ScreenMessageRelevance relevance;
    private final GatherRoomMessages gatherRoomMessages;
    private final RoomBundleWorker roomBundles;
    private final RoomPostHandOff handOff;
    private final Duration pollTimeout;
    private final Duration shutdownTimeout;
    private final ExecutorService loop = Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().name("message-screening-worker").unstarted(runnable));

    private volatile boolean running;

    public MessageScreeningWorker(
            MessageScreeningQueue queue,
            StoreScreenedMessage screened,
            ScreenMessageRelevance relevance,
            GatherRoomMessages gatherRoomMessages,
            RoomBundleWorker roomBundles,
            RoomPostHandOff handOff,
            @Value("${omnime.worker.poll-timeout}") Duration pollTimeout,
            @Value("${omnime.worker.shutdown-timeout}") Duration shutdownTimeout) {
        this.queue = queue;
        this.screened = screened;
        this.relevance = relevance;
        this.gatherRoomMessages = gatherRoomMessages;
        this.roomBundles = roomBundles;
        this.handOff = handOff;
        this.pollTimeout = pollTimeout;
        this.shutdownTimeout = shutdownTimeout;
    }

    @Override
    public void start() {
        running = true;
        ResidentLoops.started(LOOP_NAME);
        submitLoop();
        log.info("message screening worker started");
    }

    /**
     * **돌고 있는 것 하나가 끝나기를 기다린 뒤 멈춘다.**
     *
     * <p>중간에 끊으면 그 잡은 {@code RUNNING}인 채 남고, 스윕이 되살려 <b>같은 입력으로 AI를 한 번 더
     * 부른다</b> — 사용자는 그만큼 더 기다리고 비용은 두 번 나간다. 배포는 이 서버에서 가장 자주
     * 일어나는 "멈춤"이라, 배포할 때마다 그 일이 생기는 셈이었다.
     *
     * <p>기다림이 안전한 이유는 루프가 <b>한 번에 하나</b>만 집기 때문이다. {@code running}을 내리면
     * 지금 것을 끝낸 뒤 다음을 집지 않고 빠져나온다. 큐에서 대기 중이었다면 poll 타임아웃 안에 돌아온다.
     */
    @Override
    public void stop() {
        running = false;
        loop.shutdown();
        try {
            if (!loop.awaitTermination(shutdownTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("message screening worker did not finish within {}, interrupting", shutdownTimeout);
                loop.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            loop.shutdownNow();
        }
        log.info("message screening worker stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * 방의 메시지 하나를 판정한다. <b>받는 사람이 몇이든 관문은 한 번이다</b> — 판정하는 것은 글이지
     * 사람이 아니다.
     */
    void screen(ScreeningCandidate candidate) {
        RelevanceVerdict verdict = relevance.screen(candidate.text());
        if (!verdict.worthInterpreting()) {
            // 저장하지 않고 그대로 버린다. 이 메시지는 누구 몫으로도 DB에 한 번도 닿지 않는다. 그래서
            // 점수만은 로그에 남긴다 — 남기지 않으면 관문이 무엇을 버리는지 볼 곳이 없다. 본문은 남기지 않는다.
            log.info(
                    "screening rejected a message fetched by connection {} for {} recipients: score {} ({} chars)",
                    candidate.fetchedByConnectionId(),
                    candidate.recipientConnectionIds().size(),
                    verdict.score(),
                    candidate.text() == null ? 0 : candidate.text().length());
            if (candidate.bundled()) {
                // DB가 아니라 방의 최근 말로만(Redis, 하루) 남긴다. 다음 묶음이 열릴 때 그 앞의 문맥이 된다.
                gatherRoomMessages.remember(candidate);
            }
            return;
        }

        // 판정하지 못한 것은 점수가 없다. NaN을 그대로 넣으면 나중에 분포를 볼 때 실제 점수와 섞인다.
        Float score = Float.isNaN(verdict.score()) ? null : verdict.score();
        passedGate(candidate, score);
    }

    /**
     * <b>방 R의 메시지 하나가 관문을 통과한 자리.</b> 방 단위로 받은 메시지는 방 묶음 통에 넣는다 — 사람마다 나누는 일은 방이
     * 조용해진 뒤 묶음 워커가 한다. 통이 가득 찼으면 기다리지 않고 지금 나눠 준다.
     *
     * <p>연동 하나가 읽어 온 글(네이버 밴드)은 묶지 않는다. 그 사람 몫으로 저장하고 곧바로 요청 하나로 넘긴다.
     */
    private void passedGate(ScreeningCandidate candidate, Float score) {
        if (candidate.bundled()) {
            gatherRoomMessages.gather(candidate, score).ifPresent(roomBundles::flush);
            return;
        }
        screened.store(candidate, score).forEach(handOff::handOff);
    }

    private void drainQueue() {
        while (running) {
            ResidentLoops.beat(LOOP_NAME);
            try {
                queue.poll(pollTimeout).ifPresent(this::screen);
            } catch (Throwable failure) {
                // RuntimeException만 잡으면 Error 하나에 루프가 통째로 죽는다. 임베딩 런타임처럼
                // 네이티브를 타는 부품은 Error를 던질 수 있고, 그때 이 루프가 조용히 사라졌다.
                log.error("message screening worker loop failed: {}", failure.toString(), failure);
                if (failure instanceof VirtualMachineError fatal) {
                    // 힙이나 스택이 무너진 상태에서 더 도는 것은 의미가 없다. 여기서만 멈춘다.
                    running = false;
                    throw fatal;
                }
                backOff();
            }
        }
    }

    /**
     * 루프가 어떤 이유로든 빠져나오면 다시 올린다.
     *
     * <p><b>스레드는 살아 있는데 아무도 큐를 꺼내지 않는 상태가 가장 나쁘다.</b> 겉으로는 멀쩡하고
     * 헬스체크도 통과하는데 잡만 조용히 쌓인다 — 실제로 그렇게 몇 시간을 흘려보냈다.
     * {@code submit}이 돌려주는 Future는 아무도 읽지 않으므로 루프가 죽어도 예외가 어디에도 남지
     * 않는다. 그래서 끝나는 자리를 직접 잡는다.
     */
    private void submitLoop() {
        loop.submit(() -> {
            try {
                drainQueue();
            } finally {
                if (running) {
                    log.error("message screening worker loop exited while running, restarting");
                    ResidentLoops.restarted(LOOP_NAME);
                    backOff();
                    submitLoop();
                }
            }
        });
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

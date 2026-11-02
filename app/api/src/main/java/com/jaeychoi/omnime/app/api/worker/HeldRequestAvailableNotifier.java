package com.jaeychoi.omnime.app.api.worker;

import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.ResumableHeldRequests;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 한도가 새로 시작돼 보관함 요청을 다시 보낼 수 있게 된 사람에게 알린다.
 *
 * <p><b>왜 알림이 필요한가.</b> 보관함은 스스로 풀리지 않는다({@link HeldInterpretations}) — 달이
 * 바뀌어도 자동으로 돌지 않고 무엇을 되살릴지는 사용자가 고른다. 그 결정을 사용자가 하려면 고를 수
 * 있게 됐다는 것부터 알아야 하는데, 알려 주지 않으면 그 순간은 앱을 우연히 여는 날까지 오지 않는다.
 * 붙잡힌 그 회의는 그 사이에 지나간다.
 *
 * <p><b>풀어 주지는 않는다.</b> 알림 하나를 보내고 끝이다. 자동으로 돌리면 새 달의 한도가 앱을 열기도
 * 전에 줄어 있고, 사용자가 이미 마음을 접은 요청에까지 비용이 나간다.
 *
 * <p><b>구간마다 한 통이다.</b> 키가 한도 구간의 시작 시각이라 발송 원장이 그 뒤를 막는다. 이 워커가
 * 몇 분마다 돌든, 서버가 몇 대든, 한 사람이 한 구간에 받는 것은 한 통이다 — 멱등성은 주기나 잠금이
 * 아니라 그 키에 걸려 있다.
 *
 * <p><b>분산 락이 없는 이유도 같다.</b> {@code SendPushNotification}이 보내기 전에 원장을 끊으므로
 * 여러 대가 겹쳐 돌아도 발송은 한 번이다. 워커 단위로 한 대만 통과시키는 것은 이 자리에서 아무것도
 * 더 사 주지 않는다.
 *
 * <p>{@code @EnableScheduling}은 {@link InterpretationWorker}에 붙어 있다. 워커를 끄면 이 주기 실행도
 * 함께 꺼져야 하므로 여기 다시 붙이지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class HeldRequestAvailableNotifier {

    /**
     * 한 회차에 훑는 사람 수. 전부를 한 번에 훑지 않아도 되는 이유는 이 소식이 급하지 않기 때문이다 —
     * 한도는 이미 풀려 있고, 다음 회차가 남은 사람을 이어 집는다.
     */
    private static final int BATCH_SIZE = 200;

    private final HeldInterpretations heldInterpretations;
    private final SendPushNotification sendPushNotification;

    /**
     * 대상을 고르는 질의가 실패하는 경우를 여기서 잡는다. 개별 발송의 실패는
     * {@link SendPushNotification} 뒤의 게이트웨이가 삼킨다.
     *
     * <p>{@code RuntimeException}만 잡으면 {@code Error} 하나에 이 자리가 조용히 멈춘다. 스케줄러는
     * 예외를 삼키고 다음 회차를 돌리지만, 무엇이 어디서 멈췄는지는 우리가 남겨야 한다.
     */
    @Scheduled(fixedDelayString = "${interpretation.held-request.notify-interval}")
    void notifyWhoeverCanSendAgain() {
        try {
            List<ResumableHeldRequests> resumable = heldInterpretations.resumable(BATCH_SIZE);
            resumable.forEach(this::notifyOne);
            WorkerRun.processed(resumable.size());
            if (!resumable.isEmpty()) {
                log.info("held request notice considered {} user(s)", resumable.size());
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("held request notice failed: {}", failure.toString(), failure);
        }
    }

    private void notifyOne(ResumableHeldRequests resumable) {
        sendPushNotification.send(
                resumable.userId(),
                NotificationCategory.HELD_REQUEST,
                NotificationKey.heldRequestAvailable(resumable.periodStartsAt()),
                copyFor(resumable.heldCount()));
    }

    /**
     * 몇 건이 기다리는지를 싣는다. "다시 보낼 수 있어요"만으로는 열어 볼 이유가 되지 않지만, 그 안에
     * 세 건이 있다는 것은 이유가 된다.
     *
     * <p>{@code type}을 함께 보내 앱이 보관함으로 곧바로 연다. 설정 안에 있는 화면이라 알림을 받고도
     * 걸어 들어가야 하면 그 사이에 의도가 흩어진다.
     */
    private static PushNotification copyFor(long heldCount) {
        return new PushNotification(
                "보관함 요청을 다시 보낼 수 있어요",
                "한도가 새로 시작됐어요. 보관함에 " + heldCount + "건이 기다리고 있어요.",
                java.util.Map.of("type", "held_request_available"));
    }
}

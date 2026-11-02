package com.jaeychoi.omnime.app.api.worker;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.StoreScreenedMessage;
import com.jaeychoi.omnime.domain.integration.message.bundle.ClaimRoomBundles;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundle;
import com.jaeychoi.omnime.domain.integration.message.bundle.RoomBundleKey;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 읽을 때가 된 방 묶음을 집어 <b>받는 사람마다 해석 요청 하나</b>로 나눠 준다.
 *
 * <p>읽을 때는 셋 중 이른 것이다 — 방이 3분 조용할 때, 20개가 찼을 때, 통이 열린 지 10분일 때({@code integration.bundle}). 조용함과
 * 길이는 쓸기({@link #sweep})가 짧은 주기로 찾고, 가득 찬 통은 선별 워커가 곧바로 부른다({@link #flush}).
 *
 * <p>나눠 주는 순서는 이렇다.
 *
 * <ol>
 *   <li>통에서 묶음을 <b>한 번만</b> 집는다 — 서버가 여러 대여도 받는 쪽은 하나다
 *   <li>문맥(묶음 앞 말, 가명 붙은 것)을 묶음 id로 남긴다 — Redis에 하루, DB에는 남기지 않는다
 *   <li>받을 사람을 정한다 — 지금도 그 방에 있는지 제공자에게 묻는 일이 여기서 끝난다
 *   <li>사람마다 <b>한 트랜잭션에</b> 그 사람 몫의 메시지를 저장하고 해석 잡 하나를 만든다
 *   <li>끝을 알린다
 * </ol>
 *
 * <p><b>전달은 최소 한 번이고 결과는 한 번이다.</b> 4와 5 사이에 서버가 죽으면 잠시 뒤({@code claim-lease}) 다른 서버가 이어받아
 * 처음부터 다시 나눠 준다. 이미 나눠 준 사람 몫은 메시지가 저장돼 있어 넘길 것이 없고(수신 저장의 유니크), 그렇지 않은 사람 몫은 처음처럼
 * 저장된다. 저장과 잡이 한 트랜잭션이라 메시지만 남고 잡이 없는 사람이 생기지 않는다. (묶음, 연동) 유니크가 마지막 방어선이다.
 *
 * <p>한 사람 몫이 실패해도 나머지 사람에게는 나눠 준다. 그리고 끝을 알리지 않는다 — 이어받는 서버가 실패한 사람 몫만 다시 해 본다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RoomBundleWorker {

    private final ClaimRoomBundles claims;
    private final StoreScreenedMessage screened;
    private final RoomPostHandOff handOff;
    /** 사람 몫마다 저장과 잡을 한 트랜잭션에 넣는다. Spring Boot가 올리는 {@code TransactionTemplate}이다. */
    private final TransactionOperations transactions;

    /** 조용해졌거나 너무 길어진 방, 그리고 나눠 주다 멈춘 묶음. 한 방의 실패는 그 방만 다음 회차로 미룬다. */
    @Scheduled(fixedDelayString = "${integration.bundle.tick}")
    void sweep() {
        try {
            for (RoomBundleKey room : claims.dueRooms()) {
                flush(room);
            }
            for (UUID stalled : claims.stalled()) {
                claims.reclaim(stalled).ifPresent(this::deliverQuietly);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("room bundle sweep failed: {}", failure.toString(), failure);
        }
    }

    /** 이 방의 묶음을 지금 나눠 준다. 때가 아니거나 남이 먼저 집었으면 아무것도 하지 않는다. */
    void flush(RoomBundleKey room) {
        claims.claim(room).ifPresent(this::deliverQuietly);
    }

    private void deliverQuietly(RoomBundle bundle) {
        try {
            deliver(bundle);
        } catch (RuntimeException failure) {
            // 끝을 알리지 않았으므로 묶음은 남아 있고, 잠시 뒤 이어받는다.
            log.warn("room bundle {} delivery deferred: {}", bundle.id(), failure.toString());
        }
    }

    void deliver(RoomBundle bundle) {
        keepContext(bundle);
        int failed = 0;
        int delivered = 0;
        for (IntegrationConnection recipient : screened.bundleRecipients(bundle)) {
            try {
                Boolean handedOff = transactions.execute(status -> screened.storeBundleFor(bundle, recipient)
                        .map(delivery -> {
                            handOff.handOff(delivery);
                            return true;
                        })
                        .orElse(false));
                if (Boolean.TRUE.equals(handedOff)) {
                    delivered++;
                }
            } catch (RuntimeException failure) {
                failed++;
                log.warn(
                        "room bundle {} could not be delivered to connection {}: {}",
                        bundle.id(),
                        recipient.id(),
                        failure.toString());
            }
        }
        if (failed > 0) {
            throw new IllegalStateException(
                    "room bundle " + bundle.id() + " failed for " + failed + " recipient(s); left for a retry");
        }
        claims.complete(bundle);
        log.info(
                "room bundle {} of {} message(s) delivered to {} recipient(s)",
                bundle.id(),
                bundle.messages().size(),
                delivered);
    }

    /**
     * 문맥은 덧붙임이다. 남기지 못해도 나눠 주기는 그대로 간다 — 해석이 그 묶음을 문맥 없이 읽을 뿐이다. 이것 하나 때문에 묶음을
     * 붙들면 제안이 늦어진다.
     */
    private void keepContext(RoomBundle bundle) {
        try {
            claims.keepContext(bundle);
        } catch (RuntimeException unavailable) {
            log.warn("room bundle {} context was not kept: {}", bundle.id(), unavailable.toString());
        }
    }
}

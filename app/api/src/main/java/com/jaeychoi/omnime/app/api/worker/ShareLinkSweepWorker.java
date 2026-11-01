package com.jaeychoi.omnime.app.api.worker;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 끝나거나 꺼진 지 오래된 초대 링크를 지운다. 지우지 않으면 링크 표만 영원히 자란다.
 *
 * <p>바로 지우지 않고 얼마간 두는 이유는 그 사이 링크를 연 사람에게 "그런 링크가 없어요"(404)가 아니라 "만료된 링크예요"(410)를
 * 보여 주기 위해서다. 끄기 전까지 켜 두는 링크(끝 시각이 없는 것)는 꺼진 뒤에만 지운다. 공유 멈추기는 이 정리를 기다리지 않고
 * 그 일정의 링크를 곧바로 지운다.
 *
 * <p><b>분산 락이 없다.</b> 한 문장 {@code DELETE}라 여러 대가 겹쳐 돌아도 결과가 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ShareLinkSweepWorker {

    private final ShareLinks links;
    private final SharingProperties sharing;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${schedule.sharing.link-sweep-interval}")
    void forgetEndedLinks() {
        try {
            int deleted = links.deleteEndedBefore(clock.instant().minus(sharing.linkRetention()));
            WorkerRun.processed(deleted);
            if (deleted > 0) {
                log.info("share link sweep deleted {} links", deleted);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("share link sweep failed: {}", failure.toString(), failure);
        }
    }
}

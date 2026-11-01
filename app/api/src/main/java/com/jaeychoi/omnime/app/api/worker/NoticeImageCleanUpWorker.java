package com.jaeychoi.omnime.app.api.worker;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.app.api.worker.run.WorkerRun;
import com.jaeychoi.omnime.domain.admin.notice.image.CleanUpNoticeImages;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 어느 공지에도 묶이지 않은 사진을 지운다. 지우지 않으면 쓰다 버린 공지의 사진이 공개 버킷에 영원히 남는다.
 *
 * <p><b>분산 락이 없다.</b> 같은 사진을 두 대가 지워도 저장소는 "없는 객체 = 성공"이고 행 삭제는 한쪽만 된다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omnime.worker", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NoticeImageCleanUpWorker {

    private final CleanUpNoticeImages cleanUp;

    @Scheduled(fixedDelayString = "${admin.notice-images.cleanup-interval}")
    void removeUnlinkedImages() {
        try {
            int deleted = cleanUp.run();
            WorkerRun.processed(deleted);
            if (deleted > 0) {
                log.info("notice image clean-up deleted {} images", deleted);
            }
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            WorkerRun.failed(failure);
            log.warn("notice image clean-up failed: {}", failure.toString(), failure);
        }
    }
}

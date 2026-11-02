package com.jaeychoi.omnime.domain.admin.worker;

import java.time.Duration;
import java.util.Optional;

/**
 * 이 서버에 올라와 있는 워커 하나. 기록이 아직 없는 워커도 표에 줄이 서도록, 기록과 따로 서버가 안다.
 *
 * @param interval 정기 작업의 주기(fixedDelay). 상주 워커와 주기를 읽지 못한 작업은 비어 있다
 */
public record KnownWorker(String name, WorkerKind kind, Optional<Duration> interval) {

    public KnownWorker {
        interval = interval == null ? Optional.empty() : interval;
    }
}

package com.jaeychoi.omnime.domain.analytics;

import java.time.LocalDate;
import java.util.UUID;

public interface UserActivityRepository {

    /**
     * 이 사용자가 이 UTC 날짜에 활성이었다고 적는다. 이미 적혀 있으면 아무것도 하지 않는다.
     *
     * @return 적었거나 이미 적혀 있었으면 {@code true}. 저장소가 받지 못했으면 {@code false} — 활성 기록은
     *     요청을 실패시킬 이유가 아니므로 던지지 않고, 부르는 쪽이 다음 요청에서 다시 시도하게 한다.
     */
    boolean recordDay(UUID userId, LocalDate day);
}

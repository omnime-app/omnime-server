package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Duration;
import java.util.UUID;

/**
 * 한 사용자가 고른 방을 다시 읽기까지의 간격. <b>요금제가 정한다</b> — 무료는 길고 구독은 짧다.
 * {@link com.jaeychoi.omnime.domain.integration.calendarimport.CalendarImportCadence}와 같은 까닭으로 포트다.
 */
public interface IntegrationPollCadence {

    Duration intervalFor(UUID userId);
}

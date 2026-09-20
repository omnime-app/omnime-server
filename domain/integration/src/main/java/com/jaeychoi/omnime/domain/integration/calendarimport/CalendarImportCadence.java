package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Duration;
import java.util.UUID;

/**
 * 한 계정을 다시 맞추기까지의 간격. <b>요금제가 정한다</b> — 무료는 길고 구독은 짧다.
 *
 * <p>요금제를 여기서 읽지 않고 포트로 받는 이유는 가져오기가 결제를 알 필요가 없어서다. 이 모듈은
 * "이 사용자를 얼마 만에 다시 부를지"만 묻고, 그 답을 어디서 가져오는지는 조립하는 쪽이 정한다.
 */
public interface CalendarImportCadence {

    Duration intervalFor(UUID userId);

    /**
     * 어느 요금제에서도 아직 때가 아닌 계정을 질의에서 미리 걷어내기 위한 값. 가장 짧은 간격이라
     * 이보다 최근에 맞춘 계정은 볼 것도 없다. 여기서 살아남은 계정만 {@link #intervalFor}로 가른다.
     */
    Duration shortestInterval();
}

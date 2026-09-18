package com.jaeychoi.omnime.domain.admin.onboarding;

import java.time.Duration;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

public interface OnboardingFollowUpRepository {

    /**
     * 기간 안에 {@code anchor}를 처음 보낸 사람 가운데, 그 시각부터 {@code within} 안에 {@code follow}를 보낸
     * 사람을 센다. 이벤트 수는 그 사람들이 그 사이에 보낸 {@code follow}의 수다.
     *
     * <p>필터는 {@code anchor} 쪽에 건다. 같은 사람이 뒤따라 보낸 이벤트까지 버전으로 거르면 그 사이에 앱을
     * 올린 사람이 빠진다.
     */
    FunnelStep countFollowedWithin(
            String stepName, String anchor, String follow, Duration within, MetricWindow window, EventFilter filter);
}

package com.jaeychoi.omnime.domain.admin.growth;

import java.time.Duration;
import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 가입 코호트 집계. 뜻은 {@link Activation}에 있다. {@code now}는 {@code matured}를 가르는 지금이다.
 * {@code maturedFirstRegistration}은 7일이 지난 사람 가운데 첫 요청과 첫 등록을 모두 한 사람이다.
 */
public interface ActivationRepository {

    Counts count(MetricWindow window, Duration followUp, Instant now, EventFilter filter);

    record Counts(
            long signedUp,
            long matured,
            long onboardingCompleted,
            long firstRequest,
            long firstRegistration,
            long maturedFirstRequest,
            long maturedFirstRegistration) {}
}

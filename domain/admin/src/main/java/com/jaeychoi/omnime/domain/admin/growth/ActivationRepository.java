package com.jaeychoi.omnime.domain.admin.growth;

import java.time.Duration;
import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 가입 코호트 집계. 뜻은 {@link Activation}에 있다. {@code now}는 {@code matured}를 가르는 지금이다. */
public interface ActivationRepository {

    Counts count(MetricWindow window, Duration followUp, Instant now, EventFilter filter);

    record Counts(long signedUp, long matured, long onboardingCompleted, long firstRequest, long firstRegistration) {}
}

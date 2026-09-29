package com.jaeychoi.omnime.domain.admin.growth;

import java.time.Clock;
import java.time.Duration;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/** 성장 › 활성화. 숫자마다의 뜻은 {@link Activation}에 있다. */
@RequiredArgsConstructor
public class GetActivation {

    /**
     * 가입 뒤 첫 요청·첫 등록을 기다려 주는 시간. 입력할 거리가 생기기까지 하루는 짧고, 한 주를 넘기면 온보딩이 데려온 것인지
     * 흐려진다.
     */
    public static final Duration FOLLOW_UP = Duration.ofDays(7);

    private final ActivationRepository activations;
    private final Clock clock;

    public Activation of(MetricWindow window, EventFilter filter) {
        ActivationRepository.Counts counts = activations.count(window, FOLLOW_UP, clock.instant(), filter);
        return new Activation(
                window,
                filter,
                FOLLOW_UP.toDays(),
                counts.signedUp(),
                counts.matured(),
                counts.onboardingCompleted(),
                counts.firstRequest(),
                counts.firstRegistration(),
                counts.maturedFirstRequest(),
                counts.maturedFirstRegistration(),
                Activation.rate(counts.onboardingCompleted(), counts.signedUp()),
                Activation.rate(counts.maturedFirstRequest(), counts.matured()),
                Activation.rate(counts.maturedFirstRegistration(), counts.maturedFirstRequest()));
    }
}

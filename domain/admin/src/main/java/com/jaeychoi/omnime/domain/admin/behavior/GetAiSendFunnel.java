package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 이탈 지점 › AI 열고 보내기. {@code opened}({@code conversation_opened}) → {@code sent}(같은 세션에서 연 뒤의 {@code omni_message_sent}).
 *
 * <p>퍼널과 같은 포트로 같은 세션 방식으로 센다 — 같은 이벤트를 두 질의가 다르게 세면 화면마다 숫자가 어긋난다. 메모·AI 분석처럼 보내고
 * 나서 여는 들어온 곳은 보낸 것이 연 것보다 앞이라, 열고 나서 또 보내지 않으면 {@code sent}에 들지 않는다.
 *
 * <p>{@code abandonedEntries}는 {@code conversation_closed.sent=false}를 들어온 곳별로 센 것이다. 앱이 닫을 때 "이번 방문에 보냈나"를 직접
 * 실으므로 세션을 잇지 않고도 센다.
 */
@RequiredArgsConstructor
public class GetAiSendFunnel {

    static final List<FunnelStepDefinition> STEPS = List.of(
            new FunnelStepDefinition("opened", List.of("conversation_opened")),
            new FunnelStepDefinition("sent", List.of("omni_message_sent")));

    private final FunnelRepository funnel;
    private final BehaviorEventRepository events;

    public AiSendFunnel of(MetricWindow window, EventFilter filter) {
        return new AiSendFunnel(
                window,
                filter,
                FunnelStep.withRates(funnel.countSteps(STEPS, window, FunnelMode.SAME_SESSION, filter)),
                events.abandonedEntries(window, filter));
    }
}

package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

/**
 * 퍼널 한 단계의 정의. 이벤트가 여럿이면 <b>그중 하나라도</b> 한 사람이 이 단계에 온 것이다 — "입력
 * 완료"는 가져오기 제출과 직접 만들기 중 어느 쪽으로든 끝낼 수 있다.
 */
public record FunnelStepDefinition(String name, List<String> events) {

    public FunnelStepDefinition {
        events = List.copyOf(events);
    }

    public static FunnelStepDefinition single(String event) {
        return new FunnelStepDefinition(event, List.of(event));
    }

    public boolean composite() {
        return events.size() > 1;
    }
}

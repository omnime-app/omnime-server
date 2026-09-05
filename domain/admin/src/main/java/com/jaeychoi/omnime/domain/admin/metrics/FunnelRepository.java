package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.List;

public interface FunnelRepository {

    /**
     * 이 이름들의 이벤트를 <b>준 순서 그대로</b> 세어 돌려준다. 한 건도 없는 이름도 0으로 자리를
     * 지킨다 — 빠지면 화면에서 단계가 사라져 "이탈이 100%"와 "아직 아무도 안 왔다"가 같아 보인다.
     */
    List<FunnelStep> countSteps(List<String> names, MetricWindow window);

    /** 한 이벤트를 속성 키 하나로 쪼갠다. 값이 없는 이벤트는 세지 않는다. */
    List<FunnelValueCount> breakDownBy(String name, String propKey, MetricWindow window);
}

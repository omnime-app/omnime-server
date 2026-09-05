package com.jaeychoi.omnime.domain.analytics;

import java.util.List;

public interface AnalyticsEventRepository {

    /**
     * 아직 없는 {@code clientEventId}만 저장하고 새로 저장된 건수를 돌려준다.
     *
     * <p>이미 있는 것을 오류로 만들지 않는 것이 이 포트의 계약이다. 재전송이 정상 경로라 중복은
     * 예외가 아니라 예상된 입력이다.
     */
    int saveNew(List<AnalyticsEvent> events);
}

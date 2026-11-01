package com.jaeychoi.omnime.domain.admin.catalog;

import java.util.List;
import java.util.Set;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

public interface UnclassifiedEventRepository {

    /** 기간 안에 들어온 이벤트 가운데 이름이 {@code known}에 없는 것, 이름별 건수가 많은 순. */
    List<UnclassifiedEvent> countOutside(Set<String> known, MetricWindow window, EventFilter filter);
}

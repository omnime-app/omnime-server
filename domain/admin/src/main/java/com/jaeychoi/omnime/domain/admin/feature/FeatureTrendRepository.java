package com.jaeychoi.omnime.domain.admin.feature;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 기능 항목의 UTC 하루별 건수와 사람. 값이 있는 날만 돌려준다. 서버 기록 항목의 뜻은 {@link ServerFeature}와 같다. */
public interface FeatureTrendRepository {

    List<FeatureDay> eventByDay(String event, MetricWindow window, EventFilter filter);

    List<FeatureDay> serverByDay(ServerFeature feature, MetricWindow window, boolean excludeTestUsers);
}

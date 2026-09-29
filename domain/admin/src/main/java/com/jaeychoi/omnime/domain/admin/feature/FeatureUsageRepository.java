package com.jaeychoi.omnime.domain.admin.feature;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 서버 기록으로 세는 기능 항목. 뜻은 {@link ServerFeature}에 있다. */
public interface FeatureUsageRepository {

    FeatureItem count(ServerFeature feature, MetricWindow window, boolean excludeTestUsers);
}

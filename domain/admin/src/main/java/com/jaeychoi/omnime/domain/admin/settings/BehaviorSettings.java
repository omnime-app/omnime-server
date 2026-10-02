package com.jaeychoi.omnime.domain.admin.settings;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 사용 행동 › 설정 선택. 뜻은 {@link GetBehaviorSettings}에 있다. */
public record BehaviorSettings(
        MetricWindow window,
        EventFilter filter,
        Optional<Instant> measuredSince,
        long activeUsers,
        long settingsVisitors,
        long changers,
        List<OpenedSettingsItem> opened,
        List<ChangedSetting> changed,
        CurrentSettings current,
        List<InquiryCount> inquiries) {}

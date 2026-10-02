package com.jaeychoi.omnime.domain.admin.settings;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 설정 선택의 집계. 앱 이벤트 쪽은 {@link EventFilter} 전부가, 서버 표 쪽(자동화·알림·문의)은 시험 계정 빼기만 걸린다. 목록은 많은
 * 순이다. 뜻은 {@link GetBehaviorSettings}에 있다.
 */
public interface SettingsBehaviorRepository {

    long settingsVisitors(MetricWindow window, EventFilter filter);

    long changers(MetricWindow window, EventFilter filter);

    List<OpenedSettingsItem> opened(MetricWindow window, EventFilter filter);

    List<ChangedSetting> changed(MetricWindow window, EventFilter filter);

    List<ValueUsers> themes(MetricWindow window, EventFilter filter);

    List<ValueUsers> automationModes(boolean excludeTestUsers);

    /** 알림 종류마다 한 줄, {@link GetBehaviorSettings}에 적힌 순서로. 행이 없어도 0으로 자리를 지킨다. */
    List<NotificationPreference> notifications(boolean excludeTestUsers);

    List<InquiryCount> inquiries(MetricWindow window, boolean excludeTestUsers);
}

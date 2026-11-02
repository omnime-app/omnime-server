package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEventRepository;
import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.feature.FeatureTrendRepository;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsageRepository;
import com.jaeychoi.omnime.domain.admin.growth.ActivationRepository;
import com.jaeychoi.omnime.domain.admin.home.HomeMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.DeletedSchedulesRepository;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTimeRepository;
import com.jaeychoi.omnime.domain.admin.settings.SettingsBehaviorRepository;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;

/**
 * 운영 지표 어댑터를 배선한다. 전부 읽기 전용 집계라 JPA가 아니라 SQL이고, 같은 SQL 조각
 * ({@link EventFilterClause})을 나눠 쓰므로 한 패키지에 모은다 — 관리 계정·문의·공지 어댑터와 섞어 두면
 * 패키지가 스무 개를 넘는다.
 */
@Configuration
class AdminMetricsPersistenceConfiguration {

    @Bean
    FunnelRepository funnelRepository(JdbcTemplate jdbc) {
        return new JdbcFunnelRepository(jdbc);
    }

    @Bean
    InterpretationQualityRepository interpretationQualityRepository(JdbcTemplate jdbc) {
        return new JdbcInterpretationQualityRepository(jdbc);
    }

    @Bean
    ScreeningMetricsRepository screeningMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcScreeningMetricsRepository(jdbc);
    }

    @Bean
    UsageMetricsRepository usageMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcUsageMetricsRepository(jdbc);
    }

    @Bean
    RegistrationMetricsRepository registrationMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcRegistrationMetricsRepository(jdbc);
    }

    /** 지운 일정 지표. 지운 일정만 세는 읽기라 지움 표시가 기간 조건이다. */
    @Bean
    DeletedSchedulesRepository deletedSchedulesRepository(JdbcTemplate jdbc) {
        return new JdbcDeletedSchedulesRepository(jdbc);
    }

    @Bean
    HomeMetricsRepository homeMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcHomeMetricsRepository(jdbc);
    }

    @Bean
    AiCostRepository aiCostRepository(JdbcTemplate jdbc) {
        return new JdbcAiCostRepository(jdbc);
    }

    @Bean
    ActivationRepository activationRepository(JdbcTemplate jdbc) {
        return new JdbcActivationRepository(jdbc);
    }

    @Bean
    FeatureUsageRepository featureUsageRepository(JdbcTemplate jdbc) {
        return new JdbcFeatureUsageRepository(jdbc);
    }

    /** 기능 항목의 하루별 계열. 서버 기록 항목은 기능 사용 어댑터의 문장을 그대로 묶는다. */
    @Bean
    FeatureTrendRepository featureTrendRepository(JdbcTemplate jdbc) {
        return new JdbcFeatureTrendRepository(jdbc);
    }

    /** 카탈로그에 없는데 들어온 이벤트의 이름과 수. */
    @Bean
    UnclassifiedEventRepository unclassifiedEventRepository(JdbcTemplate jdbc) {
        return new JdbcUnclassifiedEventRepository(jdbc);
    }

    @Bean
    BehaviorEventRepository behaviorEventRepository(JdbcTemplate jdbc) {
        return new JdbcBehaviorEventRepository(jdbc);
    }

    @Bean
    ScreenTimeRepository screenTimeRepository(JdbcTemplate jdbc) {
        return new JdbcScreenTimeRepository(jdbc);
    }

    @Bean
    SettingsBehaviorRepository settingsBehaviorRepository(JdbcTemplate jdbc) {
        return new JdbcSettingsBehaviorRepository(jdbc);
    }

    /** 회원 최근 활동도 여러 표를 모으는 읽기 전용 집계라 같은 SQL 조각({@link RequestSql}·{@link ProposalSql})을 쓴다. */
    @Bean
    ActivityTimelineRepository activityTimelineRepository(JdbcTemplate jdbc) {
        return new JdbcActivityTimelineRepository(jdbc);
    }

    @Bean
    JdbcTeamMetrics jdbcTeamMetrics(JdbcTemplate jdbc) {
        return new JdbcTeamMetrics(jdbc);
    }
}

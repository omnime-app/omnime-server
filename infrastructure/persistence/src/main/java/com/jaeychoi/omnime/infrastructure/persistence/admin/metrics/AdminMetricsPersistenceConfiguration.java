package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;
import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsageRepository;
import com.jaeychoi.omnime.domain.admin.growth.ActivationRepository;
import com.jaeychoi.omnime.domain.admin.home.HomeMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;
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
    OverviewMetricsRepository overviewMetricsRepository(JdbcTemplate jdbc) {
        return new JdbcOverviewMetricsRepository(jdbc);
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

    /** 회원 최근 활동도 여러 표를 모으는 읽기 전용 집계라 같은 SQL 조각({@link RequestSql}·{@link ProposalSql})을 쓴다. */
    @Bean
    ActivityTimelineRepository activityTimelineRepository(JdbcTemplate jdbc) {
        return new JdbcActivityTimelineRepository(jdbc);
    }
}

package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFollowUpRepository;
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
    OnboardingFollowUpRepository onboardingFollowUpRepository(JdbcTemplate jdbc) {
        return new JdbcOnboardingFollowUpRepository(jdbc);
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
}

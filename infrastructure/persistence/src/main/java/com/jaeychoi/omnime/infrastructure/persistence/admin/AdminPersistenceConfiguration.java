package com.jaeychoi.omnime.infrastructure.persistence.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDirectoryRepository;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQualityRepository;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetricsRepository;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeRepository;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFollowUpRepository;
import com.jaeychoi.omnime.domain.admin.usage.UsageMetricsRepository;

/** {@code domain:admin}이 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class AdminPersistenceConfiguration {

    @Bean
    AdminRepository adminRepository(AdminJpaRepository admins) {
        return new JpaAdminRepository(admins);
    }

    @Bean
    AdminAuditLogRepository adminAuditLogRepository(AdminAuditLogJpaRepository logs) {
        return new JpaAdminAuditLogRepository(logs);
    }

    /** 회원 훑기도 읽기 전용 집계다. 운영 지표와 같은 이유로 JPA가 아니다. */
    @Bean
    AdminUserDirectoryRepository adminUserDirectoryRepository(JdbcTemplate jdbc) {
        return new JdbcAdminUserDirectoryRepository(jdbc);
    }

    /**
     * 문의 훑기도 화면 모양이다 — 작성자 닉네임과 답변자 이메일이 붙는다. 답변 쓰기가 같은 어댑터에
     * 있는 이유는 그것이 <b>조건부 UPDATE 한 번</b>이기 때문이다. 애그리거트를 읽어서 고치고 저장하면
     * 두 관리자가 같은 순간에 답할 때 나중 것이 먼저 것을 덮는다.
     */
    @Bean
    AdminInquiryRepository adminInquiryRepository(JdbcTemplate jdbc) {
        return new JdbcAdminInquiryRepository(jdbc);
    }

    /**
     * 콘솔의 공지는 사용자용 어댑터와 <b>같은 표를 다른 조건으로</b> 읽는다 — 발행 여부를 가리지
     * 않는다. 부분 수정을 한 문장으로 끝내려고 JPA가 아니라 SQL인 이유는
     * {@link JdbcAdminNoticeRepository}에 있다.
     */
    @Bean
    AdminNoticeRepository adminNoticeRepository(JdbcTemplate jdbc) {
        return new JdbcAdminNoticeRepository(jdbc);
    }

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

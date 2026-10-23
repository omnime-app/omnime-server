package com.jaeychoi.omnime.infrastructure.persistence.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.AdminRepository;
import com.jaeychoi.omnime.domain.admin.audit.AdminAuditLogQueries;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserDirectoryRepository;
import com.jaeychoi.omnime.domain.admin.inquiry.AdminInquiryRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingAudienceRepository;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingCampaignRepository;
import com.jaeychoi.omnime.domain.admin.notice.AdminNoticeRepository;
import com.jaeychoi.omnime.domain.admin.notice.image.NoticeImageRepository;
import com.jaeychoi.omnime.domain.admin.report.AdminReportRepository;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspensions;
import com.jaeychoi.omnime.domain.admin.team.AdminTeamRepository;
import com.jaeychoi.omnime.domain.admin.withdrawal.AdminWithdrawalFeedbackRepository;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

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
    NoticeImageRepository noticeImageRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcNoticeImageRepository(jdbc);
    }

    /**
     * 광고성 푸시의 후보. 사용자·수신 설정·기기 세 표를 가로지르는 읽기라 {@code domain:admin}의 포트로 두고 SQL로
     * 답한다 — 도메인 모듈끼리는 서로를 모른다.
     */
    @Bean
    MarketingAudienceRepository marketingAudienceRepository(JdbcTemplate jdbc) {
        return new JdbcMarketingAudienceRepository(jdbc);
    }

    /** 캠페인과 받는 사람을 함께 쓰는 자리가 있어 트랜잭션을 명시적으로 받는다. 어댑터는 {@code final}이다. */
    @Bean
    MarketingCampaignRepository marketingCampaignRepository(
            JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        return new JdbcMarketingCampaignRepository(jdbc, new TransactionTemplate(transactionManager));
    }

    @Bean
    AdminUserSuspensions adminUserSuspensions(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAdminUserSuspensions(jdbc);
    }

    @Bean
    AdminWithdrawalFeedbackRepository adminWithdrawalFeedbackRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAdminWithdrawalFeedbacks(jdbc);
    }

    /** 운영 콘솔의 모임 — 숨긴 모임까지 보고, 이름은 가려서 낸다. */
    @Bean
    AdminTeamRepository adminTeamRepository(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcAdminTeamRepository(jdbc, cipher);
    }

    /** 신고함 — 대상의 글은 가려서, 원문은 따로. 닫기는 조건부 UPDATE 한 문장이다. */
    @Bean
    AdminReportRepository adminReportRepository(NamedParameterJdbcTemplate jdbc, DataCipher cipher) {
        return new JdbcAdminReportRepository(jdbc, cipher);
    }

    @Bean
    AdminAuditLogQueries adminAuditLogQueries(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAdminAuditLogQueries(jdbc);
    }

    @Bean
    UserModerationCounts userModerationCounts(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserModerationCounts(jdbc);
    }
}

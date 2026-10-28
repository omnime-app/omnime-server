package com.jaeychoi.omnime.infrastructure.persistence.admin.ops;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.ops.AdminSupportCaseRepository;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLinks;

/**
 * 콘솔의 운영 채널 화면과 운영 건 칸의 어댑터를 배선한다. 둘 다 문의·신고 운영 표(ops_operators·support_cases …)를 콘솔 모양으로 읽고
 * 쓴다 — 관리 계정·문의·공지 어댑터와 섞어 두면 패키지가 스무 개를 넘는다.
 */
@Configuration
class AdminOpsPersistenceConfiguration {

    @Bean
    OpsOperatorLinks opsOperatorLinks(NamedParameterJdbcTemplate jdbc) {
        return new JdbcOpsOperatorLinks(jdbc);
    }

    @Bean
    AdminSupportCaseRepository adminSupportCaseRepository(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAdminSupportCases(jdbc);
    }
}

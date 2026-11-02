package com.jaeychoi.omnime.infrastructure.persistence.admin.account;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.account.AdminAccounts;

/** 콘솔의 관리자 계정 화면 어댑터를 배선한다. 로그인이 쓰는 {@code AdminRepository}(JPA)와 같은 표를 다른 모양으로 읽고 쓴다. */
@Configuration
class AdminAccountPersistenceConfiguration {

    @Bean
    AdminAccounts adminAccounts(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAdminAccounts(jdbc);
    }
}

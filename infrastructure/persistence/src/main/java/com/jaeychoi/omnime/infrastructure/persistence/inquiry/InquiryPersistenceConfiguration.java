package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.inquiry.InquiryInbox;
import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;

/** {@code domain:inquiry}가 선언한 포트의 어댑터를 배선한다 — 접수는 JPA, 문의함 읽기는 JDBC. */
@Configuration
class InquiryPersistenceConfiguration {

    @Bean
    InquiryRepository inquiryRepository(InquiryJpaRepository inquiries) {
        return new JpaInquiryRepository(inquiries);
    }

    @Bean
    InquiryInbox inquiryInbox(JdbcTemplate jdbc) {
        return new JdbcInquiryInbox(jdbc);
    }
}

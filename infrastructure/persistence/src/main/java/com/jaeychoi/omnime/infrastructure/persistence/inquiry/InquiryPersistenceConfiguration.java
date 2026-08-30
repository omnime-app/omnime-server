package com.jaeychoi.omnime.infrastructure.persistence.inquiry;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.inquiry.InquiryRepository;

/** {@code domain:inquiry}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class InquiryPersistenceConfiguration {

    @Bean
    InquiryRepository inquiryRepository(InquiryJpaRepository inquiries) {
        return new JpaInquiryRepository(inquiries);
    }
}

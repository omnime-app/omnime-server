package com.jaeychoi.omnime.infrastructure.persistence.notice;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.notice.NoticeImageSizes;
import com.jaeychoi.omnime.domain.notice.NoticeRepository;

/** {@code domain:notice}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class NoticePersistenceConfiguration {

    @Bean
    NoticeRepository noticeRepository(NoticeJpaRepository notices) {
        return new JpaNoticeRepository(notices);
    }

    @Bean
    NoticeImageSizes noticeImageSizes(JdbcTemplate jdbc) {
        return new JdbcNoticeImageSizes(jdbc);
    }
}

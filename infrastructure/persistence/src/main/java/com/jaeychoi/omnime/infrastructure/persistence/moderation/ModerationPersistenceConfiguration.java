package com.jaeychoi.omnime.infrastructure.persistence.moderation;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.moderation.block.UserBlocks;
import com.jaeychoi.omnime.domain.moderation.report.Reports;
import com.jaeychoi.omnime.domain.moderation.report.UserEncounters;
import com.jaeychoi.omnime.domain.moderation.report.inbox.ReportInbox;
import com.jaeychoi.omnime.domain.moderation.word.BannedWords;
import com.jaeychoi.omnime.domain.notification.PushSenderBlocks;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;

/**
 * {@code domain:moderation}이 선언한 포트의 JDBC 어댑터를 배선한다. 차단 표는 다른 모듈이 차단을 묻는 포트(일정·모임·푸시)도 함께
 * 채운다 — 같은 어댑터의 판정을 포트 타입마다 잘라 내보낸다.
 */
@Configuration
class ModerationPersistenceConfiguration {

    @Bean
    BannedWords bannedWords(NamedParameterJdbcTemplate jdbc) {
        return new JdbcBannedWords(jdbc);
    }

    @Bean
    UserBlocks userBlocks(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserBlocks(jdbc);
    }

    @Bean
    BlockedPeople blockedPeople(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserBlocks(jdbc)::relatedTo;
    }

    @Bean
    InviteBlocks inviteBlocks(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserBlocks(jdbc)::blocked;
    }

    @Bean
    PushSenderBlocks pushSenderBlocks(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserBlocks(jdbc)::eitherWay;
    }

    @Bean
    Reports reports(NamedParameterJdbcTemplate jdbc) {
        return new JdbcReports(jdbc);
    }

    @Bean
    ReportInbox reportInbox(NamedParameterJdbcTemplate jdbc) {
        return new JdbcReportInbox(jdbc);
    }

    @Bean
    UserEncounters userEncounters(NamedParameterJdbcTemplate jdbc) {
        return new JdbcUserEncounters(jdbc);
    }
}

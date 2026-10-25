package com.jaeychoi.omnime.app.api.e2e;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 네이버 가져오기를 바깥 호출 없이 끝까지 돌리려고 CalDAV 읽기를 시험용으로 덮는다. */
@TestConfiguration
class CalendarTablesE2EConfig {

    @Bean
    @Primary
    FakeCalendarReader fakeCalendarReader() {
        return new FakeCalendarReader();
    }
}

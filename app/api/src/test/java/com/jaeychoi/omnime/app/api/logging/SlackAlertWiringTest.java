package com.jaeychoi.omnime.app.api.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.jaeychoi.omnime.infrastructure.observability.SlackAlertAppender;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;

/**
 * appender를 클래스 이름으로 거는 XML은 이름을 잘못 적어도 애플리케이션이 그대로 뜬다 — 알림만
 * 조용히 없다. 실제 설정으로 컨텍스트를 띄워 그 조용한 실패를 잡는다.
 */
@SpringBootTest
@ActiveProfiles("test")
class SlackAlertWiringTest {

    /** 웹훅 URL이 없으면 통째로 꺼진다. 아무 값도 넣지 않은 저장소에서 이것이 기본 상태다. */
    @Test
    void hangsTheSlackAppenderOnTheRootLoggerButLeavesItOffWithoutAWebhookUrl() {
        Appender<ILoggingEvent> slack =
                ((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).getAppender("SLACK");

        assertThat(slack).isInstanceOf(SlackAlertAppender.class);
        assertThat(slack.isStarted()).isFalse();
    }
}

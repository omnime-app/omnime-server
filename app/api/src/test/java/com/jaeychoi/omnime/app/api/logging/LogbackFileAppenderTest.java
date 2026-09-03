package com.jaeychoi.omnime.app.api.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy;
import ch.qos.logback.core.util.FileSize;

/**
 * {@code logback-spring.xml}은 기동 길목에서 한 번 읽히고, 잘못 적혀 있어도 애플리케이션은 그대로
 * 뜬다 — 로그만 조용히 사라진다. 이 서버에서 그건 "죽은 줄도 몰랐다"와 같은 말이라 여기서 잡는다.
 *
 * <p>총 용량 상한을 함께 고정한다. 상한 없이 도는 로그는 디스크를 채우고, 그 디스크에는 Postgres가
 * 같이 살고 있다 — 로그가 넘치면 로그가 아니라 DB가 먼저 멈춘다.
 */
@SpringBootTest
@ActiveProfiles("test")
class LogbackFileAppenderTest {

    @Test
    void keepsTheFullLogForTwoWeeksUnderAHardSizeCap() {
        SizeAndTimeBasedRollingPolicy<?> policy = rollingPolicyOf("FILE");

        assertThat(policy.getMaxHistory()).isEqualTo(14);
        assertThat(totalSizeCapOf(policy)).isEqualTo(400L * 1024 * 1024);
    }

    /** 에러는 드물게 나므로 오래 남긴다. 드물수록 비교할 과거가 필요하다. */
    @Test
    void keepsTheErrorLogForTwoMonthsUnderAHardSizeCap() {
        SizeAndTimeBasedRollingPolicy<?> policy = rollingPolicyOf("ERROR_FILE");

        assertThat(policy.getMaxHistory()).isEqualTo(60);
        assertThat(totalSizeCapOf(policy)).isEqualTo(200L * 1024 * 1024);
    }

    /** 테스트가 저장소 안에 로그 디렉터리를 남기지 않는다는 것도 계약이다. */
    @Test
    void writesSomewhereOtherThanTheRepositoryWhileTesting() {
        assertThat(fileAppender("FILE").getFile()).startsWith(System.getProperty("java.io.tmpdir"));
    }

    /** logback이 {@code totalSizeCap}에 게터를 주지 않는다. 값 자체가 이 테스트의 요지라 필드를 읽는다. */
    private static long totalSizeCapOf(SizeAndTimeBasedRollingPolicy<?> policy) {
        FileSize cap = (FileSize) ReflectionTestUtils.getField(policy, "totalSizeCap");
        assertThat(cap).isNotNull();
        return cap.getSize();
    }

    private static SizeAndTimeBasedRollingPolicy<?> rollingPolicyOf(String appenderName) {
        return (SizeAndTimeBasedRollingPolicy<?>) fileAppender(appenderName).getRollingPolicy();
    }

    private static RollingFileAppender<?> fileAppender(String appenderName) {
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender(appenderName)).isInstanceOf(RollingFileAppender.class);
        return (RollingFileAppender<?>) root.getAppender(appenderName);
    }
}

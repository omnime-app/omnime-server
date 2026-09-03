package com.jaeychoi.omnime.infrastructure.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;

/**
 * 실제 슬랙을 부르지 않는다. 이 저장소의 테스트가 전부 그렇듯 게이트웨이를 가짜로 세우고, 무엇을
 * 보내려 했는지를 본문에서 읽는다.
 */
class SlackAlertAppenderTest {

    private static final String WEBHOOK_URL = "https://hooks.example.test/services/T000/B000/xxxx";
    private static final String WORKER_LOGGER = "com.jaeychoi.omnime.app.api.worker.InterpretationWorker";

    private final LoggerContext loggerContext = new LoggerContext();

    /** 설정이 없으면 통째로 꺼진다. 이것이 기본값이라, 아무것도 하지 않은 저장소가 조용한 것이 정상이다. */
    @Test
    void staysOffWhenNoWebhookUrlIsConfigured() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, null);

        appender.doAppend(errorEvent("interpretation worker loop failed"));

        assertThat(appender.isStarted()).isFalse();
        assertThat(slack.bodies()).isEmpty();
    }

    @Test
    void staysOffWhenTheSwitchIsOffEvenThoughAUrlIsThere() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL, configured -> configured.setEnabled(false));

        appender.doAppend(errorEvent("interpretation worker loop failed"));

        assertThat(slack.bodies()).isEmpty();
    }

    /** 임계값은 appender 안에 있다. XML 필터에 맡기면 설정을 잘못 고치는 날 보호가 함께 사라진다. */
    @Test
    void alertsOnErrorAndStaysSilentOnWarnAndInfo() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        appender.doAppend(event(Level.INFO, "GET /v1/schedules -> 200 in 12ms user=-"));
        appender.doAppend(event(Level.WARN, "token refresh took longer than expected"));
        appender.doAppend(event(Level.ERROR, "interpretation worker loop failed"));

        assertThat(slack.bodies()).hasSize(1);
        assertThat(slack.bodies().getFirst()).contains("interpretation worker loop failed");
    }

    /** 백오프하며 같은 실패를 반복하는 워커. 채널이 망가지지 않아야 알림이 알림으로 남는다. */
    @Test
    void sendsOneAlertWhileTheSameErrorRepeatsHundredsOfTimes() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        for (int attempt = 0; attempt < 500; attempt++) {
            appender.doAppend(errorEvent("interpretation worker loop failed"));
        }

        assertThat(slack.bodies()).hasSize(1);
    }

    /** 지문이 전부 다른 폭주도 있다. 그때를 위해 분당 천장을 따로 둔다. */
    @Test
    void capsTheNumberOfDistinctErrorsItWillSendInAMinute() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL, configured -> configured.setMaxAlertsPerMinute(3));

        for (int failure = 0; failure < 40; failure++) {
            appender.doAppend(event(
                    Level.ERROR, WORKER_LOGGER + failure, "this connector is broken beyond repair", Map.of(), null));
        }

        assertThat(slack.bodies()).hasSize(3);
    }

    /** 메시지에 섞인 숫자만 다른 반복은 같은 사건이다. 그것까지 다른 것으로 세면 냉각이 아무것도 막지 못한다. */
    @Test
    void treatsTheSameFailureWithADifferentIdentifierAsOneEvent() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        appender.doAppend(errorEvent("could not deliver push to device 0199a1c2-0000-7000-8000-000000000001"));
        appender.doAppend(errorEvent("could not deliver push to device 0199a1c2-0000-7000-8000-000000000002"));

        assertThat(slack.bodies()).hasSize(1);
    }

    @Test
    void swallowsADeliveryFailureInsteadOfLettingItReachWhoeverWroteTheLog() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender(new IOException("slack is down"));
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        assertThatCode(() -> appender.doAppend(errorEvent("interpretation worker loop failed")))
                .doesNotThrowAnyException();
    }

    /** 전송 중에 난 ERROR가 다시 알림이 되면 고리가 닫힌다. 이 종류 구현에서 가장 흔한 사고다. */
    @Test
    void dropsErrorsRaisedWhileDeliveringSoItCannotFeedItself() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);
        slack.onSend(() -> appender.doAppend(errorEvent("the http client is unhappy about something else")));

        appender.doAppend(errorEvent("interpretation worker loop failed"));

        assertThat(slack.bodies()).hasSize(1);
    }

    /** 임계값을 잘못 낮춰 놓아도 고리가 닫히지 않게, 이 패키지가 남긴 로그는 애초에 받지 않는다. */
    @Test
    void ignoresWhatItsOwnPackageLogs() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        appender.doAppend(
                event(Level.ERROR, SlackAlertAppender.class.getName(), "slack alert delivery failed", Map.of(), null));

        assertThat(slack.bodies()).isEmpty();
    }

    @Test
    void carriesTheCorrelationIdSoTheAlertPointsIntoTheFileLog() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        appender.doAppend(event(
                Level.ERROR,
                WORKER_LOGGER,
                "interpretation worker loop failed",
                Map.of("requestId", "a1b2c3d4", "userId", "0199a1c2-0000-7000-8000-000000000001"),
                new IllegalStateException("queue is gone")));

        assertThat(slack.bodies().getFirst())
                .contains("a1b2c3d4")
                .contains("0199a1c2-0000-7000-8000-000000000001")
                .contains("java.lang.IllegalStateException")
                .contains("queue is gone");
    }

    /** MDC는 누구나 아무 키나 넣는 자리다. 통째로 옮기면 언젠가 사용자 입력이 슬랙으로 새어 나간다. */
    @Test
    void leavesMdcEntriesItWasNotToldToCarryBehind() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL);

        appender.doAppend(event(
                Level.ERROR,
                WORKER_LOGGER,
                "interpretation worker loop failed",
                Map.of("requestId", "a1b2c3d4", "rawUserMessage", "내일 세 시에 병원 예약"),
                null));

        assertThat(slack.bodies().getFirst()).doesNotContain("병원").doesNotContain("rawUserMessage");
    }

    /** 스택은 통째로 보내지 않는다. 슬랙이 3000자에서 자르면 무엇이 사라졌는지 알 수 없다. */
    @Test
    void cutsTheStackTraceDownToItsFirstFrames() {
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        SlackAlertAppender appender = appender(slack, WEBHOOK_URL, configured -> configured.setStackFrames(2));

        appender.doAppend(event(Level.ERROR, WORKER_LOGGER, "boom", Map.of(), deeplyNested(40)));

        assertThat(slack.bodies().getFirst()).contains("more");
    }

    /** 로깅 스레드가 슬랙을 기다리면, 알림을 붙였다는 이유로 요청과 워커가 함께 느려진다. */
    @Test
    void deliversOnItsOwnThreadRatherThanTheOneThatWroteTheLog() throws Exception {
        CountDownLatch delivered = new CountDownLatch(1);
        RecordingSlackWebhookSender slack = new RecordingSlackWebhookSender();
        slack.onSend(() -> {
            assertThat(Thread.currentThread().getName()).isEqualTo("slack-alert");
            delivered.countDown();
        });
        SlackAlertAppender appender = new SlackAlertAppender(slack, null);
        appender.setContext(loggerContext);
        appender.setWebhookUrl(WEBHOOK_URL);
        appender.start();

        appender.doAppend(errorEvent("interpretation worker loop failed"));

        assertThat(delivered.await(5, TimeUnit.SECONDS)).isTrue();
        appender.stop();
    }

    private SlackAlertAppender appender(RecordingSlackWebhookSender slack, String webhookUrl) {
        return appender(slack, webhookUrl, configured -> {});
    }

    /** 발송을 부른 스레드에서 그대로 실행한다. 큐를 기다리지 않으므로 무엇이 나갔는지 바로 볼 수 있다. */
    private SlackAlertAppender appender(
            RecordingSlackWebhookSender slack, String webhookUrl, Consumer<SlackAlertAppender> tune) {
        Executor sameThread = Runnable::run;
        SlackAlertAppender appender = new SlackAlertAppender(slack, sameThread);
        appender.setContext(loggerContext);
        appender.setWebhookUrl(webhookUrl);
        appender.setApplicationName("omnime");
        appender.setEnvironmentName("prod");
        appender.setInstanceId("omnime-prod-1");
        tune.accept(appender);
        appender.start();
        return appender;
    }

    private LoggingEvent errorEvent(String message) {
        return event(Level.ERROR, message);
    }

    private LoggingEvent event(Level level, String message) {
        return event(level, WORKER_LOGGER, message, Map.of(), null);
    }

    private LoggingEvent event(
            Level level, String loggerName, String message, Map<String, String> context, Throwable throwable) {
        Logger logger = loggerContext.getLogger(loggerName);
        LoggingEvent event = new LoggingEvent(Logger.FQCN, logger, level, message, throwable, null);
        event.setMDCPropertyMap(context);
        return event;
    }

    private static Throwable deeplyNested(int depth) {
        if (depth == 0) {
            return new IllegalStateException("bottom");
        }
        return deeplyNested(depth - 1);
    }
}

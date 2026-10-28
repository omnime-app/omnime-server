package com.jaeychoi.omnime.infrastructure.observability;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code ERROR} 로그를 운영 채널의 웹훅으로 흘려보낸다. 본문 모양은 {@link DiscordAlertMessage}가 정한다 — 채널 이름은
 * 그 어댑터에만 있고 이 클래스·설정 키는 모른다.
 *
 * <p><b>왜 appender인가.</b> 이 서버는 간헐적으로 뜨고 로그를 사람이 들여다보지 않는다. 워커 루프가
 * 조용히 죽거나 연동이 깨져도 알 방법이 없다는 것이 실제 문제다. Spring 이벤트나 AOP로 잡으면
 * 그 경로를 지나는 실패만 잡히지만, 로깅 파이프라인에 붙으면 {@code log.error}가 어디서 불리든
 * 하나도 새지 않는다 — 정작 중요한 워커 루프의 {@code log.error}가 그 "어디서"에 해당한다.
 *
 * <p><b>설정이 없으면 통째로 꺼진다.</b> webhook URL이 비어 있으면 {@link #start()}가 appender를
 * 시작하지 않고, 시작되지 않은 appender는 이벤트를 받지 않는다. 그것이 기본값이다.
 *
 * <p><b>무한 재귀를 세 겹으로 막는다.</b> 전송 실패가 다시 {@code log.error}를 부르면 그 에러가 또
 * 알림을 만들고, 알림이 또 실패한다 — 이 종류 구현에서 가장 흔한 사고다.
 *
 * <ol>
 *   <li>이 클래스는 어떤 경우에도 {@code log.error}를 부르지 않는다. 전송 실패의 흔적은
 *       {@code WARN}으로 남기고, 이 appender는 {@code ERROR}만 받으므로 그 줄은 돌아오지 않는다.
 *   <li>전송 스레드에 표식({@code ThreadLocal})을 세워, 전송하는 동안 그 스레드에서 난 {@code ERROR}는
 *       무엇이든 버린다. HTTP 클라이언트가 스스로 남기는 로그가 여기 걸린다.
 *   <li>이 패키지에서 난 로그는 애초에 받지 않는다. 임계값을 잘못 낮춰 놓아도 고리가 닫히지 않는다.
 * </ol>
 *
 * <p><b>전송은 로깅 스레드가 하지 않는다.</b> 동기로 HTTP를 때리면 그 로그를 부른 요청이나 워커가
 * 채널이 느린 만큼 함께 느려진다. 본문 조립까지만 로깅 스레드에서 하고(그래야 재사용되는
 * {@code LoggingEvent}를 안전하게 읽는다) 발송은 전용 스레드 하나에 맡긴다. 큐가 차면 <b>버린다</b> —
 * 알림을 보내려다 애플리케이션을 세우는 것은 앞뒤가 바뀐 일이다.
 *
 * <p>폭주 제한은 {@link AlertThrottle}이 한다. 고른 방식과 이유는 그쪽에 적혀 있다.
 *
 * <p>Logback이 XML에서 이름으로 인스턴스를 만들기 때문에 이 클래스만 {@code public}이고 인자 없는
 * 생성자를 가진다. 인프라 구현을 package-private으로 두는 규칙의 예외이며, 나머지는 규칙대로다.
 */
@Slf4j
public final class ErrorAlertAppender extends UnsynchronizedAppenderBase<ILoggingEvent> {

    private static final String SELF_PACKAGE = ErrorAlertAppender.class.getPackageName();

    /** 메시지에 섞인 식별자·숫자를 지워, 같은 사건의 반복을 하나로 본다. */
    private static final Pattern IDENTIFIER =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}|\\d+");

    private static final int FINGERPRINT_MESSAGE_LENGTH = 200;

    private static final ThreadLocal<Boolean> DISPATCHING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private boolean enabled = true;
    private String webhookUrl;
    private String channelId;
    private String botToken;
    private String apiBaseUrl = "https://discord.com/api/v10";
    private boolean viaBot;
    private String applicationName = "omnime";
    private String environmentName = "unknown";
    private String instanceId;
    private long suppressionWindowSeconds = 300;
    private int maxAlertsPerMinute = 12;
    private int queueCapacity = 64;
    private int stackFrames = 12;

    private final WebhookSender injectedSender;
    private final Executor injectedExecutor;

    private WebhookSender sender;
    private Executor executor;
    private ThreadPoolExecutor ownedExecutor;
    private AlertThrottle throttle;
    private DiscordAlertMessage message;

    /** Logback이 부르는 생성자. */
    public ErrorAlertAppender() {
        this(null, null);
    }

    /** 테스트가 실제 채널과 실제 스레드 없이 이 appender를 세울 때 쓴다. */
    ErrorAlertAppender(WebhookSender sender, Executor executor) {
        this.injectedSender = sender;
        this.injectedExecutor = executor;
    }

    @Override
    public void start() {
        if (!enabled) {
            addInfo("error alerting is disabled by configuration");
            return;
        }
        // 운영 봇 설정이 있으면 봇으로 보내고 [조사] 버튼을 단다. 없으면 웹훅으로 버튼 없이 — 봇이 준비되기 전에도 알림은 끊기지 않는다.
        viaBot = present(channelId) && present(botToken);
        if (!viaBot && !present(webhookUrl)) {
            addInfo("error alerting is off: no channel or webhook URL configured");
            return;
        }
        sender = injectedSender != null
                ? injectedSender
                : viaBot ? new BotChannelSender(apiBaseUrl, botToken, channelId) : new HttpWebhookSender(webhookUrl);
        executor = injectedExecutor != null ? injectedExecutor : startOwnExecutor();
        throttle =
                new AlertThrottle(Duration.ofSeconds(suppressionWindowSeconds), maxAlertsPerMinute, Clock.systemUTC());
        message = new DiscordAlertMessage(
                orElse(applicationName, "omnime"),
                orElse(environmentName, "unknown"),
                orElse(instanceId, hostName()),
                stackFrames,
                new ObjectMapper());
        super.start();
    }

    @Override
    public void stop() {
        if (!isStarted()) {
            return;
        }
        super.stop();
        if (ownedExecutor == null) {
            return;
        }
        ownedExecutor.shutdown();
        try {
            ownedExecutor.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (!event.getLevel().isGreaterOrEqual(Level.ERROR)) {
            return;
        }
        if (Boolean.TRUE.equals(DISPATCHING.get())) {
            return;
        }
        if (event.getLoggerName() != null && event.getLoggerName().startsWith(SELF_PACKAGE)) {
            return;
        }
        AlertThrottle.Verdict verdict = throttle.admit(fingerprintOf(event));
        if (!verdict.allowed()) {
            return;
        }
        String body;
        try {
            body = message.render(
                    event,
                    verdict.suppressed(),
                    viaBot ? java.util.Optional.of(investigateButton(event)) : java.util.Optional.empty());
        } catch (IOException | RuntimeException failure) {
            addWarn("could not render an error alert", failure);
            return;
        }
        executor.execute(() -> dispatch(body));
    }

    /**
     * 실패를 삼키되 흔적은 남긴다. {@code WARN}인 것이 핵심이다 — 여기서 {@code ERROR}를 부르면
     * 그 줄이 다시 이 appender로 돌아온다. 그래도 WARN 이상은 에러 파일에 남으므로, 알림이 오지 않는
     * 동안 무슨 일이 있었는지는 파일에서 읽을 수 있다.
     */
    private void dispatch(String body) {
        DISPATCHING.set(Boolean.TRUE);
        try {
            sender.send(body);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            log.warn("error alert delivery failed: {}", failure.toString());
        } finally {
            DISPATCHING.remove();
        }
    }

    /**
     * [조사] 버튼의 글자 {@code a:<지문 12자>:<초>:<요청 id>}. 조사는 이것만으로 범위를 정한다 — 이 appender는 Spring 밖이라 DB에
     * 남길 수 없다. 모양은 {@code ButtonIds.alert}와 같아야 한다(시험이 같은 글자로 고정).
     */
    static String investigateButton(ILoggingEvent event) {
        String requestId = event.getMDCPropertyMap().getOrDefault("requestId", "-");
        if (requestId == null || requestId.isBlank() || requestId.contains(":") || requestId.length() > 40) {
            requestId = "-";
        }
        return "a:" + shortFingerprint(fingerprintOf(event)) + ":" + (event.getTimeStamp() / 1000) + ":" + requestId;
    }

    private static String shortFingerprint(String fingerprint) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(fingerprint.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash).substring(0, 12);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static String fingerprintOf(ILoggingEvent event) {
        IThrowableProxy throwable = event.getThrowableProxy();
        String message = event.getFormattedMessage();
        String head =
                message == null ? "" : message.substring(0, Math.min(message.length(), FINGERPRINT_MESSAGE_LENGTH));
        return event.getLoggerName()
                + '|'
                + (throwable == null ? "" : throwable.getClassName())
                + '|'
                + IDENTIFIER.matcher(head).replaceAll("#");
    }

    private ThreadPoolExecutor startOwnExecutor() {
        ThreadPoolExecutor created = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                runnable -> {
                    Thread thread = new Thread(runnable, "error-alert");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.DiscardPolicy());
        ownedExecutor = created;
        return created;
    }

    /**
     * {@code ${VAR:기본값}}은 변수가 <i>없을 때만</i> 기본값을 쓴다. 환경변수를 값 없이 적어 두면
     * 빈 문자열이 그대로 들어오므로, 정규화를 설정 파일이 아니라 여기서 한다.
     */
    private static String orElse(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException unknown) {
            return "unknown-host";
        }
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setWebhookUrl(String webhookUrl) {
        this.webhookUrl = webhookUrl;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public void setBotToken(String botToken) {
        this.botToken = botToken;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        if (present(apiBaseUrl)) {
            this.apiBaseUrl = apiBaseUrl;
        }
    }

    public void setApplicationName(String applicationName) {
        this.applicationName = applicationName;
    }

    public void setEnvironmentName(String environmentName) {
        this.environmentName = environmentName;
    }

    public void setInstanceId(String instanceId) {
        this.instanceId = instanceId;
    }

    public void setSuppressionWindowSeconds(long suppressionWindowSeconds) {
        this.suppressionWindowSeconds = suppressionWindowSeconds;
    }

    public void setMaxAlertsPerMinute(int maxAlertsPerMinute) {
        this.maxAlertsPerMinute = maxAlertsPerMinute;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public void setStackFrames(int stackFrames) {
        this.stackFrames = stackFrames;
    }
}

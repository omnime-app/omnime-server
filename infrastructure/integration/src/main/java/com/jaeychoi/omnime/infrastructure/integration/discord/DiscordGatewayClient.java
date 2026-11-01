package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.context.SmartLifecycle;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.integration.message.InboundEventOutcome;
import com.jaeychoi.omnime.domain.integration.message.RawInboundEvent;
import com.jaeychoi.omnime.domain.integration.message.ReceiveIntegrationMessage;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Discord Gateway에 상시 접속해 메시지 프레임을 읽어 온다.
 *
 * <p><b>Discord에는 메시지를 주는 HTTP 웹훅이 없다.</b> 봇이 이 WebSocket에 붙어 있는 동안에만 메시지가
 * 들어온다. 그래서 다른 두 제공자와 달리 수신 어댑터 옆에 "연결을 유지하는 것"이 하나 더 필요하고,
 * 프레임을 받은 뒤는 {@link ReceiveIntegrationMessage}로 기존 경로를 그대로 탄다 — 연동 식별, 고른
 * 방인지 확인, 중복 제거, 저장의 보증이 세 제공자에게 같다.
 *
 * <h2>재전송이 없다</h2>
 *
 * {@link ReceiveIntegrationMessage}의 javadoc은 "동기로 끝까지 처리한다, 실패하면 제공자가
 * 재전송한다"에 기대고 있다. <b>Gateway에는 그 재전송이 없다.</b> 프레임 하나를 처리하다 예외가 나면
 * 그 메시지는 영영 사라진다. 그래서 여기서 두 가지를 한다.
 *
 * <ul>
 *   <li>프레임 처리의 예외가 <b>연결을 죽이지 않게</b> 한다. 메시지 하나의 실패로 접속이 끊기면 그
 *       사이에 온 다른 메시지까지 함께 잃는다 — 하나를 잃는 것과 그 뒤 전부를 잃는 것은 다른 크기다.
 *   <li>잃었다는 사실을 로그로 남긴다. 조용히 사라지면 "왜 메시지가 안 들어오지"에 답할 방법이 없다.
 * </ul>
 *
 * <h2>서버가 꺼져 있는 동안 온 메시지는 복구할 수 없다</h2>
 *
 * RESUME은 <b>끊긴 세션이 살아 있는 동안</b>에만 그 사이의 이벤트를 다시 준다. 프로세스가 내려가 있으면
 * 세션도 함께 만료되고, 다시 떠서 붙어도 Discord는 그동안의 메시지를 주지 않는다. 배포 중에 온 일정
 * 이야기는 그대로 없는 것이 된다. 지금은 받아들이고 있는 사실이고, 수신을 별도 워커로 분리하거나 놓친
 * 구간을 채널 히스토리로 메우는 일을 검토할 때 다시 봐야 한다({@code READ_MESSAGE_HISTORY} 권한은
 * 그때를 위해 이미 받아 두었다).
 *
 * <h2>기동을 막지 않는다</h2>
 *
 * 접속은 컨텍스트가 준비된 뒤 비동기로 시작하고, 실패하면 백오프를 두고 다시 시도한다. Discord에 붙지
 * 못하는 것이 서버가 뜨지 못하는 이유가 되면 안 된다 — 연동 하나가 나머지 전부를 인질로 잡는다.
 *
 * <p>봇 토큰이 없거나 제공자가 꺼져 있으면 <b>조용히 아무것도 하지 않는다.</b>
 *
 * <h2>스레드</h2>
 *
 * 셋으로 나뉜다. WebSocket 읽기는 {@link HttpClient}의 스레드가, 하트비트·재접속·전송은 우리 스케줄러
 * 하나가, 메시지 저장은 별도 단일 스레드가 한다. 저장을 읽기 스레드에서 하면 DB가 느린 동안 ACK도
 * 재접속 요구도 읽지 못해 멀쩡한 연결이 좀비로 판정되고, 하트비트 스레드에서 하면 같은 이유로
 * 하트비트가 늦는다.
 *
 * <p>저장이 한 스레드에서만 일어나므로 {@code parse}와 {@code materialize}가 같은 스레드에서 이어지는
 * 것도 여기서 보장된다({@link DiscordMessageBodies} 참고).
 */
@Slf4j
@RequiredArgsConstructor
final class DiscordGatewayClient implements SmartLifecycle {

    /** {@code GUILD_MESSAGES}(1 &lt;&lt; 9)와 {@code MESSAGE_CONTENT}(1 &lt;&lt; 15). */
    private static final int INTENTS = (1 << 9) | (1 << 15);

    /**
     * 이어 붙일 생각으로 끊을 때 쓰는 코드. 1000·1001로 끊으면 Discord가 세션을 지워 버려 RESUME이
     * 거절당한다. 3000~4999 사이면 세션이 남는다.
     */
    private static final int RESUMABLE_CLOSE_CODE = 4000;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(5);

    /**
     * 저장이 밀렸을 때 쌓아 둘 프레임 수. 넘치면 읽기 스레드가 직접 저장한다 — 그러면 읽기가 느려져
     * Discord 쪽으로 역압이 걸리고, 그것이 우리가 감당할 수 있는 속도로 돌아가는 신호가 된다. 무한 큐로
     * 두면 사용자 본문을 든 프레임이 메모리에 계속 쌓인다.
     */
    private static final int DISPATCH_QUEUE_CAPACITY = 256;

    private final IntegrationProperties properties;
    private final DiscordGatewayProperties gateway;
    private final ReceiveIntegrationMessage receiveIntegrationMessage;
    private final DiscordMessageBodies bodies;
    private final DiscordFrameOrigin origin;
    private final ObjectMapper objectMapper;
    private final DiscordGatewayStatus status;

    private final DiscordGatewaySession session = new DiscordGatewaySession();
    private final DiscordReconnectBackoff backoff =
            new DiscordReconnectBackoff(() -> ThreadLocalRandom.current().nextDouble());

    /** 이 세대의 소켓만 유효하다. 끊긴 소켓의 늦은 콜백이 새 연결을 건드리지 못하게 한다. */
    private final AtomicLong generation = new AtomicLong();

    private volatile boolean running;

    /** 사람이 설정을 고치기 전에는 다시 붙어도 같은 답인 상태. 재시도를 멈추되 정리는 {@link #stop}이 한다. */
    private volatile boolean abandoned;

    private volatile HttpClient httpClient;
    private volatile ScheduledExecutorService control;
    private volatile ExecutorService dispatch;
    private volatile ScheduledFuture<?> heartbeat;
    private volatile WebSocket socket;

    /** 지금 열려는 연결이 이어 붙이는 것인지. 스케줄러 스레드에서만 읽고 쓴다. */
    private boolean resumingNow;

    /** 전송을 한 줄로 세우는 사슬. 스케줄러 스레드에서만 읽고 쓴다. */
    private CompletableFuture<?> sends = CompletableFuture.completedFuture(null);

    @Override
    public void start() {
        if (running) {
            return;
        }
        if (!gateway.isEnabled()) {
            log.info("discord gateway is switched off (integration.discord.gateway.enabled=false)");
            return;
        }
        if (botToken().isEmpty()) {
            // 자격 증명이 없는 환경에서 조용히 비활성인 것이 맞다. 개발·테스트 서버는 이 값들 없이도 떠야 한다.
            log.info("discord gateway stays idle: integration.oauth.discord is disabled or has no bot-token");
            return;
        }

        running = true;
        abandoned = false;
        httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        control = Executors.newSingleThreadScheduledExecutor(daemon("discord-gateway"));
        dispatch = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(DISPATCH_QUEUE_CAPACITY),
                daemon("discord-dispatch"),
                new ThreadPoolExecutor.CallerRunsPolicy());

        // 기동을 막지 않는다. 접속은 컨텍스트가 뜬 뒤 우리 스레드에서 시작한다.
        onControlThread(() -> connect(false));
    }

    @Override
    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        cancelHeartbeat();
        closeSocket(WebSocket.NORMAL_CLOSURE);
        shutdown(control);
        shutdown(dispatch);
        httpClient = null;
        status.stopped();
        log.info("discord gateway stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    // --- 접속 -------------------------------------------------------------------------------

    /** 스케줄러 스레드에서만 부른다. */
    private void connect(boolean resume) {
        if (!running || abandoned) {
            return;
        }
        Optional<String> token = botToken();
        if (token.isEmpty()) {
            log.warn("discord gateway has no bot-token any more; not connecting");
            return;
        }

        resumingNow = resume && session.canResume();
        URI url = resumingNow ? gateway.resumingAt(session.resumeGatewayUrl().orElse(null)) : gateway.url();
        long attempt = generation.incrementAndGet();
        status.connecting();
        log.info("discord gateway connecting (resume={})", resumingNow);

        httpClient
                .newWebSocketBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .buildAsync(url, new Frames(attempt))
                .whenComplete((connected, failure) -> {
                    if (attempt != generation.get() || !running) {
                        if (connected != null) {
                            connected.abort();
                        }
                        return;
                    }
                    if (failure != null) {
                        // 원인만 남긴다. 스택은 접속 실패마다 반복되어 로그를 덮는다.
                        log.warn("discord gateway could not connect: {}", failure.toString());
                        onControlThread(() -> scheduleReconnect(true));
                        return;
                    }
                    socket = connected;
                });
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void reconnect(boolean resume) {
        if (!running || abandoned) {
            return;
        }
        cancelHeartbeat();
        closeSocket(resume ? RESUMABLE_CLOSE_CODE : WebSocket.NORMAL_CLOSURE);
        if (resume) {
            session.disconnected();
        } else {
            session.invalidate();
        }
        scheduleReconnect(resume);
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void scheduleReconnect(boolean resume) {
        if (!running || abandoned) {
            return;
        }
        Duration delay = backoff.next();
        status.reconnecting();
        log.info("discord gateway reconnecting in {} ms (resume={})", delay.toMillis(), resume && session.canResume());
        ScheduledExecutorService scheduler = control;
        if (scheduler == null) {
            return;
        }
        try {
            scheduler.schedule(() -> connect(resume), delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            // 종료 중이다. 다시 붙을 이유가 없다.
            log.debug("discord gateway is shutting down; skipping the reconnect");
        }
    }

    private void closeSocket(int statusCode) {
        generation.incrementAndGet();
        WebSocket current = socket;
        socket = null;
        session.disconnected();
        if (current == null) {
            return;
        }
        current.sendClose(statusCode, "")
                .orTimeout(CLOSE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .whenComplete((closed, failure) -> current.abort());
    }

    // --- 프레임 -----------------------------------------------------------------------------

    private void onFrame(long attempt, String text) {
        if (attempt != generation.get()) {
            return;
        }
        DiscordGatewayFrame frame;
        try {
            frame = objectMapper.readValue(text, DiscordGatewayFrame.class);
        } catch (JsonProcessingException e) {
            // 본문은 남기지 않는다. 읽지 못한 프레임 하나 때문에 연결을 끊지도 않는다.
            log.warn("discord gateway sent a frame we could not read as JSON");
            return;
        }
        if (frame.op() == null) {
            return;
        }
        if (frame.sequence() != null) {
            session.recordSequence(frame.sequence());
        }

        if (frame.isDispatch()) {
            onDispatch(frame, text);
            return;
        }
        // 제어 프레임은 하트비트·재접속을 건드리므로 그 일을 하는 스레드에서 처리한다.
        onControlThread(() -> onControl(attempt, frame));
    }

    private void onDispatch(DiscordGatewayFrame frame, String text) {
        if (frame.name() == null) {
            return;
        }
        switch (frame.name()) {
            case DiscordGatewayFrame.READY -> {
                session.ready(frame.text("session_id"), frame.text("resume_gateway_url"));
                backoff.reset();
                status.ready();
                log.info("discord gateway session is ready");
            }
            case DiscordGatewayFrame.RESUMED -> {
                backoff.reset();
                status.resumed();
                log.info("discord gateway resumed the previous session");
            }
            case DiscordGatewayFrame.MESSAGE_CREATE -> onDispatchThread(() -> deliver(text));
            default -> {
                // 구독한 intent가 주는 다른 이벤트들. 저장할 메시지가 없다.
            }
        }
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void onControl(long attempt, DiscordGatewayFrame frame) {
        if (attempt != generation.get() || !running) {
            return;
        }
        switch (frame.op()) {
            case DiscordGatewayFrame.HELLO -> onHello(frame);
            case DiscordGatewayFrame.HEARTBEAT -> {
                // 주기와 무관하게 지금 하나 보내라는 요구다.
                session.heartbeatSent();
                send(heartbeatPayload());
            }
            case DiscordGatewayFrame.HEARTBEAT_ACK -> {
                session.heartbeatAcknowledged();
                status.acknowledged();
            }
            case DiscordGatewayFrame.RECONNECT -> {
                log.info("discord gateway asked us to reconnect");
                reconnect(true);
            }
            case DiscordGatewayFrame.INVALID_SESSION -> {
                boolean resumable = frame.resumable();
                log.info("discord gateway invalidated our session (resumable={})", resumable);
                reconnect(resumable);
            }
            default -> {
                // 우리가 보내기만 하는 opcode들. 받을 일이 없다.
            }
        }
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void onHello(DiscordGatewayFrame frame) {
        long interval = frame.heartbeatIntervalMillis();
        if (interval <= 0) {
            log.warn("discord gateway HELLO carried no heartbeat interval");
            reconnect(true);
            return;
        }
        Optional<String> token = botToken();
        if (token.isEmpty()) {
            log.warn("discord gateway has no bot-token any more; closing the socket");
            reconnect(false);
            return;
        }
        startHeartbeat(interval);
        send(resumingNow && session.canResume() ? resumePayload(token.get()) : identifyPayload(token.get()));
    }

    // --- 하트비트 ---------------------------------------------------------------------------

    private void startHeartbeat(long intervalMillis) {
        cancelHeartbeat();
        session.disconnected();
        ScheduledExecutorService scheduler = control;
        if (scheduler == null) {
            return;
        }
        // 문서가 요구하는 지터. 모든 봇이 같은 순간에 하트비트를 보내면 Discord 쪽이 그 순간마다 몰린다.
        long first = (long) (intervalMillis * ThreadLocalRandom.current().nextDouble());
        try {
            heartbeat = scheduler.scheduleAtFixedRate(this::beat, first, intervalMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            log.debug("discord gateway is shutting down; not starting the heartbeat");
        }
    }

    private void cancelHeartbeat() {
        ScheduledFuture<?> current = heartbeat;
        heartbeat = null;
        if (current != null) {
            current.cancel(false);
        }
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void beat() {
        if (!running || abandoned) {
            return;
        }
        if (session.isZombie()) {
            // TCP는 열려 있는데 그 위로 아무것도 오지 않는 상태다. 그냥 두면 연결은 멀쩡해 보이면서
            // 메시지만 들어오지 않는다.
            log.warn("discord gateway did not acknowledge our heartbeat; reconnecting");
            reconnect(true);
            return;
        }
        session.heartbeatSent();
        send(heartbeatPayload());
    }

    // --- 저장 -------------------------------------------------------------------------------

    /** 저장 스레드에서만 부른다. */
    private void deliver(String frame) {
        try {
            // 우리 연결에서 읽은 프레임이라는 표시를 함께 싣는다. 어댑터의 verify가 그것만 통과시킨다 —
            // 같은 경로가 인증 없이 HTTP로도 열려 있어서, 표시가 없으면 아무나 메시지를 넣을 수 있다.
            RawInboundEvent event = new RawInboundEvent(
                    DiscordInboundEventGateway.PROVIDER_KEY, frame.getBytes(StandardCharsets.UTF_8), origin.headers());
            InboundEventOutcome outcome = receiveIntegrationMessage.receive(event);
            log.info(
                    "discord events in: queued={} duplicates={} ignored={}",
                    outcome.queued(),
                    outcome.duplicates(),
                    outcome.ignored());
        } catch (RuntimeException e) {
            // 한 메시지의 실패가 연결을 끊으면 그 뒤에 오는 메시지까지 함께 잃는다. Gateway에는 재전송이
            // 없으므로 이 메시지는 여기서 끝이고, 그 사실만 남긴다.
            log.warn("discord gateway gave up on one message; the gateway will not send it again", e);
        } finally {
            bodies.discard();
        }
    }

    // --- 보내기 -----------------------------------------------------------------------------

    /**
     * 스케줄러 스레드에서만 부른다. {@link WebSocket}은 앞선 전송이 끝나기 전에 다음 전송을 시작하는 것을
     * 허용하지 않으므로 future를 이어 붙여 한 줄로 세운다.
     */
    private void send(String payload) {
        WebSocket current = socket;
        if (current == null) {
            return;
        }
        sends = sends.thenCompose(ignored -> current.sendText(payload, true)).handle((sent, failure) -> {
            if (failure != null) {
                // 페이로드는 남기지 않는다. IDENTIFY와 RESUME에 봇 토큰이 실려 있다.
                log.warn("discord gateway could not send a frame: {}", failure.toString());
            }
            return null;
        });
    }

    private String heartbeatPayload() {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("op", DiscordGatewayFrame.HEARTBEAT);
        // 아직 아무 이벤트도 받지 않았으면 null이다. 지어낸 순번을 보내면 Discord가 세션을 무효로 만든다.
        frame.put("d", session.sequence().orElse(null));
        return write(frame);
    }

    private String identifyPayload(String botToken) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", botToken);
        data.put("intents", INTENTS);
        data.put("properties", Map.of("os", "linux", "browser", "omnime", "device", "omnime"));
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("op", DiscordGatewayFrame.IDENTIFY);
        frame.put("d", data);
        return write(frame);
    }

    private String resumePayload(String botToken) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", botToken);
        data.put("session_id", session.sessionId().orElse(null));
        data.put("seq", session.sequence().orElse(null));
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("op", DiscordGatewayFrame.RESUME);
        frame.put("d", data);
        return write(frame);
    }

    private String write(Map<String, Object> frame) {
        try {
            return objectMapper.writeValueAsString(frame);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("discord gateway frame could not be written as JSON", e);
        }
    }

    // --- 설정 -------------------------------------------------------------------------------

    private Optional<String> botToken() {
        Map<String, IntegrationProperties.Provider> oauth = properties.oauth();
        IntegrationProperties.Provider provider =
                oauth == null ? null : oauth.get(DiscordInboundEventGateway.PROVIDER_KEY);
        if (provider == null || !provider.enabled()) {
            return Optional.empty();
        }
        String token = provider.botToken();
        return token == null || token.isBlank() ? Optional.empty() : Optional.of(token);
    }

    // --- 스레드 -----------------------------------------------------------------------------

    private void onControlThread(Runnable work) {
        submit(control, work);
    }

    private void onDispatchThread(Runnable work) {
        submit(dispatch, work);
    }

    private void submit(ExecutorService executor, Runnable work) {
        if (executor == null || !running) {
            return;
        }
        try {
            executor.execute(work);
        } catch (RejectedExecutionException e) {
            log.debug("discord gateway is shutting down; dropping queued work");
        }
    }

    private static ThreadFactory daemon(String name) {
        return runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    private static void shutdown(ExecutorService executor) {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // --- WebSocket 리스너 -------------------------------------------------------------------

    /**
     * 소켓 하나의 수신부. 텍스트 프레임이 조각나 올 수 있어 마지막 조각까지 모은 뒤에야 한 프레임이 된다.
     *
     * <p>세대를 들고 있는 이유는 끊긴 소켓의 콜백이 늦게 도착할 수 있어서다. 그것을 새 연결의 것으로
     * 읽으면 방금 연 세션을 남의 close 코드로 다시 끊게 된다.
     */
    private final class Frames implements WebSocket.Listener {

        private final long attempt;
        private final StringBuilder partial = new StringBuilder();

        private Frames(long attempt) {
            this.attempt = attempt;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            log.info("discord gateway socket opened");
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                String text = partial.toString();
                partial.setLength(0);
                onFrame(attempt, text);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            onControlThread(() -> afterClose(attempt, statusCode));
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (attempt != generation.get()) {
                return;
            }
            log.warn("discord gateway socket failed: {}", error.toString());
            onControlThread(() -> {
                if (attempt != generation.get() || !running) {
                    return;
                }
                reconnect(true);
            });
        }
    }

    /** 스케줄러 스레드에서만 부른다. */
    private void afterClose(long attempt, int statusCode) {
        if (attempt != generation.get() || !running) {
            return;
        }
        String named =
                DiscordCloseCode.of(statusCode).map(DiscordCloseCode::name).orElse("UNDOCUMENTED");
        cancelHeartbeat();
        socket = null;

        if (!DiscordCloseCode.reconnectsAfter(statusCode)) {
            abandoned = true;
            status.abandoned();
            log.error(
                    "discord gateway closed with {} ({}); reconnecting cannot fix this. Check the bot token,"
                            + " and for DISALLOWED_INTENTS turn on the MESSAGE CONTENT intent in the Discord app"
                            + " console. No discord message will arrive until the server is restarted.",
                    statusCode,
                    named);
            return;
        }
        log.warn("discord gateway closed with {} ({})", statusCode, named);
        boolean resume = DiscordCloseCode.resumesAfter(statusCode);
        if (resume) {
            session.disconnected();
        } else {
            session.invalidate();
        }
        scheduleReconnect(resume);
    }
}

package com.jaeychoi.omnime.app.api.controller;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.jaeychoi.omnime.app.api.worker.run.ResidentLoops;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;

import lombok.extern.slf4j.Slf4j;

/**
 * 열려 있는 SSE 스트림을 사용자별로 들고 있다가 도착한 사건을 그 사용자에게만 흘려보낸다.
 *
 * <p><b>잡별이 아니라 사용자 단위다.</b> 잡별로 열면 메신저에서 온 해석은 앱이 잡 id를 모르므로
 * 영원히 받지 못한다.
 *
 * <p>한 사용자가 기기 여러 대로 붙을 수 있으므로 스트림을 하나로 제한하지 않는다. 사건은 붙어 있는
 * 전부에게 간다.
 *
 * <p>주기적으로 주석 한 줄을 보낸다. 중간의 프록시가 idle 커넥션을 끊는 것을 막고, 동시에 <b>버퍼링
 * 여부를 눈으로 확인하는 수단</b>이기도 하다 — 버퍼링하는 프록시 뒤에서는 이 한 줄이 제때 나오지
 * 않는다.
 */
@Slf4j
@Component
public class UserEventStreams {

    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    /** 워커 표의 상주 워커 이름. 하트비트 스레드가 돌 때마다 메모리 한 칸을 고치고, 표에는 30초마다 한 번 쓴다. */
    static final String LOOP_NAME = "UserEventStreams.heartbeat";

    private final Map<UUID, Set<SseEmitter>> streams = new ConcurrentHashMap<>();
    private final ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor(
            runnable -> Thread.ofPlatform().name("sse-heartbeat").daemon(true).unstarted(runnable));

    private final InterpretationEventSubscriber subscriber;
    private final Duration streamTimeout;

    UserEventStreams(
            InterpretationEventSubscriber subscriber, @Value("${interpretation.events.stream-ttl}") Duration ttl) {
        this.subscriber = subscriber;
        this.streamTimeout = ttl;
    }

    @PostConstruct
    void start() {
        subscriber.subscribe(this::deliver);
        ResidentLoops.started(LOOP_NAME);
        heartbeats.scheduleAtFixedRate(
                this::beat, HEARTBEAT_INTERVAL.toMillis(), HEARTBEAT_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        heartbeats.shutdownNow();
        streams.values().forEach(perUser -> perUser.forEach(SseEmitter::complete));
        streams.clear();
    }

    /** 스트림 하나를 연다. 만료되면 클라이언트가 다시 연결한다 — 그 사이의 결과는 폴링이 메운다. */
    public SseEmitter open(UUID userId) {
        SseEmitter emitter = new SseEmitter(streamTimeout.toMillis());
        streams.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(emitter);
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> remove(userId, emitter));
        emitter.onError(error -> remove(userId, emitter));

        // 첫 바이트를 곧바로 내보내 응답 헤더가 흘러나가게 한다. 이것이 없으면 클라이언트는 첫 사건이
        // 생길 때까지 연결이 열렸는지조차 알 수 없다.
        send(userId, emitter, SseEmitter.event().comment("stream open"));
        return emitter;
    }

    private void deliver(InterpretationEvent event) {
        Set<SseEmitter> perUser = streams.get(event.userId());
        if (perUser == null) {
            return;
        }
        SseEmitter.SseEventBuilder message =
                SseEmitter.event().name(event.type().wireName()).data(payload(event));
        perUser.forEach(emitter -> send(event.userId(), emitter, message));
    }

    /** 본문은 싣지 않는다. 받은 쪽이 자기 권한으로 다시 조회한다. */
    private static Map<String, String> payload(InterpretationEvent event) {
        Map<String, String> data = new java.util.LinkedHashMap<>();
        data.put("type", event.type().wireName());
        if (event.jobId() != null) {
            data.put("jobId", event.jobId().toString());
        }
        if (event.interpretationId() != null) {
            data.put("interpretationId", event.interpretationId().toString());
        }
        if (event.label() != null) {
            data.put("label", event.label());
        }
        return data;
    }

    private void beat() {
        ResidentLoops.beat(LOOP_NAME);
        streams.forEach((userId, perUser) -> perUser.forEach(
                emitter -> send(userId, emitter, SseEmitter.event().comment("heartbeat"))));
    }

    /**
     * 보내기 실패는 그 스트림 하나가 이미 끊겼다는 뜻이다. 예외를 올리면 하트비트 스레드가 죽어 남은
     * 스트림 전부가 함께 조용해진다.
     */
    private void send(UUID userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException closed) {
            remove(userId, emitter);
            emitter.completeWithError(closed);
        }
    }

    private void remove(UUID userId, SseEmitter emitter) {
        streams.computeIfPresent(userId, (key, perUser) -> {
            perUser.remove(emitter);
            return perUser.isEmpty() ? null : perUser;
        });
    }
}

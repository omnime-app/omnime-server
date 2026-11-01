package com.jaeychoi.omnime.app.api.worker.run;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.jaeychoi.omnime.domain.admin.worker.ResidentBeat;

/**
 * 상주 워커(계속 도는 루프)의 하트비트. 루프는 돌 때마다 {@link #beat}로 <b>메모리 한 칸만</b> 고치고, 표에 쓰는 일은
 * {@link ResidentHeartbeatWriter}가 30초마다 한 번 한다 — 루프 한 바퀴마다 DB에 쓰지 않는다.
 *
 * <p>워커 생성자에 들이지 않고 프로세스에 하나인 자리로 둔다. 루프 워커의 생성자와 그 시험을 건드리지 않으려는 것이고, 시험이 워커를 직접 만들어 돌려도
 * 여기 한 칸을 고칠 뿐이라 해가 없다.
 */
public final class ResidentLoops {

    private static final Map<String, Loop> LOOPS = new ConcurrentHashMap<>();

    private ResidentLoops() {}

    /** 루프를 올렸다. 처음 올린 시각만 남는다(다시 올린 것은 {@link #restarted}). */
    public static void started(String name) {
        LOOPS.computeIfAbsent(name, key -> new Loop(Instant.now())).beat();
    }

    /** 루프가 한 바퀴 돌았다. 쓰는 것은 시각 한 칸뿐이다. */
    public static void beat(String name) {
        Loop loop = LOOPS.get(name);
        if (loop != null) {
            loop.beat();
        }
    }

    /** 루프가 죽어 다시 올렸다. */
    public static void restarted(String name) {
        LOOPS.computeIfAbsent(name, key -> new Loop(Instant.now())).restarts.incrementAndGet();
    }

    static List<String> names() {
        return List.copyOf(LOOPS.keySet());
    }

    static List<ResidentBeat> snapshot() {
        return LOOPS.entrySet().stream()
                .map(entry -> ResidentBeat.loop(
                        entry.getKey(),
                        entry.getValue().startedAt,
                        entry.getValue().heartbeatAt,
                        entry.getValue().restarts.get()))
                .toList();
    }

    private static final class Loop {

        private final Instant startedAt;
        private final AtomicInteger restarts = new AtomicInteger();
        private volatile Instant heartbeatAt;

        private Loop(Instant startedAt) {
            this.startedAt = startedAt;
        }

        private void beat() {
            heartbeatAt = Instant.now();
        }
    }
}

package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;

import com.jaeychoi.omnime.domain.admin.snapshot.OpsProcessReadings;
import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * 상태판의 프로세스 지표(관리 콘솔 개편 Q2 ①)를 이 프로세스의 Micrometer 레지스트리에서 읽는다. 바깥 호출이 없고, 이미 등록된 측정기의 값을 꺼내기만
 * 한다. 측정기가 없으면 그 칸은 null이다 — 지어낸 0을 넣지 않는다.
 *
 * <p>GC 멈춤 합은 지난 수집 때의 누적값과의 차이다. 그래서 상태를 하나 든다(인스턴스마다). 잠금을 놓쳐 몇 회차 걸렀다면 그 사이 전부의 합이다.
 */
final class MicrometerOpsProcessReadings implements OpsProcessReadings {

    private final MeterRegistry registry;

    private Double lastGcTotalMillis;

    MicrometerOpsProcessReadings(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public synchronized OpsSnapshot.ProcessReadings read() {
        Collection<Timer> pauses = registry.find("jvm.gc.pause").timers();
        Long gcMax = null;
        Long gcTotal = null;
        if (!pauses.isEmpty()) {
            gcMax = Math.round(pauses.stream()
                    .mapToDouble(timer -> timer.max(TimeUnit.MILLISECONDS))
                    .max()
                    .orElse(0));
            double total = pauses.stream()
                    .mapToDouble(timer -> timer.totalTime(TimeUnit.MILLISECONDS))
                    .sum();
            if (lastGcTotalMillis != null) {
                gcTotal = Math.round(Math.max(0, total - lastGcTotalMillis));
            }
            lastGcTotalMillis = total;
        }
        return new OpsSnapshot.ProcessReadings(
                sum("jvm.memory.used", "heap"),
                sum("jvm.memory.max", "heap"),
                gcMax,
                gcTotal,
                single("process.cpu.usage"),
                asLong(single("jvm.threads.live")),
                sum("hikaricp.connections.active", null),
                sum("hikaricp.connections.idle", null),
                sum("hikaricp.connections.pending", null));
    }

    /** 이름이 같은 측정기(영역·풀마다 하나)의 합. 음수(상한 없음 -1)·NaN은 뺀다. */
    private Long sum(String name, String area) {
        var search = registry.find(name);
        if (area != null) {
            search = search.tag("area", area);
        }
        Collection<Gauge> gauges = search.gauges();
        if (gauges.isEmpty()) {
            return null;
        }
        return Math.round(gauges.stream().mapToDouble(valid(Gauge::value)).sum());
    }

    private Double single(String name) {
        Gauge gauge = registry.find(name).gauge();
        if (gauge == null) {
            return null;
        }
        double value = gauge.value();
        return Double.isNaN(value) || value < 0 ? null : value;
    }

    private static ToDoubleFunction<Gauge> valid(ToDoubleFunction<Gauge> read) {
        return gauge -> {
            double value = read.applyAsDouble(gauge);
            return Double.isNaN(value) || value < 0 ? 0 : value;
        };
    }

    private static Long asLong(Double value) {
        return value == null ? null : Math.round(value);
    }
}

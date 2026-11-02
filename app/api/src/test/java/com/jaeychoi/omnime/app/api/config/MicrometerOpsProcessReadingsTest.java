package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.snapshot.OpsSnapshot;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class MicrometerOpsProcessReadingsTest {

    @Test
    void reportsAbsentMetersAsNullInsteadOfZero() {
        OpsSnapshot.ProcessReadings readings = new MicrometerOpsProcessReadings(new SimpleMeterRegistry()).read();

        assertThat(readings.heapUsedBytes()).isNull();
        assertThat(readings.gcPauseMaxMillis()).isNull();
        assertThat(readings.processCpuUsage()).isNull();
        assertThat(readings.dbConnectionsActive()).isNull();
    }

    @Test
    void sumsHeapAreasAndPoolsAndReportsGcPauseSinceTheLastRead() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        Gauge.builder("jvm.memory.used", () -> 100.0)
                .tags(Tags.of("area", "heap", "id", "eden"))
                .register(registry);
        Gauge.builder("jvm.memory.used", () -> 50.0)
                .tags(Tags.of("area", "heap", "id", "old"))
                .register(registry);
        Gauge.builder("jvm.memory.used", () -> 999.0)
                .tags(Tags.of("area", "nonheap", "id", "meta"))
                .register(registry);
        Gauge.builder("jvm.memory.max", () -> -1.0)
                .tags(Tags.of("area", "heap", "id", "eden"))
                .register(registry);
        Gauge.builder("jvm.memory.max", () -> 400.0)
                .tags(Tags.of("area", "heap", "id", "old"))
                .register(registry);
        Gauge.builder("hikaricp.connections.active", () -> 3.0).tag("pool", "a").register(registry);
        Gauge.builder("process.cpu.usage", () -> 0.42).register(registry);
        Timer pause = Timer.builder("jvm.gc.pause").register(registry);
        pause.record(Duration.ofMillis(30));
        MicrometerOpsProcessReadings readings = new MicrometerOpsProcessReadings(registry);

        OpsSnapshot.ProcessReadings first = readings.read();
        pause.record(Duration.ofMillis(20));
        OpsSnapshot.ProcessReadings second = readings.read();

        assertThat(first.heapUsedBytes()).isEqualTo(150L);
        assertThat(first.heapMaxBytes()).isEqualTo(400L);
        assertThat(first.dbConnectionsActive()).isEqualTo(3L);
        assertThat(first.processCpuUsage()).isEqualTo(0.42);
        assertThat(first.gcPauseMaxMillis()).isEqualTo(30L);
        assertThat(first.gcPauseTotalMillis()).as("첫 수집에는 비교할 앞 값이 없다").isNull();
        assertThat(second.gcPauseTotalMillis()).isEqualTo(20L);
    }
}

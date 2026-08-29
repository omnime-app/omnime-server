package com.jaeychoi.omnime.support.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class UuidV7Test {

    @Test
    void carriesVersionSevenAndRfcVariant() {
        UUID id = UuidV7.generate();

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2); // RFC 4122/9562
    }

    @Test
    void embedsTheGenerationTimestamp() {
        Instant at = Instant.parse("2026-08-29T00:00:00Z");

        assertThat(UuidV7.timestampOf(new UuidV7().next(at))).isEqualTo(at);
    }

    @Test
    void sortsByGenerationTime() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            ids.add(UuidV7.generate());
        }

        List<UUID> sorted = ids.stream().sorted(UuidV7::compare).toList();

        assertThat(sorted).as("생성 순서와 정렬 순서가 같아야 한다").isEqualTo(ids);
    }

    @Test
    void staysMonotonicWithinTheSameMillisecond() {
        Instant frozen = Instant.parse("2026-08-29T00:00:00Z");
        UuidV7 generator = new UuidV7();

        List<UUID> ids =
                IntStream.range(0, 200).mapToObj(i -> generator.next(frozen)).toList();

        assertThat(ids.stream().sorted(UuidV7::compare).toList())
                .as("같은 밀리초 안에서도 순서가 유지되어야 한다")
                .isEqualTo(ids);
        assertThat(ids).doesNotHaveDuplicates();
    }

    @Test
    void doesNotGoBackwardsWhenTheClockDoes() {
        UuidV7 generator = new UuidV7();
        UUID beforeSkew = generator.next(Instant.parse("2026-08-29T00:00:10Z"));

        UUID afterClockSkew = generator.next(Instant.parse("2026-08-29T00:00:00Z"));
        UUID next = generator.next(Instant.parse("2026-08-29T00:00:00Z"));

        assertThat(UuidV7.compare(beforeSkew, afterClockSkew))
                .as("시계가 뒤로 가도 이전 값보다 앞서지 않아야 한다")
                .isNegative();

        assertThat(UuidV7.compare(afterClockSkew, next)).isNegative();
    }

    @Test
    void generatesUniqueIdsUnderConcurrency() throws Exception {
        int threads = 16;
        int perThread = 500;
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Callable<List<UUID>>> tasks = IntStream.range(0, threads)
                    .<Callable<List<UUID>>>mapToObj(i -> () -> IntStream.range(0, perThread)
                            .mapToObj(j -> UuidV7.generate())
                            .toList())
                    .toList();

            List<UUID> all = new ArrayList<>();
            for (var future : pool.invokeAll(tasks)) {
                all.addAll(future.get());
            }

            assertThat(all).hasSize(threads * perThread).doesNotHaveDuplicates();
        }
    }

    @Test
    void rejectsTimestampExtractionFromOtherVersions() {
        assertThatThrownBy(() -> UuidV7.timestampOf(UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
    }
}

package com.jaeychoi.omnime.infrastructure.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jaeychoi.omnime.domain.support.investigate.LogArchive;

/** 그 사용자의 줄만, 시간 창 안에서만, 돌려 둔 파일까지, 상한까지. */
class FileLogArchiveTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final UUID ME = UUID.fromString("0199a1c2-0000-7000-8000-000000000001");
    private static final UUID OTHER = UUID.fromString("0199a1c2-0000-7000-8000-000000000002");

    @TempDir
    Path dir;

    @Test
    void readsOnlyThatUsersLinesInTheWindowWithTheirStackTail() throws IOException {
        Files.writeString(
                dir.resolve("omnime.log"),
                String.join(
                        "\n",
                        line("2026-10-28 09:14:00.000", "ERROR", "r1", ME, "calendar token refresh failed"),
                        "com.example.TokenException: invalid_grant",
                        "\tat com.example.Refresher.refresh(Refresher.java:88)",
                        line("2026-10-28 09:15:00.000", "INFO", "r2", OTHER, "someone else"),
                        line("2026-10-28 11:00:00.000", "INFO", "r3", ME, "outside the window")),
                StandardCharsets.UTF_8);
        gz(dir.resolve("omnime.2026-10-27.0.log.gz"), line("2026-10-27 22:00:00.000", "WARN", "r0", ME, "sync slow"));
        gz(dir.resolve("omnime.2026-10-20.0.log.gz"), line("2026-10-20 22:00:00.000", "WARN", "rx", ME, "a week ago"));
        FileLogArchive archive = new FileLogArchive(dir, "omnime", ZONE);

        List<LogArchive.LogLine> lines =
                archive.read(ME, Instant.parse("2026-10-27T12:00:00Z"), Instant.parse("2026-10-28T01:00:00Z"), 50);

        assertThat(lines).extracting(LogArchive.LogLine::requestId).containsExactly("r0", "r1");
        assertThat(lines.get(1).text())
                .contains("calendar token refresh failed")
                .contains("invalid_grant")
                .contains("Refresher.java:88");
        assertThat(lines).noneMatch(line -> line.text().contains("someone else"));
    }

    @Test
    void readsAroundAnAlertByRequestOrByWarningsWhenThereIsNoRequest() throws IOException {
        Files.writeString(
                dir.resolve("omnime.log"),
                String.join(
                        "\n",
                        line("2026-10-28 09:14:00.000", "INFO", "r1", ME, "start"),
                        line("2026-10-28 09:14:01.000", "ERROR", "r1", ME, "boom"),
                        line("2026-10-28 09:14:02.000", "ERROR", "r2", OTHER, "other boom"),
                        line("2026-10-28 09:14:03.000", "INFO", "-", OTHER, "quiet")),
                StandardCharsets.UTF_8);
        FileLogArchive archive = new FileLogArchive(dir, "omnime", ZONE);
        Instant from = Instant.parse("2026-10-28T00:00:00Z");
        Instant to = Instant.parse("2026-10-28T01:00:00Z");

        assertThat(archive.readAround(java.util.Optional.of("r1"), from, to, 10))
                .extracting(LogArchive.LogLine::text)
                .containsExactly("start", "boom");
        assertThat(archive.readAround(java.util.Optional.empty(), from, to, 10))
                .extracting(LogArchive.LogLine::text)
                .containsExactly("boom", "other boom");
    }

    @Test
    void stopsAtTheLineLimitAndIsEmptyWithoutFiles() throws IOException {
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            many.append(line("2026-10-28 09:%02d:00.000".formatted(i), "INFO", "r" + i, ME, "line " + i))
                    .append("\n");
        }
        Files.writeString(dir.resolve("omnime.log"), many.toString(), StandardCharsets.UTF_8);
        FileLogArchive archive = new FileLogArchive(dir, "omnime", ZONE);

        assertThat(archive.read(ME, Instant.parse("2026-10-27T00:00:00Z"), Instant.parse("2026-10-29T00:00:00Z"), 5))
                .hasSize(5);
        assertThat(new FileLogArchive(dir.resolve("none"), "omnime", ZONE)
                        .read(ME, Instant.parse("2026-10-27T00:00:00Z"), Instant.parse("2026-10-29T00:00:00Z"), 5))
                .isEmpty();
    }

    private static String line(String at, String level, String requestId, UUID user, String message) {
        return at + " " + level + " [" + requestId + "] [" + user + "] [worker-1] c.j.o.SomeLogger : " + message;
    }

    private static void gz(Path file, String content) throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}

package com.jaeychoi.omnime.infrastructure.ops;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import com.jaeychoi.omnime.domain.support.investigate.LogArchive;

import lombok.extern.slf4j.Slf4j;

/**
 * 이 서버의 로그 파일에서 한 사용자의 줄을 읽는다. 파일 모양은 logback-spring.xml의 {@code OMNIME_FILE_PATTERN}이다 —
 * {@code 시각 레벨 [요청 id] [사용자 id] [스레드] 로거 : 메시지}. 사용자 칸이 정확히 그 사람인 줄과, 그 줄 뒤의 스택 몇 줄만 가져온다.
 *
 * <p>지금은 한 대라 파일로 된다. 여러 대가 되면 기록을 모으는 곳이 따로 필요하다. 파일을 남기지 않는 실행(로컬)에서는 늘 빈 결과다.
 */
@Slf4j
final class FileLogArchive implements LogArchive {

    private static final Pattern LINE = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+(\\w+)\\s+\\[([^\\]]*)\\]\\s+\\[([^\\]]*)\\]\\s+\\[[^\\]]*\\]\\s+\\S+\\s+:\\s?(.*)$");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final int CONTINUATION_LINES = 5;
    private static final int MAX_TEXT = 600;

    private final Path dir;
    private final String application;
    private final ZoneId zone;

    FileLogArchive(Path dir, String application, ZoneId zone) {
        this.dir = dir;
        this.application = application;
        this.zone = zone;
    }

    @Override
    public List<LogLine> read(UUID userId, Instant from, Instant to, int maxLines) {
        String user = userId.toString();
        List<LogLine> found = new ArrayList<>();
        for (Path file : filesFor(from, to)) {
            if (found.size() >= maxLines) {
                break;
            }
            readFile(file, matcher -> user.equals(matcher.group(4)), from, to, maxLines, found);
        }
        found.sort((a, b) -> a.at().compareTo(b.at()));
        return found.size() <= maxLines ? found : found.subList(0, maxLines);
    }

    @Override
    public List<LogLine> readAround(java.util.Optional<String> requestId, Instant from, Instant to, int maxLines) {
        List<LogLine> found = new ArrayList<>();
        for (Path file : filesFor(from, to)) {
            if (found.size() >= maxLines) {
                break;
            }
            readFile(
                    file,
                    matcher -> requestId
                            .map(id -> id.equals(matcher.group(3)))
                            .orElseGet(() -> matcher.group(2).equals("ERROR")
                                    || matcher.group(2).equals("WARN")),
                    from,
                    to,
                    maxLines,
                    found);
        }
        found.sort((a, b) -> a.at().compareTo(b.at()));
        return found.size() <= maxLines ? found : found.subList(0, maxLines);
    }

    /** 오늘 파일과, 창에 걸친 날짜의 돌려 둔 파일(.gz). */
    private List<Path> filesFor(Instant from, Instant to) {
        List<Path> files = new ArrayList<>();
        Path today = dir.resolve(application + ".log");
        if (Files.isRegularFile(today)) {
            files.add(today);
        }
        LocalDate first = LocalDate.ofInstant(from, zone);
        LocalDate last = LocalDate.ofInstant(to, zone);
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (DirectoryStream<Path> rolled = Files.newDirectoryStream(dir, application + ".*.log.gz")) {
            for (Path file : rolled) {
                String name = file.getFileName().toString();
                String date =
                        name.substring(application.length() + 1, Math.min(name.length(), application.length() + 11));
                try {
                    LocalDate day = LocalDate.parse(date);
                    if (!day.isBefore(first) && !day.isAfter(last)) {
                        files.add(file);
                    }
                } catch (DateTimeParseException notRolled) {
                    // 다른 모양의 파일은 건너뛴다.
                }
            }
        } catch (IOException failure) {
            log.warn("could not list log files: {}", failure.getClass().getSimpleName());
        }
        return files;
    }

    private void readFile(
            Path file,
            java.util.function.Predicate<Matcher> wanted,
            Instant from,
            Instant to,
            int maxLines,
            List<LogLine> found) {
        try (InputStream raw = Files.newInputStream(file);
                InputStream in = file.getFileName().toString().endsWith(".gz") ? new GZIPInputStream(raw) : raw;
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            StringBuilder current = null;
            LogLine head = null;
            int continuation = 0;
            while ((line = reader.readLine()) != null) {
                Matcher matcher = LINE.matcher(line);
                if (matcher.matches()) {
                    if (head != null) {
                        found.add(withText(head, current));
                        head = null;
                        if (found.size() >= maxLines) {
                            return;
                        }
                    }
                    if (!wanted.test(matcher)) {
                        continue;
                    }
                    Instant at = LocalDateTime.parse(matcher.group(1), STAMP)
                            .atZone(zone)
                            .toInstant();
                    if (at.isBefore(from) || at.isAfter(to)) {
                        continue;
                    }
                    head = new LogLine(at, matcher.group(2), matcher.group(3), "");
                    current = new StringBuilder(matcher.group(5));
                    continuation = 0;
                } else if (head != null && continuation < CONTINUATION_LINES) {
                    current.append("\n").append(line.strip());
                    continuation++;
                }
            }
            if (head != null && found.size() < maxLines) {
                found.add(withText(head, current));
            }
        } catch (IOException failure) {
            log.warn("could not read a log file: {}", failure.getClass().getSimpleName());
        }
    }

    private static LogLine withText(LogLine head, StringBuilder text) {
        String value = text.toString();
        return new LogLine(
                head.at(),
                head.level(),
                head.requestId(),
                value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT) + "…");
    }
}

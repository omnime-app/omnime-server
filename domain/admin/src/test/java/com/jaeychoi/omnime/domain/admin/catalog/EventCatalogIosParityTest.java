package com.jaeychoi.omnime.domain.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 카탈로그와 앱의 이벤트 목록({@code Shared/Analytics/AnalyticsEvent*.swift})을 대조한다 — 한쪽에만 있는 이벤트 이름을 찾는다.
 *
 * <p><b>어긋나면 실패한다.</b> 앱 이벤트를 2026-11-02에 전면 수정하며 켰다. 앱에 이벤트를 더하고 카탈로그를 고치지 않으면 여기서
 * 걸린다. 앱 저장소가 다른 가지에 있어 잠깐 보고만 보려면 {@code OMNIME_CATALOG_PARITY=report}로 돌린다.
 *
 * <p>앱 저장소 자리는 {@code OMNIME_IOS_DIR}(없으면 서버 저장소 옆의 {@code omnime-ios})다. 없으면(CI 등) 건너뛴다.
 */
class EventCatalogIosParityTest {

    private static final Pattern EVENT = Pattern.compile("AnalyticsEvent\\(\"([a-z0-9_]+)\"");

    @Test
    @DisplayName("카탈로그와 앱 이벤트 목록이 어긋나면 실패한다(report면 보고만)")
    void catalogMatchesIosEvents() {
        Path ios = iosDir();
        Path analytics = ios.resolve("Shared/Analytics");
        assumeTrue(
                Files.isDirectory(analytics),
                "omnime-ios not found at " + ios.toAbsolutePath()
                        + " — set OMNIME_IOS_DIR to compare the event catalog with the app; skipped");

        Set<String> app = iosEventNames(analytics);
        Set<String> catalog = new TreeSet<>(EventCatalog.bundled().names());
        Set<String> appOnly = new TreeSet<>(app);
        appOnly.removeAll(catalog);
        Set<String> catalogOnly = new TreeSet<>(catalog);
        catalogOnly.removeAll(app);

        System.out.println("[event catalog parity] app=" + app.size() + " catalog=" + catalog.size() + " appOnly="
                + appOnly + " catalogOnly=" + catalogOnly);
        if (!"report".equalsIgnoreCase(System.getenv("OMNIME_CATALOG_PARITY"))) {
            assertThat(appOnly)
                    .as("app events missing from analytics/catalog.yml")
                    .isEmpty();
            assertThat(catalogOnly).as("catalog events the app does not send").isEmpty();
        }
    }

    /** 앱의 이벤트 이름. 이름은 {@code AnalyticsEvent("…")}로만 만든다 — 앱의 린트가 그 밖을 막는다. */
    static Set<String> iosEventNames(Path analyticsDir) {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> listed = Files.list(analyticsDir)) {
            listed.filter(path -> {
                        String file = path.getFileName().toString();
                        return file.startsWith("AnalyticsEvent") && file.endsWith(".swift");
                    })
                    .forEach(files::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Set<String> names = new TreeSet<>();
        for (Path file : files) {
            try {
                Matcher matcher = EVENT.matcher(Files.readString(file));
                while (matcher.find()) {
                    names.add(matcher.group(1));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return names;
    }

    /** 테스트는 모듈 폴더(domain/admin)에서 돈다. 서버 저장소 옆 자리를 기본으로 본다. */
    private static Path iosDir() {
        String configured = System.getenv("OMNIME_IOS_DIR");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        return Path.of("").toAbsolutePath().getParent().getParent().resolveSibling("omnime-ios");
    }
}

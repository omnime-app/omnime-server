package com.jaeychoi.omnime.domain.admin.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EventCatalogTest {

    @Test
    @DisplayName("실린 카탈로그는 읽히고, 이벤트마다 묶음이 비었거나 목록에 있는 것이다")
    void bundledCatalogLoads() {
        EventCatalog catalog = EventCatalog.bundled();

        assertThat(catalog.events()).hasSizeGreaterThanOrEqualTo(100);
        assertThat(catalog.groups()).extracting(CatalogGroup::key).contains("conversation", "shift", "team", "safety");
        assertThat(catalog.events()).allSatisfy(event -> {
            assertThat(event.koreanName()).as(event.name()).isNotBlank();
            assertThat(event.meaning()).as(event.name()).isNotBlank();
            assertThat(event.group()).as(event.name()).isNotBlank();
        });
        assertThat(catalog.find("proposal_accepted")).get().satisfies(event -> {
            assertThat(event.group()).isEqualTo("proposal");
            assertThat(event.property("kind"))
                    .get()
                    .extracting(CatalogProperty::type)
                    .isEqualTo("string");
            assertThat(event.property("reminder_count"))
                    .get()
                    .extracting(CatalogProperty::breakable)
                    .isEqualTo(false);
        });
    }

    @Test
    @DisplayName("모르는 값은 빈 글로 읽는다 — 짐작으로 채우지 않는다")
    void missingTextIsEmpty() {
        EventCatalog catalog = parse(
                """
                groups: []
                events:
                  - name: app_foregrounded
                """);

        assertThat(catalog.find("app_foregrounded")).get().satisfies(event -> {
            assertThat(event.koreanName()).isEmpty();
            assertThat(event.meaning()).isEmpty();
            assertThat(event.group()).isEmpty();
            assertThat(event.since()).isEmpty();
            assertThat(event.properties()).isEmpty();
        });
    }

    @Test
    @DisplayName("같은 이벤트 두 번, 없는 묶음, 모르는 형, 같은 속성 두 번은 기동에서 깬다")
    void rejectsBrokenCatalog() {
        assertThatThrownBy(() -> parse("events:\n  - name: a\n  - name: a\n")).hasMessageContaining("appears twice");
        assertThatThrownBy(() -> parse("groups: []\nevents:\n  - name: a\n    group: nope\n"))
                .hasMessageContaining("unknown group");
        assertThatThrownBy(() -> parse("events:\n  - name: a\n    properties:\n      - name: p\n        type: map\n"))
                .hasMessageContaining("unknown type");
        assertThatThrownBy(
                        () -> parse(
                                "events:\n  - name: a\n    properties:\n      - {name: p, type: int}\n      - {name: p, type: int}\n"))
                .hasMessageContaining("appears twice");
        assertThatThrownBy(() -> parse("groups: []\nevents: []\n")).hasMessageContaining("no events");
    }

    private static EventCatalog parse(String yaml) {
        return EventCatalog.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}

package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class PromptCatalogTest {

    private static PromptCatalog catalog(Map<String, String> files) {
        return PromptCatalog.load(path -> Optional.ofNullable(files.get(path)));
    }

    /** 조각은 끝 줄바꿈 하나를 떼고 들어간다 — 한 줄 전체로도, 문장 앞으로도 쓴다. */
    @Test
    void includesPartsInPlace() {
        PromptCatalog catalog = catalog(Map.of(
                "catalog.yml", "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n",
                "a.txt", "Top.\n{{include shared/rule}}\n{{include shared/rule}} And more.\n",
                "shared/rule.txt", "Never invent.\n"));

        assertThat(catalog.text("a")).isEqualTo("Top.\nNever invent.\nNever invent. And more.\n");
        assertThat(catalog.version("a")).isEqualTo("a-1");
    }

    /** 값은 이름으로 들어가고, 값 안의 {…}는 다시 풀리지 않는다. */
    @Test
    void fillsNamedValuesOnce() {
        PromptCatalog catalog = catalog(Map.of(
                "catalog.yml",
                        "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n    values: [max, hint]\n",
                "a.txt", "At most {max} items. {\"items\":[]} \"{hint}\"\n"));

        assertThat(catalog.text("a", Map.of("max", 3, "hint", "{max} $1")))
                .isEqualTo("At most 3 items. {\"items\":[]} \"{max} $1\"\n");
    }

    @Test
    void refusesMissingValues() {
        PromptCatalog catalog = catalog(Map.of(
                "catalog.yml", "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n    values: [max]\n",
                "a.txt", "At most {max}.\n"));

        assertThatThrownBy(() -> catalog.text("a", Map.of())).hasMessageContaining("missing values [max]");
    }

    /** 글의 이름과 목록이 어긋나면 서버가 뜰 때 깨진다 — 빈 자리가 모델에게 가지 않게. */
    @Test
    void refusesValuesTheCatalogDoesNotDeclare() {
        assertThatThrownBy(() -> catalog(Map.of(
                        "catalog.yml", "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n",
                        "a.txt", "At most {max}.\n")))
                .hasMessageContaining("uses values [max] but the catalog declares []");
        assertThatThrownBy(() -> catalog(Map.of(
                        "catalog.yml",
                                "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n    values: [max]\n",
                        "a.txt", "Nothing to fill.\n")))
                .hasMessageContaining("uses values [] but the catalog declares [max]");
    }

    /** YAML은 off를 거짓으로 읽는다 — 값 이름이 글자가 아니면 깨진다. */
    @Test
    void refusesValueNamesYamlReadsAsBooleans() {
        assertThatThrownBy(() -> catalog(Map.of(
                        "catalog.yml",
                                "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n    values: [off]\n",
                        "a.txt", "{off}\n")))
                .hasMessageContaining("value name that is not text: false");
    }

    @Test
    void refusesMissingFilesAndNestedParts() {
        assertThatThrownBy(() -> catalog(Map.of(
                        "catalog.yml", "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n",
                        "a.txt", "{{include shared/none}}\n")))
                .hasMessageContaining("prompt file not found: shared/none.txt");
        assertThatThrownBy(() -> catalog(Map.of(
                        "catalog.yml", "prompts:\n  a:\n    version: a-1\n    schema: 1\n    text: a.txt\n",
                        "a.txt", "{{include shared/one}}\n",
                        "shared/one.txt", "{{include shared/two}}\n")))
                .hasMessageContaining("includes another part");
    }

    /** 판이 없는 조각(HINT)은 판 이름을 물으면 거절한다 — 기록에 빈 판이 남지 않게. */
    @Test
    void partsWithoutVersionHaveNoVersion() {
        PromptCatalog catalog = catalog(Map.of(
                "catalog.yml", "prompts:\n  hint:\n    text: hint.txt\n",
                "hint.txt", "HINT\n"));

        assertThatThrownBy(() -> catalog.version("hint")).hasMessageContaining("prompt has no version: hint");
        assertThatThrownBy(() -> catalog.text("other")).hasMessageContaining("unknown prompt: other");
    }

    /** 실린 목록이 읽힌다 — 종류·방 판정 지시문과 에이전트 지시문. 옛 해석 길·근무·분석 지시문은 없다(2026-11-06). */
    @Test
    void theBundledCatalogLoads() {
        PromptCatalog bundled = PromptCatalog.bundled();

        assertThat(bundled.version("route-relevant")).isEqualTo("route-relevant-2026-10-16");
        assertThat(bundled.version("agent-guide")).isEqualTo("agent-guide-2026-11-06b");
        assertThat(bundled.version("agent-continues")).isEqualTo("agent-continues-2026-11-02");
        assertThat(bundled.version("agent-route")).isEqualTo("agent-route-2026-11-06b");
        assertThatThrownBy(() -> bundled.text("router")).hasMessageContaining("unknown prompt: router");
        for (String removed : java.util.List.of("analyze", "agent-analyze", "agent-roster")) {
            assertThatThrownBy(() -> bundled.text(removed)).hasMessageContaining("unknown prompt: " + removed);
        }
    }
}

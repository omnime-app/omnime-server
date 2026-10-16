package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * 지시문 목록({@code prompts/catalog.yml})과 글 파일. 지시문 글은 Java 코드가 아니라 저장소의 글 파일에 있고, 목록이 열쇠마다
 * 판 이름·글 파일·끼우는 값을 정한다.
 *
 * <p><b>조각.</b> 글 안의 {@code {{include shared/dates}}}는 {@code prompts/shared/dates.txt}로 바뀐다 — 여러 지시문이 같은 규칙
 * 문장을 한 곳에서 쓴다. 조각 끝의 줄바꿈 하나는 떼어 문장 가운데에도 넣을 수 있다. 조각은 다른 조각을 부르지 않는다.
 *
 * <p><b>끼우는 값은 이름으로.</b> 글의 {@code {maxSteps}}는 같은 이름의 값으로 바뀐다(예전의 {@code %d}는 순서에 기댔다). 읽을 때 글의
 * 이름과 목록의 {@code values}가 같은지 보고, 채울 때 빠진 값이 있으면 거절한다 — 비어 있는 자리가 모델에게 가지 않게. 값은 한 번에
 * 바꾸므로 값 안의 {@code {…}}(사용자가 쓴 HINT 등)는 다시 풀리지 않는다.
 *
 * <p>읽기는 시작할 때 한 번이다. 글이 틀렸으면 첫 해석이 아니라 서버가 뜰 때 깨진다.
 */
public final class PromptCatalog {

    private static final String ROOT = "prompts/";
    private static final Pattern INCLUDE = Pattern.compile("\\{\\{include ([a-z0-9/-]+)}}");
    private static final Pattern VALUE = Pattern.compile("\\{([a-zA-Z][a-zA-Z0-9]*)}");

    private final Map<String, Entry> entries;

    private PromptCatalog(Map<String, Entry> entries) {
        this.entries = Map.copyOf(entries);
    }

    /** 이 서버에 함께 실린 목록. */
    public static PromptCatalog bundled() {
        return Bundled.CATALOG;
    }

    /**
     * @param files {@code prompts/} 아래 경로(예: {@code shared/dates.txt})의 글. 없으면 빈 값이다
     */
    static PromptCatalog load(Function<String, Optional<String>> files) {
        JsonNode catalog;
        try {
            catalog = new ObjectMapper(new YAMLFactory())
                    .readTree(file(files, "catalog.yml"))
                    .path("prompts");
        } catch (IOException e) {
            throw new IllegalStateException("prompt catalog is not valid YAML", e);
        }
        if (!catalog.isObject() || catalog.isEmpty()) {
            throw new IllegalStateException("prompt catalog has no prompts");
        }
        Map<String, Entry> entries = new LinkedHashMap<>();
        catalog.fields()
                .forEachRemaining(field -> entries.put(field.getKey(), entry(field.getKey(), field.getValue(), files)));
        return new PromptCatalog(entries);
    }

    /** 그 지시문의 판 이름. 기록(사용량 장부·제안)이 이것으로 갈린다. */
    public String version(String key) {
        String version = entry(key).version();
        if (version == null) {
            throw new IllegalArgumentException("prompt has no version: " + key);
        }
        return version;
    }

    /** 끼우는 값이 없는 지시문의 글. */
    public String text(String key) {
        return text(key, Map.of());
    }

    /** 값을 끼운 지시문의 글. 목록이 말한 값이 하나라도 빠지면 거절한다. 목록에 없는 값은 쓰지 않는다. */
    public String text(String key, Map<String, ?> values) {
        Entry entry = entry(key);
        List<String> missing = entry.values().stream()
                .filter(name -> !values.containsKey(name))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("prompt " + key + " is missing values " + missing);
        }
        return VALUE.matcher(entry.text())
                .replaceAll(match -> Matcher.quoteReplacement(String.valueOf(values.get(match.group(1)))));
    }

    private Entry entry(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            throw new IllegalArgumentException("unknown prompt: " + key);
        }
        return entry;
    }

    private static Entry entry(String key, JsonNode node, Function<String, Optional<String>> files) {
        String path = node.path("text").asText("");
        if (path.isEmpty()) {
            throw new IllegalStateException("prompt " + key + " has no text file");
        }
        String text = INCLUDE.matcher(file(files, path)).replaceAll(match -> {
            String part = file(files, match.group(1) + ".txt");
            if (INCLUDE.matcher(part).find()) {
                throw new IllegalStateException("prompt part " + match.group(1) + " includes another part");
            }
            return Matcher.quoteReplacement(part.endsWith("\n") ? part.substring(0, part.length() - 1) : part);
        });
        Set<String> declared = new LinkedHashSet<>();
        node.path("values").forEach(value -> {
            // YAML은 on·off·yes·no를 참거짓으로 읽는다 — 이름이 글자가 아니면 거절한다.
            if (!value.isTextual()) {
                throw new IllegalStateException("prompt " + key + " has a value name that is not text: " + value);
            }
            declared.add(value.asText());
        });
        Set<String> used = new LinkedHashSet<>();
        VALUE.matcher(text).results().forEach(match -> used.add(match.group(1)));
        if (!used.equals(declared)) {
            throw new IllegalStateException(
                    "prompt " + key + " uses values " + used + " but the catalog declares " + declared);
        }
        String version = node.hasNonNull("version") ? node.get("version").asText() : null;
        return new Entry(version, text, declared);
    }

    private static String file(Function<String, Optional<String>> files, String path) {
        return files.apply(path).orElseThrow(() -> new IllegalStateException("prompt file not found: " + path));
    }

    private static Optional<String> classpath(String path) {
        try (InputStream in = PromptCatalog.class.getClassLoader().getResourceAsStream(ROOT + path)) {
            return in == null ? Optional.empty() : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read prompt file " + path, e);
        }
    }

    /** 처음 물을 때 읽는다 — 다른 목록을 읽는 시험이 실린 목록에 걸려 넘어지지 않게. */
    private static final class Bundled {
        private static final PromptCatalog CATALOG = load(PromptCatalog::classpath);
    }

    /** @param version 판이 없는 조각(HINT)이면 {@code null} */
    private record Entry(String version, String text, Set<String> values) {}
}

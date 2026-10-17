package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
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
 * 열쇠마다 지시문 한 판({@link PromptTemplate})씩. 서버에 실린 목록({@code prompts/catalog.yml}과 글 파일, {@link #bundled()})이거나,
 * DB에서 지금 켜진 판들({@link PromptRegistry})이다. 판이 바뀌어도 해석 한 번은 같은 목록 하나로 글과 판 이름을 함께 읽는다.
 *
 * <p><b>실린 목록.</b> 목록이 열쇠마다 판 이름·답 모양·글 파일·끼우는 값을 정한다. 글 안의 {@code {{include shared/dates}}}는
 * {@code prompts/shared/dates.txt}로 바뀐다 — 여러 지시문이 같은 규칙 문장을 한 곳에서 쓴다. 조각 끝의 줄바꿈 하나는 떼어 문장 가운데에도
 * 넣을 수 있다. 조각은 다른 조각을 부르지 않는다. 글의 {@code {이름}}과 목록의 {@code values}가 다르면 서버가 뜰 때 깨진다.
 */
public final class PromptCatalog {

    private static final String ROOT = "prompts/";
    private static final Pattern INCLUDE = Pattern.compile("\\{\\{include ([a-z0-9/-]+)}}");

    private final Map<String, PromptTemplate> templates;

    private PromptCatalog(Map<String, PromptTemplate> templates) {
        this.templates = Map.copyOf(templates);
    }

    /** 이 서버에 함께 실린 목록. */
    public static PromptCatalog bundled() {
        return Bundled.CATALOG;
    }

    /** 이 판들로 된 목록. 같은 열쇠가 둘이면 거절한다. */
    public static PromptCatalog of(Collection<PromptTemplate> templates) {
        Map<String, PromptTemplate> byKey = new LinkedHashMap<>();
        for (PromptTemplate template : templates) {
            if (byKey.putIfAbsent(template.key(), template) != null) {
                throw new IllegalArgumentException("prompt " + template.key() + " appears twice");
            }
        }
        return new PromptCatalog(byKey);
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
        Map<String, PromptTemplate> templates = new LinkedHashMap<>();
        catalog.fields()
                .forEachRemaining(
                        field -> templates.put(field.getKey(), template(field.getKey(), field.getValue(), files)));
        return new PromptCatalog(templates);
    }

    /** 그 지시문의 판 이름. 기록(사용량 장부·제안)이 이것으로 갈린다. */
    public String version(String key) {
        String version = template(key).version();
        if (version == null) {
            throw new IllegalArgumentException("prompt has no version: " + key);
        }
        return version;
    }

    /** 끼우는 값이 없는 지시문의 글. */
    public String text(String key) {
        return text(key, Map.of());
    }

    /** 값을 끼운 지시문의 글. 글이 말한 값이 하나라도 빠지면 거절한다. 글에 없는 값은 쓰지 않는다. */
    public String text(String key, Map<String, ?> values) {
        return template(key).render(values);
    }

    public Optional<PromptTemplate> find(String key) {
        return Optional.ofNullable(templates.get(key));
    }

    /** 모든 판, 목록 차례로. */
    public List<PromptTemplate> templates() {
        return List.copyOf(templates.values());
    }

    private PromptTemplate template(String key) {
        return find(key).orElseThrow(() -> new IllegalArgumentException("unknown prompt: " + key));
    }

    private static PromptTemplate template(String key, JsonNode node, Function<String, Optional<String>> files) {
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
        String version = node.hasNonNull("version") ? node.get("version").asText() : null;
        int schema = node.path("schema").asInt(0);
        if (version != null && schema < 1) {
            throw new IllegalStateException("prompt " + key + " has a version but no answer schema");
        }
        PromptTemplate template = new PromptTemplate(key, version, schema, text);
        if (!template.values().equals(declared)) {
            throw new IllegalStateException(
                    "prompt " + key + " uses values " + template.values() + " but the catalog declares " + declared);
        }
        return template;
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
}

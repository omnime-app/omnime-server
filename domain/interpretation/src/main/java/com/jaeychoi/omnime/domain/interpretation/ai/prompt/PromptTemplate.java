package com.jaeychoi.omnime.domain.interpretation.ai.prompt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 지시문 한 판의 글 — 조각은 이미 풀었고, 끼우는 값은 {@code {이름}} 그대로다. 실린 목록({@link PromptCatalog})에서도, DB에 올린 판에서도
 * 같은 모양이라 켠 판이 무엇이든 같은 규칙으로 채운다.
 *
 * <p><b>값은 한 번에 바꾼다.</b> 값 안의 {@code {…}}(사용자가 쓴 HINT 등)는 다시 풀리지 않는다. 글이 말한 값이 하나라도 빠지면 거절한다
 * — 비어 있는 자리가 모델에게 가지 않게.
 *
 * @param version 판 이름. 판이 없는 조각(HINT)이면 {@code null}
 * @param schema 답 모양 번호. 답을 읽는 코드가 아는 번호와 같아야 켤 수 있다. 판이 없는 조각은 0
 */
public record PromptTemplate(String key, String version, int schema, String text) {

    private static final Pattern VALUE = Pattern.compile("\\{([a-zA-Z][a-zA-Z0-9]*)}");

    public PromptTemplate {
        if (key == null || key.isBlank() || text == null || text.isEmpty()) {
            throw new IllegalArgumentException("a prompt needs a key and a text");
        }
        if (version != null && schema < 1) {
            throw new IllegalArgumentException("prompt " + key + " has a version but no answer schema");
        }
    }

    /** 글이 끼우기를 바라는 값 이름, 글에 나온 차례로. */
    public Set<String> values() {
        Set<String> names = new LinkedHashSet<>();
        VALUE.matcher(text).results().forEach(match -> names.add(match.group(1)));
        return names;
    }

    /** 값을 끼운 글. 글이 말한 값이 하나라도 빠지면 거절한다. 글에 없는 값은 쓰지 않는다. */
    public String render(Map<String, ?> values) {
        List<String> missing =
                values().stream().filter(name -> !values.containsKey(name)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("prompt " + key + " is missing values " + missing);
        }
        return VALUE.matcher(text)
                .replaceAll(match -> Matcher.quoteReplacement(String.valueOf(values.get(match.group(1)))));
    }

    /** 글의 SHA-256(16진). 판 이름이 같은데 글이 바뀌었는지를 이것으로 본다. */
    public String sha256() {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}

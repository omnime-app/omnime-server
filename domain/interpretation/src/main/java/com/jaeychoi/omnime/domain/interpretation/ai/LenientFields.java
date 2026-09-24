package com.jaeychoi.omnime.domain.interpretation.ai;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 3단계에 더한 칸을 <b>관대하게</b> 읽는 역직렬화기들. 모델이 칸 하나를 엉뚱한 모양으로 주면(숫자 자리에 글,
 * 글 자리에 객체) Jackson은 응답 전체를 버린다 — 새 칸 하나 때문에 대상·시각까지 멀쩡한 해석을 통째로 잃을 이유가
 * 없다. 못 읽는 값은 <b>말하지 않은 것</b>으로 본다. 옛 칸은 지금 동작을 지키려고 그대로 둔다.
 */
final class LenientFields {

    private LenientFields() {}

    /**
     * 분 단위 이동. 정수와 정수 모양의 글("30", "-15")을 받는다. 소수·0·일주일을 넘는 값은 말하지 않은 것으로
     * 본다 — 0분 이동은 바꾸는 것이 없고, 일주일 넘게 분으로 옮기는 말은 날짜 칸이 맡는다.
     */
    static final class Minutes extends JsonDeserializer<Integer> {

        /** 분으로 옮길 수 있는 폭의 상한. 넘는 값은 모델이 날짜를 분으로 잘못 푼 것이다. */
        static final int MAX_ABS = 7 * 24 * 60;

        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode node = parser.readValueAsTree();
            long value;
            if (node.isIntegralNumber()) {
                value = node.asLong();
            } else if (node.isNumber() && node.asDouble() == Math.rint(node.asDouble())) {
                value = (long) node.asDouble();
            } else if (node.isTextual() && node.asText().strip().matches("[+-]?\\d{1,6}")) {
                value = Long.parseLong(node.asText().strip());
            } else {
                return null;
            }
            return value == 0 || Math.abs(value) > MAX_ABS ? null : (int) value;
        }

        @Override
        public Integer getNullValue(DeserializationContext context) {
            return null;
        }
    }

    /** 글. 글이 아니거나 비었으면 말하지 않은 것이다. 앞뒤 공백은 뗀다. */
    static final class Text extends JsonDeserializer<String> {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode node = parser.readValueAsTree();
            if (!node.isTextual() || node.asText().isBlank()) {
                return null;
            }
            return node.asText().strip();
        }
    }

    /** 참·거짓. 불리언과 "true"/"false" 글만 받는다. */
    static final class Flag extends JsonDeserializer<Boolean> {

        @Override
        public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode node = parser.readValueAsTree();
            if (node.isBoolean()) {
                return node.asBoolean();
            }
            if (node.isTextual()) {
                String text = node.asText().strip();
                if (text.equalsIgnoreCase("true")) {
                    return true;
                }
                if (text.equalsIgnoreCase("false")) {
                    return false;
                }
            }
            return null;
        }
    }

    /** 이번 회차만인지 전부인지. 모르는 값은 말하지 않은 것이다. */
    static final class Scope extends JsonDeserializer<OccurrenceScope> {

        @Override
        public OccurrenceScope deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonNode node = parser.readValueAsTree();
            return node.isTextual() ? OccurrenceScope.of(node.asText()) : null;
        }
    }
}

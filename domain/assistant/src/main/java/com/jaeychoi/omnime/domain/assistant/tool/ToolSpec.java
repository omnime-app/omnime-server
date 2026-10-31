package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 도구가 자기를 설명하는 것 — MCP Tool과 같은 모양(이름·설명·입력 모양)이다.
 *
 * <p>모델에게는 이것만 간다. 같은 정의를 나중에 바깥 MCP로도 내놓는다.
 *
 * @param progressLabel 실행 직전에 사람에게 보일 한 줄. 모델이 아니라 도구가 정한다
 */
public record ToolSpec(String name, String description, List<ToolParam> params, String progressLabel) {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z_]{1,48}");

    public ToolSpec {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(progressLabel, "progressLabel");
        params = List.copyOf(params);
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("invalid tool name: " + name);
        }
        if (params.stream().map(ToolParam::name).distinct().count() != params.size()) {
            throw new IllegalArgumentException("duplicate tool param in " + name);
        }
    }

    /** JSON Schema. 모르는 칸을 받지 않는다({@code additionalProperties: false}) — 항목 목록의 항목도 같다. */
    public ObjectNode inputSchema(ObjectMapper json) {
        return objectSchema(json, params);
    }

    private static ObjectNode objectSchema(ObjectMapper json, List<ToolParam> params) {
        ObjectNode schema = json.createObjectNode().put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        ArrayNode required = schema.putArray("required");
        for (ToolParam param : params) {
            ObjectNode property = properties.putObject(param.name());
            switch (param.type()) {
                case TEXT, REF -> property.put("type", "string");
                case INTEGER -> property.put("type", "integer");
                case BOOLEAN -> property.put("type", "boolean");
                case TEXT_LIST -> property.put("type", "array")
                        .putObject("items")
                        .put("type", "string");
                case OBJECT_LIST -> property.put("type", "array").set("items", objectSchema(json, param.fields()));
            }
            String description = param.refKind()
                    .map(kind -> param.description() + " (a " + kind.name() + " ref such as " + kind.refPrefix() + "1)")
                    .orElse(param.description());
            property.put("description", description);
            if (param.required()) {
                required.add(param.name());
            }
        }
        schema.put("additionalProperties", false);
        return schema;
    }
}

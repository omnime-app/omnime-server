package com.jaeychoi.omnime.infrastructure.ops;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;

/**
 * 운영 채널에 보일 모양 → Discord 메시지 본문(embed 하나 + 버튼 줄). 길이 상한(제목 256, 설명 4096, 칸 25개·이름 256·값 1024,
 * 한 줄 버튼 5개)을 넘으면 Discord가 메시지를 통째로 거절하므로 여기서 자른다. 누구도 부르지 않는다({@code allowed_mentions} 비움).
 */
final class DiscordMessages {

    private static final int MAX_TITLE = 256;
    private static final int MAX_DESCRIPTION = 4000;
    private static final int MAX_FIELDS = 25;
    private static final int MAX_FIELD_NAME = 256;
    private static final int MAX_FIELD_VALUE = 1024;
    private static final int BUTTONS_PER_ROW = 5;
    private static final int MAX_BUTTON_LABEL = 80;

    private DiscordMessages() {}

    static Map<String, Object> of(OpsCaseView view) {
        Map<String, Object> embed = new LinkedHashMap<>();
        embed.put("title", clip(view.title(), MAX_TITLE));
        embed.put("description", clip(view.body(), MAX_DESCRIPTION));
        embed.put("color", color(view.tone()));
        List<Map<String, Object>> fields = new ArrayList<>();
        view.fields().forEach(field -> fields.add(field(field.name(), field.value(), true)));
        view.drafts().forEach(draft -> fields.add(field(draft.label(), draft.text(), false)));
        embed.put("fields", fields.subList(0, Math.min(fields.size(), MAX_FIELDS)));
        view.footer().ifPresent(text -> embed.put("footer", Map.of("text", text)));

        Map<String, Object> message = new LinkedHashMap<>();
        message.put("embeds", List.of(embed));
        message.put("components", rows(view.buttons()));
        message.put("allowed_mentions", Map.of("parse", List.of()));
        return message;
    }

    private static List<Map<String, Object>> rows(List<OpsCaseView.Button> buttons) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int start = 0; start < buttons.size(); start += BUTTONS_PER_ROW) {
            List<Map<String, Object>> row = new ArrayList<>();
            for (OpsCaseView.Button button :
                    buttons.subList(start, Math.min(buttons.size(), start + BUTTONS_PER_ROW))) {
                row.add(Map.of(
                        "type", 2,
                        "style", style(button.style()),
                        "label", clip(button.label(), MAX_BUTTON_LABEL),
                        "custom_id", button.id()));
            }
            rows.add(Map.of("type", 1, "components", row));
        }
        return rows;
    }

    private static Map<String, Object> field(String name, String value, boolean inline) {
        return Map.of("name", clip(name, MAX_FIELD_NAME), "value", clip(value, MAX_FIELD_VALUE), "inline", inline);
    }

    private static int style(OpsCaseView.Style style) {
        return switch (style) {
            case PRIMARY -> 1;
            case SECONDARY -> 2;
            case SUCCESS -> 3;
            case DANGER -> 4;
        };
    }

    private static int color(OpsCaseView.Tone tone) {
        return switch (tone) {
            case WAITING -> 0xF0B232;
            case DANGER -> 0xDA373C;
            case DONE -> 0x248046;
        };
    }

    private static String clip(String value, int max) {
        String safe = value == null || value.isBlank() ? "-" : value;
        return safe.length() <= max ? safe : safe.substring(0, max - 1) + "…";
    }
}

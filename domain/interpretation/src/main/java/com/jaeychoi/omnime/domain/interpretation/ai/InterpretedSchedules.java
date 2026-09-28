package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.interpretation.view.ViewConditions;
import com.jaeychoi.omnime.domain.interpretation.view.ViewKind;
import com.jaeychoi.omnime.domain.interpretation.view.ViewStatus;

/**
 * AI 응답 JSON의 바깥 모양. 시간표 사진 한 장이나 공지 한 줄에 일정이 여럿 들어 있을 수 있어 결과는
 * 배열이다.
 *
 * <p>{@code truncated}는 <b>모델이 상한에 걸려 다 담지 못했다</b>는 신호다. 상한을 넘겨 온 응답을
 * 서버가 잘라도 같은 값이 선다. 이 신호가 없으면 초과분은 조용히 사라지고, 그건 한 건만 뽑던 시절의
 * 버그를 상한만 옮겨 그대로 되풀이하는 것이다.
 *
 * <p>{@code view}는 달력에 물은 말의 찾기 조건이다. 물은 말이 없었으면 비어 있다.
 */
record InterpretedSchedules(List<InterpretedSchedule> events, boolean truncated, ViewConditions view) {

    InterpretedSchedules {
        events = events == null ? List.of() : List.copyOf(events);
    }

    /**
     * 답의 {@code view}를 찾기 조건으로. <b>너그럽게 읽는다</b> — 읽지 못하는 날짜는 없는 것으로(오늘 하루가 된다), 모르는 성격은
     * 거르지 않는 것으로 본다. 물은 것은 분명한데 칸 하나가 틀렸다고 답 전체를 버리면 사용자는 "찾지 못했어요"를 본다.
     */
    static ViewConditions viewIn(JsonNode root) {
        JsonNode view = root.path("view");
        if (!view.isObject()) {
            return null;
        }
        List<ViewKind> kinds = new ArrayList<>();
        view.path("kinds").forEach(kind -> ViewKind.of(kind.asText(null)).ifPresent(kinds::add));
        return new ViewConditions(
                dateIn(view.path("from")),
                dateIn(view.path("to")),
                kinds,
                view.path("query").isTextual() ? view.get("query").asText() : null,
                ViewStatus.of(view.path("status").asText(null)).orElse(null),
                view.path("next").asBoolean(false));
    }

    /** 날짜 칸. 시각까지 붙여 온 답({@code 2026-10-06T00:00+09:00})도 앞의 날짜만 읽는다. */
    private static LocalDate dateIn(JsonNode node) {
        if (!node.isTextual()) {
            return null;
        }
        String text = node.asText().strip();
        try {
            return LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }
}

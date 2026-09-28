package com.jaeychoi.omnime.domain.interpretation.view;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import lombok.RequiredArgsConstructor;

/**
 * 요청이 낳은 보기의 답을 <b>지금 모습으로</b> 그린다. 남긴 것은 일정 id와 회차의 원래 날짜뿐이라, 제목·시각·체크는 부를 때 달력에서
 * 읽는다 — 답을 받은 뒤에 옮긴 회의가 옛 시각으로 보이면 대화와 달력이 어긋난다.
 *
 * <p><b>한 페이지를 한 번에 그린다.</b> 답은 요청 전부를 한 번에, 줄은 모든 답의 줄을 모아 한 번에 읽는다 — 턴마다 읽으면 대화 한
 * 페이지가 N+1이다.
 *
 * <p>지워졌거나 이제 볼 수 없는 일정, 지운 회차의 줄은 빠진다. <b>번호는 매기지 않고 남긴 차례를 그대로 쓴다</b> — 2번이 지워져도
 * 3번은 3번이다. 사용자가 이미 본 번호로 말할 수 있어야 한다.
 */
@RequiredArgsConstructor
public class ListRequestViews {

    private final CalendarViewRepository views;
    private final CalendarViewLookup calendar;

    /** 요청 id → 그린 답. 답이 없는 요청은 키가 없다. */
    public Map<UUID, CalendarViewReply> byRequest(UUID userId, Collection<UUID> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, CalendarViewAnswer> answers = views.findByJobIds(requestIds);
        if (answers.isEmpty()) {
            return Map.of();
        }
        List<ViewItem> items = answers.values().stream()
                .flatMap(answer -> answer.items().stream())
                .distinct()
                .toList();
        Map<ViewItem, CalendarEntry> current = items.isEmpty() ? Map.of() : calendar.current(userId, items);
        Map<UUID, CalendarViewReply> replies = new HashMap<>();
        answers.forEach((jobId, answer) -> replies.put(jobId, replyOf(answer, current)));
        return replies;
    }

    private static CalendarViewReply replyOf(CalendarViewAnswer answer, Map<ViewItem, CalendarEntry> current) {
        List<ViewItem> items = answer.items();
        List<NumberedEntry> drawn = IntStream.range(0, items.size())
                .filter(index -> current.containsKey(items.get(index)))
                .mapToObj(index -> new NumberedEntry(index + 1, current.get(items.get(index))))
                .toList();
        return new CalendarViewReply(answer.conditions(), answer.total(), drawn);
    }
}

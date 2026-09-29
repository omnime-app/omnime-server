package com.jaeychoi.omnime.domain.interpretation.view;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 정해 둔 줄로 된 달력. 겹침은 달력의 기간 조회와 같은 규칙이다 — {@code to}보다 먼저 시작하고, {@code from} 이후에 시작하거나
 * {@code from}보다 늦게 끝나면 든다. 부른 기간과 그린 줄을 남겨 테스트가 본다.
 */
public class FixedCalendarViewLookup implements CalendarViewLookup {

    private final List<CalendarEntry> entries = new ArrayList<>();
    private final List<OffsetDateTime[]> searched = new ArrayList<>();
    private final List<Collection<ViewItem>> rendered = new ArrayList<>();

    public FixedCalendarViewLookup with(CalendarEntry entry) {
        entries.add(entry);
        return this;
    }

    public void remove(ViewItem item) {
        entries.removeIf(entry -> entry.item().equals(item));
    }

    @Override
    public synchronized List<CalendarEntry> within(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        searched.add(new OffsetDateTime[] {from, to});
        return entries.stream()
                .filter(entry -> entry.startAt().isBefore(to))
                .filter(entry -> !entry.startAt().isBefore(from)
                        || (entry.endAt() != null && entry.endAt().isAfter(from)))
                .sorted(Comparator.comparing(
                        (CalendarEntry entry) -> entry.startAt().toInstant()))
                .toList();
    }

    @Override
    public synchronized Map<ViewItem, CalendarEntry> current(UUID userId, Collection<ViewItem> items) {
        rendered.add(List.copyOf(items));
        return entries.stream()
                .filter(entry -> items.contains(entry.item()))
                .collect(Collectors.toMap(CalendarEntry::item, Function.identity(), (left, right) -> left));
    }

    /** 부른 기간들, 부른 차례대로. 원소는 {@code [from, to]}다. */
    public synchronized List<OffsetDateTime[]> searched() {
        return List.copyOf(searched);
    }

    /** 지금 모습을 물은 줄 묶음들. 대화 한 페이지는 한 번이어야 한다. */
    public synchronized List<Collection<ViewItem>> rendered() {
        return List.copyOf(rendered);
    }
}

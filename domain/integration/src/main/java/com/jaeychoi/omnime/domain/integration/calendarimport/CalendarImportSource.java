package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 한 제공자에서 무엇을 가져오는지. 계정 안의 캘린더 중 이름에 {@code calendarNameKeywords} 하나가
 * 들어간 첫 캘린더를 고른다.
 *
 * <p>이름으로 고르는 것은 제공자가 "이것이 예약 캘린더"라는 표시를 주지 않기 때문이다. 이름이 바뀌면
 * 코드가 아니라 설정의 낱말을 고친다.
 */
public record CalendarImportSource(String providerKey, List<String> calendarNameKeywords) {

    public CalendarImportSource {
        calendarNameKeywords = calendarNameKeywords.stream()
                .map(String::strip)
                .filter(keyword -> !keyword.isEmpty())
                .toList();
    }

    public Optional<RemoteCalendar> pick(List<RemoteCalendar> calendars) {
        return calendars.stream()
                .filter(calendar -> calendar.name() != null && matches(calendar.name()))
                .findFirst();
    }

    private boolean matches(String name) {
        String normalized = name.toLowerCase(Locale.ROOT);
        return calendarNameKeywords.stream().anyMatch(keyword -> normalized.contains(keyword.toLowerCase(Locale.ROOT)));
    }
}

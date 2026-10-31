package com.jaeychoi.omnime.app.api.config.assistant.roster.shift;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;

/**
 * 근무·연장 도구가 함께 쓰는 말과 셈 — 길이 말("2시간", "1시간 40분", "2시간 반", "45분", "1:40")을 분으로, 분을 "2시간 15분"으로, 시각 말
 * ("18:30")을 시각으로. 정해진 산수라 모델이 하지 않는다.
 */
final class ShiftWords {
    /** 쉬는 날 — 근무를 만들지 않는다(모임 근무표와 같다). */
    static final Set<String> REST = Set.of("휴", "휴무", "OFF", "-", "X", "쉼", "비번");

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern HOURS = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*시간(\\s*반)?");
    private static final Pattern MINUTES = Pattern.compile("([0-9]+)\\s*분");
    private static final Pattern COLON = Pattern.compile("([0-9]{1,2}):([0-9]{2})");
    private static final Pattern BARE = Pattern.compile("[0-9]+");

    private ShiftWords() {}

    /** "07:00" — 그 시간대의 벽시계. */
    static String clock(Instant at, ZoneId zone) {
        return CLOCK.format(at.atZone(zone));
    }

    /** "2시간", "2시간 15분", "45분". */
    static String length(int minutes) {
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) {
            return rest + "분";
        }
        return rest == 0 ? hours + "시간" : hours + "시간 " + rest + "분";
    }

    /**
     * 길이 말을 분으로 — "2시간" 120, "1시간 40분" 100, "2시간 반" 150, "1.5시간" 90, "45분" 45, "1:40" 100, 숫자만이면 분. 읽지 못하면 막는다.
     */
    static int minutesOf(String said) {
        String text = said.strip().toLowerCase(Locale.ROOT);
        Matcher colon = COLON.matcher(text);
        if (colon.matches()) {
            return Integer.parseInt(colon.group(1)) * 60 + Integer.parseInt(colon.group(2));
        }
        if (BARE.matcher(text).matches()) {
            return Integer.parseInt(text);
        }
        int total = 0;
        boolean read = false;
        Matcher hours = HOURS.matcher(text);
        if (hours.find()) {
            total += (int) Math.round(Double.parseDouble(hours.group(1)) * 60);
            if (hours.group(2) != null) {
                total += 30;
            }
            read = true;
        }
        Matcher minutes = MINUTES.matcher(text);
        if (minutes.find()) {
            total += Integer.parseInt(minutes.group(1));
            read = true;
        }
        if (!read) {
            throw ToolRejectedException.invalidInput("length is like '2시간', '1시간 40분' or '45분'");
        }
        return total;
    }

    /** "18:30" → 18:30. 비어 있으면 비어 있다. */
    static Optional<LocalTime> timeOf(Optional<String> said) {
        if (said.isEmpty() || said.get().isBlank()) {
            return Optional.empty();
        }
        Matcher colon = COLON.matcher(said.get().strip());
        if (!colon.matches()) {
            throw ToolRejectedException.invalidInput("times are HH:MM (24h)");
        }
        int hour = Integer.parseInt(colon.group(1));
        int minute = Integer.parseInt(colon.group(2));
        if (hour > 23 || minute > 59) {
            throw ToolRejectedException.invalidInput("times are HH:MM (24h)");
        }
        return Optional.of(LocalTime.of(hour, minute));
    }

    static boolean rest(String shift) {
        return REST.contains(shift.strip().toUpperCase(Locale.ROOT)) || REST.contains(shift.strip());
    }
}

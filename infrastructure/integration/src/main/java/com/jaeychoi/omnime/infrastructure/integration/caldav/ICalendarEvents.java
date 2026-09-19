package com.jaeychoi.omnime.infrastructure.integration.caldav;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.calendarimport.RemoteEvent;

/**
 * iCalendar(RFC 5545) 본문에서 {@code VEVENT}를 읽는다. 가져오기에 필요한 칸만 읽는 좁은 파서다 —
 * 제목·설명·장소·시작·끝·상태·UID.
 *
 * <p>라이브러리를 들이지 않은 이유는 읽는 것이 이것뿐이어서다. 반복 규칙({@code RRULE})은 펼치지 않고 첫
 * 회차만 가져온다. 예약은 반복하지 않는다. 반복 일정의 예외 회차({@code RECURRENCE-ID})는 건너뛴다 —
 * 대응표는 리소스 하나에 일정 하나다.
 *
 * <p>이벤트의 id는 UID가 아니라 <b>리소스 주소</b>다. 동기화가 본문 없이 주소와 버전만으로 대조하기
 * 때문이다({@code ExternalCalendarReader}).
 *
 * <p>시간대: {@code TZID}가 IANA 이름이면 그대로 쓰고, 알아볼 수 없거나 없으면(떠 있는 시각)
 * {@code defaultZone}에서 읽는다. {@code Z}로 끝나면 UTC다.
 */
final class ICalendarEvents {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    private ICalendarEvents() {}

    /**
     * 리소스 하나의 본문에서 대표 이벤트(예외 회차가 아닌 첫 {@code VEVENT})를 읽는다. 알아볼 수 있는 것이
     * 없으면 비어 있다. {@code version}은 이 리소스의 변경 표시(etag)다.
     */
    static Optional<RemoteEvent> parse(String ics, String id, String version, ZoneId defaultZone) {
        List<RemoteEvent> events = parseAll(ics, version, id, defaultZone);
        return events.isEmpty() ? Optional.empty() : Optional.of(events.getFirst());
    }

    private static List<RemoteEvent> parseAll(String ics, String version, String id, ZoneId defaultZone) {
        List<RemoteEvent> events = new ArrayList<>();
        Map<String, Property> current = null;
        int depth = 0;
        for (String line : unfold(ics)) {
            Property property = Property.parse(line);
            if (property == null) {
                continue;
            }
            if (property.name.equals("BEGIN")) {
                if (property.value.equalsIgnoreCase("VEVENT") && current == null) {
                    current = new HashMap<>();
                    depth = 0;
                } else if (current != null) {
                    // VEVENT 안의 VALARM 같은 하위 구성 요소. 그 안의 DESCRIPTION이 이벤트 것을 덮으면 안 된다.
                    depth++;
                }
                continue;
            }
            if (property.name.equals("END") && current != null) {
                if (depth > 0) {
                    depth--;
                } else if (property.value.equalsIgnoreCase("VEVENT")) {
                    try {
                        toEvent(current, version, id, defaultZone).ifPresent(events::add);
                    } catch (DateTimeException unreadable) {
                        // 날짜를 알아볼 수 없는 이벤트 하나 때문에 나머지 예약까지 못 가져오면 안 된다.
                    }
                    current = null;
                }
                continue;
            }
            if (current != null && depth == 0) {
                current.putIfAbsent(property.name, property);
            }
        }
        return events;
    }

    private static Optional<RemoteEvent> toEvent(
            Map<String, Property> properties, String version, String id, ZoneId defaultZone) {
        if (properties.containsKey("RECURRENCE-ID")) {
            return Optional.empty();
        }
        Property start = properties.get("DTSTART");
        if (start == null) {
            return Optional.empty();
        }
        boolean allDay = start.isDate();
        ZoneId zone = start.zone(defaultZone);
        OffsetDateTime startAt = start.dateTime(zone);
        OffsetDateTime endAt = end(properties, start, startAt, allDay, zone);

        String status = text(properties, "STATUS").orElse("");
        return Optional.of(new RemoteEvent(
                id,
                version,
                text(properties, "SUMMARY").orElse(""),
                text(properties, "DESCRIPTION").orElse(null),
                text(properties, "LOCATION").orElse(null),
                startAt,
                endAt,
                allDay,
                zone.getId(),
                status.equalsIgnoreCase("CANCELLED")));
    }

    /**
     * 종일 일정의 {@code DTEND}는 <b>다음 날 0시(배타)</b>다. 하루짜리면 끝을 비워 둔다 — 우리 모델에서
     * 끝이 없는 종일 일정은 그날 하루로 읽힌다. 끝도 기간도 없는 시각 일정은 길이 0이다.
     */
    private static OffsetDateTime end(
            Map<String, Property> properties, Property start, OffsetDateTime startAt, boolean allDay, ZoneId zone) {
        Property end = properties.get("DTEND");
        OffsetDateTime endAt;
        if (end != null) {
            endAt = end.dateTime(end.zone(zone));
        } else if (properties.containsKey("DURATION")) {
            endAt = startAt.plus(duration(properties.get("DURATION").value));
        } else {
            endAt = allDay ? startAt.plusDays(1) : startAt;
        }
        if (allDay && !endAt.isAfter(startAt.plusDays(1))) {
            return null;
        }
        return endAt.isBefore(startAt) ? startAt : endAt;
    }

    /** {@code P1D}·{@code PT1H30M}·{@code P1W} 꼴. 주 단위는 {@link Duration}이 읽지 못해 날로 바꾼다. */
    private static Duration duration(String value) {
        String normalized = value.strip().toUpperCase(Locale.ROOT);
        try {
            if (normalized.matches("[+-]?P\\d+W")) {
                long weeks = Long.parseLong(normalized.replaceAll("[^\\d]", ""));
                return Duration.ofDays(weeks * 7);
            }
            return Duration.parse(normalized);
        } catch (DateTimeParseException | NumberFormatException e) {
            return Duration.ZERO;
        }
    }

    private static Optional<String> text(Map<String, Property> properties, String name) {
        Property property = properties.get(name);
        if (property == null) {
            return Optional.empty();
        }
        String value = unescape(property.value).strip();
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /** TEXT 값의 이스케이프: {@code \n}·{@code \,}·{@code \;}·{@code \\}. */
    private static String unescape(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(++i);
                out.append(next == 'n' || next == 'N' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** 긴 줄은 줄바꿈 뒤 공백이나 탭 하나로 이어진다(RFC 5545 3.1). */
    private static List<String> unfold(String ics) {
        List<String> lines = new ArrayList<>();
        for (String raw : ics.split("\r\n|\n|\r")) {
            if (!raw.isEmpty() && (raw.charAt(0) == ' ' || raw.charAt(0) == '\t') && !lines.isEmpty()) {
                lines.set(lines.size() - 1, lines.getLast() + raw.substring(1));
            } else {
                lines.add(raw);
            }
        }
        return lines;
    }

    /** {@code NAME;PARAM=VALUE;...:value} 한 줄. 매개변수 값은 따옴표로 감쌀 수 있다. */
    private record Property(String name, Map<String, String> parameters, String value) {

        static Property parse(String line) {
            int colon = valueSeparator(line);
            if (colon < 0) {
                return null;
            }
            String[] head = line.substring(0, colon).split(";");
            Map<String, String> parameters = new HashMap<>();
            for (int i = 1; i < head.length; i++) {
                int equals = head[i].indexOf('=');
                if (equals > 0) {
                    parameters.put(
                            head[i].substring(0, equals).toUpperCase(Locale.ROOT),
                            head[i].substring(equals + 1).replace("\"", ""));
                }
            }
            return new Property(head[0].strip().toUpperCase(Locale.ROOT), parameters, line.substring(colon + 1));
        }

        /** 따옴표 안의 콜론(예: {@code TZID="GMT+09:00"})은 값의 시작이 아니다. */
        private static int valueSeparator(String line) {
            boolean quoted = false;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') {
                    quoted = !quoted;
                } else if (c == ':' && !quoted) {
                    return i;
                }
            }
            return -1;
        }

        boolean isDate() {
            return "DATE".equalsIgnoreCase(parameters.get("VALUE"))
                    || value.strip().length() == 8;
        }

        ZoneId zone(ZoneId fallback) {
            if (value.strip().endsWith("Z")) {
                return fallback;
            }
            String tzid = parameters.get("TZID");
            if (tzid == null) {
                return fallback;
            }
            try {
                return ZoneId.of(tzid.strip());
            } catch (DateTimeException e) {
                return fallback;
            }
        }

        /**
         * UTC로 적힌 시각도 결과는 {@code zone}의 오프셋으로 돌려준다. 순간은 같고, 일정의 시간대와 오프셋이
         * 어긋나 보이지 않게 한다.
         */
        OffsetDateTime dateTime(ZoneId zone) {
            String raw = value.strip();
            if (isDate()) {
                return LocalDate.parse(raw.substring(0, 8), DATE)
                        .atStartOfDay(zone)
                        .toOffsetDateTime();
            }
            if (raw.endsWith("Z")) {
                return LocalDateTime.parse(raw.substring(0, raw.length() - 1), DATE_TIME)
                        .atOffset(ZoneOffset.UTC)
                        .atZoneSameInstant(zone)
                        .toOffsetDateTime();
            }
            return LocalDateTime.parse(raw, DATE_TIME).atZone(zone).toOffsetDateTime();
        }
    }
}

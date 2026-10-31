package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 모델이 쓴 코스 한 줄({@code day|time|name|place}). 칸이 넷이면 자리 그대로 읽는다. 넷이 아니면 버리지 않고 생김새로 가른다 — 날짜 모양은 날,
 * 시각 모양은 때, 남은 글은 앞에서부터 이름·장소다. 실측 10-31: "|||안목 카페|"·"2026-11-07|||안목 카페|안목"처럼 칸 하나를 더 붙인 줄을 세 번
 * 거절당하고 여정을 만들지 못했다.
 */
record CourseStopLine(String day, String time, String name, String place) {
    static final String FORMAT = "day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; leave unknown parts empty";

    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern TIME = Pattern.compile("\\d{1,2}:\\d{2}");

    static CourseStopLine of(String line) {
        String[] parts = line.split("\\|", -1);
        if (parts.length == 4) {
            return new CourseStopLine(parts[0].strip(), parts[1].strip(), parts[2].strip(), parts[3].strip());
        }
        String day = "";
        String time = "";
        List<String> words = new ArrayList<>();
        for (String part : parts) {
            String text = part.strip();
            if (text.isEmpty()) {
                continue;
            }
            if (day.isEmpty() && DAY.matcher(text).matches()) {
                day = text;
            } else if (time.isEmpty() && TIME.matcher(text).matches()) {
                time = text;
            } else {
                words.add(text);
            }
        }
        String name = words.isEmpty() ? "" : words.getFirst();
        String place = words.size() < 2 ? "" : String.join(" ", words.subList(1, words.size()));
        return new CourseStopLine(day, time, name, place);
    }

    boolean hasName() {
        return !name.isEmpty();
    }

    /** 이름이 없으면 장소를 이름으로 쓴다. 둘 다 없으면 빈 글이다. */
    String title() {
        return name.isEmpty() ? place : name;
    }
}

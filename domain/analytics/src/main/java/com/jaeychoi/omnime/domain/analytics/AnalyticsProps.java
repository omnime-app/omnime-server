package com.jaeychoi.omnime.domain.analytics;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 이벤트 속성. <b>"무엇을 눌렀나"를 말하는 자리이지 내용을 나르는 자리가 아니다.</b>
 *
 * <p>여기가 개인정보가 새는 가장 쉬운 길이다. 일정 제목이나 메시지 본문을 속성에 실으면 그 순간
 * 분석 표가 사용자 콘텐츠 사본이 되고, 한 번 새면 되돌릴 수 없다. 그래서 <b>도메인이 직접 자른다</b> —
 * 클라이언트의 선의에 기대지 않는다. 클라이언트도 같은 규칙을 지키지만, 규칙을 지키는 쪽이 하나뿐이면
 * 그 하나가 바뀌는 날 조용히 무너진다.
 *
 * <p>자르는 방식은 <b>버리기가 아니라 다듬기</b>다. 규칙에 어긋나는 값은 그 값만 빼고 나머지는 남긴다.
 * 이벤트 한 건을 통째로 버리면 눌렸다는 사실 자체가 사라지는데, 그 사실이 속성보다 중요하다.
 */
public record AnalyticsProps(Map<String, Object> values) {

    /** 한 이벤트가 가질 수 있는 속성 수. 여섯 개를 쓰는 지금 기준으로 넉넉하다. */
    public static final int MAX_KEYS = 20;

    public static final int MAX_KEY_LENGTH = 64;

    /** 문자열 값의 상한. 갈래 이름이나 출처 종류를 담는 자리라 이보다 길 이유가 없다. */
    public static final int MAX_STRING_LENGTH = 200;

    public AnalyticsProps {
        values = sanitized(values);
    }

    public static AnalyticsProps empty() {
        return new AnalyticsProps(Map.of());
    }

    /**
     * 문자열·정수·실수·불리언만 남긴다. 배열이나 중첩 객체를 허용하면 언젠가 일정 하나가 통째로
     * 실려 나간다 — 중첩을 열어 두는 것과 내용 반출을 막는 것은 함께 갈 수 없다.
     */
    private static Map<String, Object> sanitized(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> kept = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            if (kept.size() >= MAX_KEYS) {
                break;
            }
            String key = entry.getKey();
            if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
                continue;
            }
            Object value = scalar(entry.getValue());
            if (value != null) {
                kept.put(key, value);
            }
        }
        return Map.copyOf(kept);
    }

    private static Object scalar(Object value) {
        if (value == null) {
            return null;
        }
        return switch (value) {
            case String s -> s.length() > MAX_STRING_LENGTH ? s.substring(0, MAX_STRING_LENGTH) : s;
            case Boolean b -> b;
            case Integer i -> i;
            case Long l -> l;
            case Double d -> d;
            case Float f -> f.doubleValue();
            case Short s -> s.intValue();
            default -> null;
        };
    }
}

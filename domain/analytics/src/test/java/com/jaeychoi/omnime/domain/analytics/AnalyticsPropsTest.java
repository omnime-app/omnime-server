package com.jaeychoi.omnime.domain.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>속성은 "무엇을 눌렀나"를 말하는 자리이지 내용을 나르는 자리가 아니다.</b>
 *
 * <p>여기가 개인정보가 새는 가장 쉬운 길이다. 클라이언트도 같은 규칙을 지키지만, 규칙을 지키는 쪽이
 * 하나뿐이면 그 하나가 바뀌는 날 조용히 무너진다.
 */
class AnalyticsPropsTest {

    @Test
    @DisplayName("문자열·숫자·불리언만 남기고 중첩은 버린다")
    void keepsOnlyScalarsSoNothingCanRideAlongInside() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("action", "camera");
        raw.put("count", 3);
        raw.put("bulk", true);
        raw.put("ratio", 0.5);
        raw.put("schedule", Map.of("title", "팀 회의", "place", "강남역"));
        raw.put("titles", List.of("팀 회의"));

        Map<String, Object> kept = new AnalyticsProps(raw).values();

        assertThat(kept).containsOnlyKeys("action", "count", "bulk", "ratio");
    }

    @Test
    @DisplayName("긴 문자열은 버리지 않고 자른다")
    void clipsLongStringsInsteadOfDroppingTheEvent() {
        String tooLong = "가".repeat(AnalyticsProps.MAX_STRING_LENGTH + 50);

        Map<String, Object> kept = new AnalyticsProps(Map.of("source", tooLong)).values();

        assertThat((String) kept.get("source")).hasSize(AnalyticsProps.MAX_STRING_LENGTH);
    }

    /**
     * 규칙에 어긋나는 값은 그 값만 빼고 나머지는 남긴다. 이벤트 한 건을 통째로 버리면 눌렸다는 사실
     * 자체가 사라지는데, 그 사실이 속성보다 중요하다.
     */
    @Test
    @DisplayName("못 쓰는 값 하나가 나머지 속성을 데려가지 않는다")
    void oneBadValueDoesNotTakeTheRestWithIt() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("action", "camera");
        raw.put("payload", Map.of("secret", "값"));

        assertThat(new AnalyticsProps(raw).values()).containsExactly(Map.entry("action", "camera"));
    }

    @Test
    @DisplayName("키가 너무 많으면 앞에서부터만 받는다")
    void stopsAtTheKeyLimit() {
        Map<String, Object> raw = new LinkedHashMap<>();
        for (int i = 0; i < AnalyticsProps.MAX_KEYS + 10; i++) {
            raw.put("k" + i, i);
        }

        assertThat(new AnalyticsProps(raw).values()).hasSize(AnalyticsProps.MAX_KEYS);
    }

    @Test
    @DisplayName("null이거나 비어 있어도 터지지 않는다")
    void survivesNothingAtAll() {
        assertThat(new AnalyticsProps(null).values()).isEmpty();
        assertThat(AnalyticsProps.empty().values()).isEmpty();
    }
}

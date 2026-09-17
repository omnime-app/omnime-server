package com.jaeychoi.omnime.domain.admin.metrics;

import java.util.Locale;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter.InvalidEventFilterException;

/**
 * 퍼널을 세는 방식.
 *
 * <ul>
 *   <li>{@code INDEPENDENT} — 단계마다 기간 안에 그 이벤트를 보낸 사람을 따로 센다. 앞 단계를 거쳤는지
 *       묻지 않으므로 뒤 단계가 앞 단계보다 클 수 있다. 계측 전 빌드의 사용자가 섞여도 숫자가 나온다.
 *   <li>{@code SAME_SESSION} — 한 세션 안에서 앞 단계를 거친 <b>뒤에</b> 이 단계를 한 사람만 센다.
 *       언제나 좁아지므로 차이가 곧 이탈이다. {@code session_id}가 없는 이벤트는 세지 않는다.
 * </ul>
 */
public enum FunnelMode {
    INDEPENDENT,
    SAME_SESSION;

    /** 비어 있으면 기존 방식({@code INDEPENDENT})이다. 대소문자와 {@code -}/{@code _}를 가리지 않는다. */
    public static FunnelMode parse(String value) {
        if (value == null || value.isBlank()) {
            return INDEPENDENT;
        }
        try {
            return valueOf(value.trim().replace('-', '_').toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidEventFilterException("mode must be one of independent, same_session");
        }
    }
}

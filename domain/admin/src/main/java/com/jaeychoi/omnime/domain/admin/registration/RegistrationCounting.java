package com.jaeychoi.omnime.domain.admin.registration;

import java.time.Duration;
import java.util.Locale;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter.InvalidEventFilterException;

/**
 * "AI로 등록" 퍼널에서 <b>앞 단계 뒤 얼마 안에 온 것을 다음 단계로 치는지</b>(쿼리 {@code window}).
 *
 * <ul>
 *   <li>{@code session} — <b>한 번 쓸 때</b>. AI 화면을 연 때({@code conversation_opened})부터 {@link #span()}(30분) 안에 보낸 요청만
 *       그 방문의 요청으로 센다. 서버의 요청 기록에는 앱 세션 id가 없어서, 화면을 열고 한 번 쓰는 시간을 30분으로 잡아 잇는다.
 *   <li>{@code 7d} — <b>7일 안</b>. 그 사람이 기간 안에 (그 들어온 곳으로) AI 화면을 처음 연 때부터 7일 안에 보낸 요청을 센다.
 *       기간 끝을 넘은 요청도 센다 — 기간은 누가 방문했는지를 고르는 데만 쓴다.
 * </ul>
 *
 * <p>③ 일정 발견·④ 캘린더 등록은 두 방식 모두 ②에서 이어진 <b>그 요청들</b>의 결과다(시간을 다시 재지 않는다). ⑤ 다시 사용은
 * 두 방식 모두 ②의 첫 요청 뒤 7일 안의 다른 요청이다.
 */
public enum RegistrationCounting {
    SESSION("session", Duration.ofMinutes(30)),
    SEVEN_DAYS("7d", Duration.ofDays(7));

    private final String key;
    private final Duration span;

    RegistrationCounting(String key, Duration span) {
        this.key = key;
        this.span = span;
    }

    /** 비어 있으면 {@link #SESSION}이다. 대소문자를 가리지 않는다. */
    public static RegistrationCounting parse(String value) {
        if (value == null || value.isBlank()) {
            return SESSION;
        }
        String normalized = value.strip().toLowerCase(Locale.ROOT);
        for (RegistrationCounting counting : values()) {
            if (counting.key.equals(normalized)) {
                return counting;
            }
        }
        throw new InvalidEventFilterException("window must be one of session, 7d");
    }

    /** 쿼리와 응답에 쓰는 이름({@code session}·{@code 7d}). */
    public String key() {
        return key;
    }

    /** 앞 단계에서 다음 단계까지 기다려 주는 시간. */
    public Duration span() {
        return span;
    }
}

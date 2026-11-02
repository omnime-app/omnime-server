package com.jaeychoi.omnime.domain.admin.registration;

/**
 * AI 화면으로 들어온 곳({@code conversation_opened.entry}) 하나의 방문과 요청.
 *
 * <ul>
 *   <li>{@code visits} — 기간 안 그 들어온 곳의 {@code conversation_opened} 이벤트 수.
 *   <li>{@code visitors} — 그 이벤트를 보낸 사람 수.
 *   <li>{@code requesters} — 그 방문자 가운데 세는 방식({@link RegistrationCounting})대로 그 방문에 이어 사용자가 보낸 요청이 있는
 *       사람 수.
 *   <li>{@code requestRate} — {@code requesters / visitors}. 방문자가 0이면 0이다.
 * </ul>
 */
public record EntryConversion(String entry, long visits, long visitors, long requesters, double requestRate) {

    public static EntryConversion of(String entry, long visits, long visitors, long requesters) {
        return new EntryConversion(
                entry, visits, visitors, requesters, visitors == 0 ? 0d : (double) requesters / visitors);
    }
}

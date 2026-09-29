package com.jaeychoi.omnime.domain.admin.registration;

/**
 * 직접 등록에서 만들기 화면으로 들어온 곳 하나. 둘 다 앱 이벤트다.
 *
 * <ul>
 *   <li>{@code opens}·{@code openers} — {@code event_form_opened}(그 {@code entry}) 수와 사람 수.
 *   <li>{@code saves}·{@code savers} — {@code manual_event_created}(그 {@code entry}) 수와 사람 수. 서버의 일정 기록에는 들어온
 *       곳이 없어 저장 쪽도 앱 이벤트로 가른다.
 *   <li>{@code saveRate} — {@code saves / opens}. 열기가 0이면 0이다.
 * </ul>
 */
public record ManualEntry(String entry, long opens, long openers, long saves, long savers, double saveRate) {

    public static ManualEntry of(String entry, long opens, long openers, long saves, long savers) {
        return new ManualEntry(entry, opens, openers, saves, savers, opens == 0 ? 0d : (double) saves / opens);
    }
}

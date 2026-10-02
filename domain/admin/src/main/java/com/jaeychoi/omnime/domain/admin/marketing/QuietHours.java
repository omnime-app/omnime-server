package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * 광고성 푸시를 보내지 않는 시간. 오후 9시부터 다음 날 오전 8시까지다.
 *
 * <p>정보통신망법은 이 시간의 광고성 정보 전송에 <b>별도 동의</b>를 요구한다. 그 동의를 받지 않기로 했으므로
 * (2026-10-02 결정 Q1) 이 시간에는 아예 보내지 않는다. 판정은 두 겹이다.
 *
 * <ul>
 *   <li><b>보내는 쪽</b> — 운영 시간대(Asia/Seoul)가 야간이면 보내기 자체를 막는다. 화면의 버튼이 잠기는 기준이다.
 *   <li><b>받는 쪽</b> — 받는 사람 자신의 시간대가 야간이면 그 사람을 뺀다. 해외에 있는 사람에게 한낮의 서울 기준으로
 *       보내면 그 사람에게는 새벽이다.
 * </ul>
 *
 * <p>시간대를 읽을 수 없는 사람은 <b>야간으로 본다.</b> 그 사람의 지금 시각을 모르면 보내도 되는지도 모르는 것이고,
 * 모를 때 보내는 쪽으로 기울면 위반이 될 수 있다.
 */
public record QuietHours(LocalTime start, LocalTime end, ZoneId operatorZone) {

    public static final QuietHours STANDARD =
            new QuietHours(LocalTime.of(21, 0), LocalTime.of(8, 0), ZoneId.of("Asia/Seoul"));

    /** 운영 시간대 기준으로 지금 보내도 되는지. */
    public boolean sendableAt(Instant now) {
        return !isQuietAt(now, operatorZone);
    }

    /** 그 사람의 시간대로 지금이 야간인지. 읽을 수 없는 시간대는 야간이다. */
    public boolean isQuietFor(Instant now, String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return true;
        }
        try {
            return isQuietAt(now, ZoneId.of(timezone));
        } catch (DateTimeException unreadable) {
            return true;
        }
    }

    /** 시작 시각은 야간에 들고 끝 시각은 들지 않는다 — 21:00은 막히고 08:00은 열린다. 자정을 넘는 구간이다. */
    boolean isQuietAt(Instant now, ZoneId zone) {
        LocalTime local = now.atZone(zone).toLocalTime();
        return !local.isBefore(start) || local.isBefore(end);
    }
}

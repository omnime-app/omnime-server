package com.jaeychoi.omnime.domain.notification;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * 무엇을 알림 <b>한 통</b>으로 볼지.
 *
 * <p>이 값이 같으면 같은 알림이고, {@link PushDeliveryLedger}가 두 번째부터 막는다. 그러니 <b>원장이
 * 막을 수 있는 것은 정확히 이 문자열이 같을 때뿐이다</b> — 키를 만드는 쪽이 흔들리면 원장은 아무것도
 * 하지 못한다.
 *
 * <p>그래서 {@code String}이 아니라 타입이다. 트리거마다 손으로 이어 붙이면 구분자가 밑줄이 되거나
 * 시각이 로컬 시각으로 들어가는데, 둘 다 컴파일되고 둘 다 돌며 다른 점은 <b>같은 알림이 다른 키가
 * 되어 두 번 나가는 것</b>뿐이다.
 *
 * <p>시각은 언제나 초 단위로 자른 UTC다. 마이크로초가 붙어 있는 DB 값과 오프셋이 다른 표현이 같은
 * 순간을 가리키면서도 다른 문자열이 되는 것을 막는다.
 *
 * <p>갈래 접두사를 붙이는 이유는 원장의 키가 사용자당 하나의 이름 공간이기 때문이다. 접두사가 없으면
 * 서로 다른 갈래가 우연히 같은 이름을 만들 때 한쪽이 통째로 막힌다.
 */
public record NotificationKey(String value) {

    private static final String SEPARATOR = ":";

    public NotificationKey {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Notification key must not be blank");
        }
    }

    /**
     * 일정 알림 한 통.
     *
     * <p>{@code occurrenceAt}은 그 회차가 <b>시작하는</b> 시각이다. 울리는 시각이 아니라 시작 시각인
     * 이유는 미리 알림이 여럿일 때 같은 회차를 가리켜야 하기 때문이고, 몇 분 전인지는 뒤에 따로 붙는다.
     *
     * <p>회차가 키에 들어가야 매일 반복하는 일정의 내일 것이 정상적으로 나간다. 분이 들어가야 "1시간
     * 전"을 보낸 뒤 "10분 전"이 막히지 않는다.
     */
    public static NotificationKey eventReminder(UUID scheduleId, Instant occurrenceAt, int minutesBefore) {
        return new NotificationKey(String.join(
                SEPARATOR,
                NotificationCategory.EVENT_REMINDER.name().toLowerCase(),
                scheduleId.toString(),
                utcSeconds(occurrenceAt),
                Integer.toString(minutesBefore)));
    }

    private static String utcSeconds(Instant moment) {
        return DateTimeFormatter.ISO_INSTANT.format(moment.truncatedTo(ChronoUnit.SECONDS));
    }
}

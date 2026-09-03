package com.jaeychoi.omnime.infrastructure.observability;

import java.time.Clock;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 몇 통까지 슬랙으로 내보낼지 정한다. 이 장치가 없으면 알림 기능이 스스로 사고를 만든다 — 워커
 * 루프가 백오프하며 실패를 반복하면 같은 에러가 초당 수백 번 나고, 그대로 흘리면 채널은 읽을 수
 * 없게 되고 웹훅은 슬랙 rate limit에 걸려 정작 다른 에러까지 함께 막힌다.
 *
 * <p><b>고른 방식은 지문별 냉각(cooldown)이다.</b> 시간창당 총량만 제한하는 방식과 견주었을 때
 * 이쪽이 나은 이유는, 이 서버에서 실제로 일어나는 폭주가 <i>같은</i> 에러의 반복이기 때문이다.
 * 총량만 자르면 시끄러운 에러 하나가 창의 몫을 다 먹고, 그 사이 처음 나타난 <i>다른</i> 에러가
 * 조용히 버려진다 — 알림이 가장 필요한 순간에 가장 새로운 소식을 잃는 셈이다. 지문으로 나누면
 * 반복되는 것만 눌리고 새 에러는 즉시 나간다.
 *
 * <p>총량 제한을 아예 버리지는 않는다. 서로 다른 에러가 한꺼번에 수십 종 쏟아지는 경우(배포 직후
 * 설정이 어긋났을 때가 그렇다)에는 지문이 전부 달라 냉각이 하나도 걸리지 않는다. 그래서 분당 상한을
 * 마지막 방벽으로 둔다. 앞의 것이 규칙이고 뒤의 것은 천장이다.
 *
 * <p>눌린 건수는 세어 두었다가 냉각이 풀린 뒤 다음 알림에 함께 실어 보낸다. 눌렸다는 사실까지
 * 지워 버리면 "한 번 났다"와 "이천 번 났다"가 같은 알림이 되고, 그 둘은 전혀 다른 사건이다.
 */
final class AlertThrottle {

    /**
     * 지문을 기억해 두는 한도. 지문마다 항목이 하나씩 생기므로 상한이 없으면 메시지가 조금씩 다른
     * 에러가 쏟아질 때 이 표가 힙을 먹는다. 넘으면 냉각이 이미 끝난 항목부터 버린다.
     */
    private static final int MAX_TRACKED_FINGERPRINTS = 500;

    private static final Duration BURST_WINDOW = Duration.ofMinutes(1);

    private final Duration suppressionWindow;
    private final int maxPerBurstWindow;
    private final Clock clock;
    private final Map<String, Occurrence> occurrences = new ConcurrentHashMap<>();
    private volatile long burstWindowStartedAt;
    private final AtomicInteger sentInBurstWindow = new AtomicInteger();

    AlertThrottle(Duration suppressionWindow, int maxPerBurstWindow, Clock clock) {
        this.suppressionWindow = suppressionWindow;
        this.maxPerBurstWindow = maxPerBurstWindow;
        this.clock = clock;
        this.burstWindowStartedAt = clock.millis();
    }

    /**
     * @param fingerprint 같은 사건으로 볼 에러를 가리키는 키
     * @return 내보낼지 여부와, 내보낸다면 지난번 이후 눌려 있던 건수
     */
    Verdict admit(String fingerprint) {
        long now = clock.millis();
        Occurrence occurrence = occurrences.computeIfAbsent(fingerprint, key -> new Occurrence());

        synchronized (occurrence) {
            if (occurrence.lastSentAt != 0 && now - occurrence.lastSentAt < suppressionWindow.toMillis()) {
                occurrence.suppressed++;
                return Verdict.blocked();
            }
            if (!admitToBurstWindow(now)) {
                occurrence.suppressed++;
                return Verdict.blocked();
            }
            int suppressed = occurrence.suppressed;
            occurrence.suppressed = 0;
            occurrence.lastSentAt = now;
            pruneIfCrowded(now);
            return new Verdict(true, suppressed);
        }
    }

    private synchronized boolean admitToBurstWindow(long now) {
        if (now - burstWindowStartedAt >= BURST_WINDOW.toMillis()) {
            burstWindowStartedAt = now;
            sentInBurstWindow.set(0);
        }
        return sentInBurstWindow.incrementAndGet() <= maxPerBurstWindow;
    }

    private void pruneIfCrowded(long now) {
        if (occurrences.size() <= MAX_TRACKED_FINGERPRINTS) {
            return;
        }
        Iterator<Map.Entry<String, Occurrence>> entries = occurrences.entrySet().iterator();
        while (entries.hasNext()) {
            Occurrence occurrence = entries.next().getValue();
            if (now - occurrence.lastSentAt >= suppressionWindow.toMillis() && occurrence.suppressed == 0) {
                entries.remove();
            }
        }
    }

    record Verdict(boolean allowed, int suppressed) {

        private static Verdict blocked() {
            return new Verdict(false, 0);
        }
    }

    private static final class Occurrence {
        private long lastSentAt;
        private int suppressed;
    }
}

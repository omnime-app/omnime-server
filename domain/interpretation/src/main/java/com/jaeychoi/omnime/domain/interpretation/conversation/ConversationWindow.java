package com.jaeychoi.omnime.domain.interpretation.conversation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;

import lombok.RequiredArgsConstructor;

/**
 * <b>지금의 AI 대화가 어디서 시작하는지.</b> 대화 화면과, 대화의 앞 턴을 읽는 자리가 같은 경계를 써야 하므로 여기 한 곳에서 정한다.
 *
 * <p>기본은 사용자 시간대의 오늘 0시다. 다만 <b>자정을 넘겨 이어지는 대화는 한 대화다</b>(2026-09-28 결정) — 23:50에 보낸 말에
 * 00:05에 덧붙였는데 0시에서 자르면 앞의 말이 화면에서 사라진다. 그래서 0시 앞으로 늘린다.
 *
 * <ol>
 *   <li>시작은 오늘 0시, 기준점은 오늘의 첫 턴이 만들어진 때다. 오늘 턴이 없으면 지금이다.
 *   <li>0시 앞의 가장 늦은 턴이 기준점에서 {@code continuationGap}(설정, 기본 1시간) 안이면 그 턴까지 대화다 — 시작과 기준점을 그
 *       턴으로 옮기고 그 앞의 턴을 같은 식으로 본다. 간격이 그 이상이면 멈춘다.
 *   <li><b>어제 0시보다 앞으로는 늘리지 않는다.</b> 밤새 이어진 사슬이라도 대화는 어제 안에서 시작한다.
 * </ol>
 *
 * <p>부를 때마다 새로 잰다. 조회는 한 번이다 — 어제 0시 이후 턴의 만든 때만 오래된 것부터 읽어(하루 남짓의 시각 몇십 개) 메모리에서
 * 거꾸로 걷는다. 한 걸음마다 "그 앞의 가장 늦은 턴"을 묻는 것보다 조회 수가 고정이라 낫고, 3번이 읽는 범위를 그대로 막는다.
 */
@RequiredArgsConstructor
public class ConversationWindow {

    private final InterpretationJobRepository jobs;
    private final UserTimezoneResolver timezones;
    private final Clock clock;

    /** 앞의 턴과 이만큼 떨어지면 다른 대화다. 0시 앞으로 늘릴 때만 본다 — 0시 뒤의 턴은 간격과 무관하게 오늘의 대화다. */
    private final Duration continuationGap;

    /** 지금의 대화가 시작하는 때. 이때 이후에 만든 턴({@link InterpretationJob#inConversation})이 지금의 대화다. */
    public Instant startOf(UUID userId) {
        ZoneId zone = timezones.timezoneOf(userId);
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, zone);
        Instant midnight = today.atStartOfDay(zone).toInstant();
        List<Instant> times = jobs.findConversationTimes(
                userId, today.minusDays(1).atStartOfDay(zone).toInstant());

        Instant anchor = times.stream()
                .filter(createdAt -> !createdAt.isBefore(midnight))
                .findFirst()
                .orElse(now);
        Instant start = midnight;
        for (Instant earlier : times.stream()
                .filter(createdAt -> createdAt.isBefore(midnight))
                .toList()
                .reversed()) {
            if (Duration.between(earlier, anchor).compareTo(continuationGap) >= 0) {
                break;
            }
            start = earlier;
            anchor = earlier;
        }
        return start;
    }
}

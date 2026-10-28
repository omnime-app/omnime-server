package com.jaeychoi.omnime.domain.support.investigate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.decide.Operators;
import com.jaeychoi.omnime.domain.support.ops.CaseViews;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;

import lombok.RequiredArgsConstructor;

/**
 * 서버 에러 알림의 [조사]. 누른 사람이 운영자일 때만, 같은 에러(지문)는 한 시간에 한 번만 조사한다. 결과는 그 알림 아래 스레드에 —
 * 사용자가 없는 일이라 보낼 말이 없다. 근거 번호를 맞춰 본 것만 올린다(추론하지 않는다).
 */
@RequiredArgsConstructor
public class InvestigateAlert {

    static final Duration ONCE_PER = Duration.ofHours(1);

    private final Operators operators;
    private final AlertInvestigator investigator;
    private final EvidenceCheck check;
    private final CaseViews views;
    private final OpsChannel channel;
    private final Clock clock;

    private final Map<String, Instant> recent = new ConcurrentHashMap<>();

    /** @return 누른 사람에게만 보일 한 줄 */
    public String investigate(OpsInbound.AlertPressed pressed) {
        Optional<Operator> operator =
                operators.findByChannelUser(pressed.channelUserRef()).filter(Operator::canOperate);
        if (operator.isEmpty()) {
            return "버튼을 누를 권한이 없어요. 콘솔에서 운영자 짝을 맺어 주세요.";
        }
        Instant now = clock.instant();
        Instant last = recent.get(pressed.alert().fingerprint());
        if (last != null && last.isAfter(now.minus(ONCE_PER))) {
            return "이 에러는 방금 조사했어요. 알림 아래 스레드를 봐 주세요.";
        }
        recent.put(pressed.alert().fingerprint(), now);
        Investigation result;
        try {
            result =
                    investigator.investigate(pressed.alert()).map(check::verify).orElseGet(InvestigateAlert::nothing);
        } catch (RuntimeException failure) {
            result = nothing();
        }
        channel.thread(pressed.messageRef(), views.investigation(result));
        return result.outcome() == Investigation.Outcome.CONFIRMED
                ? "조사 결과를 알림 아래 스레드에 올렸어요."
                : "근거가 모자라 결론을 내리지 않았어요. 모은 것을 스레드에 올렸어요.";
    }

    private static Investigation nothing() {
        return new Investigation(
                Investigation.Outcome.INCONCLUSIVE,
                java.util.List.of(),
                java.util.List.of("조사하지 못했어요"),
                java.util.List.of(),
                0,
                UserGuidance.NONE);
    }
}

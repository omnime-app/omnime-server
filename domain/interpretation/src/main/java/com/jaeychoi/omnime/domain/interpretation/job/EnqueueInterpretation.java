package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.support.common.AfterCommit;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 해석할 입력을 잡으로 남기고 대기열에 싣는다. 여기까지가 요청 안에서 하는 일의 전부다.
 *
 * <p><b>먼저 저장하고 그다음 싣는다.</b> 순서를 뒤집으면 워커가 아직 존재하지 않는 잡을 꺼낸다.
 * 반대로 저장 뒤 발행이 실패하면 {@code PENDING}으로 남고 복구 스윕이 다시 싣는다 — 그래서 이 순서만
 * 유실이 없다.
 */
@RequiredArgsConstructor
public class EnqueueInterpretation {

    private final InterpretationJobRepository jobs;
    private final InterpretationJobQueue queue;
    private final AfterCommit afterCommit;

    /**
     * 한 달에 만들 수 있는 잡 수. <b>연동에서 흘러들어온 것도 함께 센다</b> — 무엇을 세느냐가 아니라
     * 모델을 몇 번 부르느냐가 비용이기 때문이다.
     *
     * <p>그래서 <b>단톡방을 여럿 물린 사용자는 앱을 열지 않아도 한도가 찬다.</b> 비용과는 맞지만
     * 사용자가 보기에는 "아무것도 안 했는데 다 썼다"가 될 수 있다. 사용자가 보낸 것과 흘러들어온 것을
     * 갈라 세게 된다면 {@code InterpretationSource.userSubmittedValues()}가 그 축이다.
     */
    private final int monthlyLimit;

    /** 달의 경계는 사용자의 시간대에서 센다. "이번 달"은 사용자가 보는 달이어야 한다. */
    private final UserTimezoneResolver timezones;

    private final Clock clock;

    /** 사용자가 스스로 보낸 입력. 앱 안에서 쓴 것과 공유 시트로 보낸 것을 함께 받는다. */
    public InterpretationJob enqueueUserSubmitted(
            UUID userId, InterpretationEntryPoint entryPoint, String text, List<String> objectKeys) {
        requireRemainingQuota(userId);
        InterpretationJob job =
                jobs.save(InterpretationJob.userSubmitted(userId, entryPoint, text, objectKeys, clock.instant()));
        afterCommit.run(() -> queue.enqueue(job.id()));
        return job;
    }

    /**
     * 연동한 메신저에서 받아 둔 메시지 하나. 이미 그 메시지로 만든 잡이 있으면 빈 값이다 — 제공자의
     * 재전송이 같은 메시지를 두 번 해석하게 두지 않는다.
     */
    public Optional<InterpretationJob> enqueueReceivedMessage(
            UUID userId, String providerKey, String text, UUID sourceMessageId) {
        requireRemainingQuota(userId);
        Optional<InterpretationJob> job = jobs.saveIfAbsent(
                InterpretationJob.fromReceivedMessage(userId, providerKey, text, sourceMessageId, clock.instant()));
        job.ifPresent(saved -> afterCommit.run(() -> queue.enqueue(saved.id())));
        return job;
    }

    /**
     * <b>세는 것은 잡이지 성공한 해석이 아니다.</b> 실패한 해석도 모델을 부른 뒤에 실패하므로 비용은
     * 이미 나갔고, 성공한 것만 세면 실패를 반복해 상한을 우회할 수 있다.
     *
     * <p>세고 나서 저장하는 사이에 다른 요청이 끼어들 수 있다. 그 창에서 한두 건이 더 통과할 수는
     * 있지만, 상한은 <b>대략 그만큼</b>을 뜻하지 정확히 그만큼을 뜻하지 않는다 — 여기서 잠금을 걸어
     * 요청을 줄 세울 이유가 없다.
     */
    private void requireRemainingQuota(UUID userId) {
        ZoneId timezone = timezones.timezoneOf(userId);
        Instant monthStart = YearMonth.now(clock.withZone(timezone))
                .atDay(1)
                .atStartOfDay(timezone)
                .toInstant();
        long used = jobs.countByUserSince(userId, monthStart);
        if (used >= monthlyLimit) {
            throw new PlanLimitExceededException(
                    PlanLimit.MONTHLY_INTERPRETATION_LIMIT, "이번 달 AI 일정 변환을 " + monthlyLimit + "번 모두 썼어요");
        }
    }
}

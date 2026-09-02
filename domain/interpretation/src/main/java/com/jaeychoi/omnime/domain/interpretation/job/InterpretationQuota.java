package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;

import lombok.RequiredArgsConstructor;

/**
 * 이번 달 AI 일정 변환을 더 할 수 있는지 본다.
 *
 * <p><b>모델을 새로 부르는 자리마다 이것을 지나야 한다.</b> 처음에는 {@link EnqueueInterpretation}
 * 안에만 있었는데, {@link RetryInterpretationJob}이 잡을 직접 저장하는 바람에 <b>재시도가 상한을
 * 지나치고 있었다</b> — 만들어진 잡은 세어지므로 다음 달 한도는 먹으면서 이번 달 상한은 통과하는
 * 이상한 상태였다. 검사를 값으로 빼면 새 경로가 생겨도 이 타입을 받는 것으로 드러난다.
 *
 * <p><b>세는 것은 잡이지 성공한 해석이 아니다.</b> 실패한 해석도 모델을 부른 뒤에 실패하므로 비용은
 * 이미 나갔고, 성공만 세면 실패를 반복해 상한을 우회할 수 있다.
 *
 * <p><b>연동에서 흘러들어온 것은 세지 않고 막지도 않는다.</b> 사용자가 누른 것이 아니기 때문이다 —
 * 단톡방에 메시지가 왔다는 이유로 한도가 줄면 앱을 열지도 않은 사람이 "다 썼다"를 만난다. 그쪽 비용은
 * 사용자 한도가 아니라 별도의 가드로 다뤄야 한다.
 *
 * <p><b>워커 안의 재시도는 세지 않는다.</b> 그쪽은 같은 잡 행을 되돌려 다시 싣는 것이라 행이 늘지
 * 않는다 — 우리 쪽 실패로 사용자의 한도를 깎지 않는다는 뜻이고, 그것이 맞다.
 */
@RequiredArgsConstructor
public class InterpretationQuota {

    private final InterpretationJobRepository jobs;

    /**
     * 한도를 세는 구간. <b>사람마다 다를 수 있다</b> — 지금은 모두가 달력의 달을 보지만, 구독이
     * 들어오면 구간은 결제일에 걸린다. 여기서 그 차이를 알 필요가 없다는 것이 요점이다.
     */
    private final QuotaPeriods periods;

    private final int monthlyLimit;

    /**
     * 세고 나서 저장하는 사이에 다른 요청이 끼어들 수 있다. 그 창에서 한두 건이 더 통과할 수는
     * 있지만, 상한은 <b>대략 그만큼</b>을 뜻하지 정확히 그만큼을 뜻하지 않는다 — 여기서 잠금을 걸어
     * 요청을 줄 세울 이유가 없다.
     */
    /** 붙잡아 두는 쪽은 예외가 아니라 이 값으로 갈린다 — 던지고 나면 잡을 남길 수 없다. */
    public boolean hasRemaining(UUID userId) {
        return used(userId) < monthlyLimit;
    }

    public void requireRemaining(UUID userId) {
        if (!hasRemaining(userId)) {
            throw new PlanLimitExceededException(PlanLimit.MONTHLY_INTERPRETATION_LIMIT, exhaustedMessage());
        }
    }

    /**
     * 다 썼다고 말할 때 쓰는 문장.
     *
     * <p><b>숫자를 넣지 않는다.</b> "60번 모두 썼어요"는 사용자가 세고 있었다는 전제를 깔고, 세지
     * 않던 사람에게는 자기가 놓친 무언가를 들이미는 말로 읽힌다. 몇 번 남았는지는 사용량 화면에서
     * 찾아볼 수 있고, 막힌 그 순간에 필요한 것은 지금 무엇을 할 수 있는지다.
     *
     * <p>그래도 앱이 아니라 서버가 준다. 402의 문장을 쓰는 곳이 하나여야 상한이 늘거나 요금제가
     * 갈릴 때 화면마다 다른 말을 하지 않는다.
     */
    public String exhaustedMessage() {
        return "이번 달 AI 일정 변환을 모두 사용했어요";
    }

    /** 화면이 "52 / 60"을 그릴 때 쓰는 값. 막는 판정과 같은 셈이어야 두 숫자가 어긋나지 않는다. */
    public long used(UUID userId) {
        QuotaPeriod period = periods.of(userId);
        return jobs.countChargedWithin(userId, period.startsAt(), period.resetsAt());
    }

    public int limit() {
        return monthlyLimit;
    }

    /**
     * 한도가 다시 차는 시각. <b>세는 구간과 같은 곳에서 나온다</b> — 시작과 끝을 따로 계산하면
     * 앵커가 사람마다 달라지는 날 한쪽만 고쳐 어긋나고, 사용자는 "초기화됐다고 했는데 여전히
     * 막힘"을 만난다.
     *
     * <p>앱이 스스로 만들지 않게 하려고 서버가 준다. 기기 시간대는 계정 시간대와 다를 수 있고,
     * 구간이 결제일에 걸리는 날 앱이 만든 "다음 달 1일"은 아예 다른 날이 된다.
     */
    public Instant resetsAt(UUID userId) {
        return periods.of(userId).resetsAt();
    }
}

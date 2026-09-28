package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudgets;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.QuotaPeriod;
import com.jaeychoi.omnime.support.common.QuotaPeriods;
import com.jaeychoi.omnime.support.common.UserLimit;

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

    /** 한 구간에 일으킬 수 있는 해석 수. <b>요금제마다 다르다</b> — 무료와 구독자가 다른 값을 본다. */
    private final UserLimit monthlyLimit;
    /**
     * 한 달 AI 비용 예산. <b>사용자가 보낸 요청에는 걸지 않는다</b> — 횟수가 남아 있으면 예산과 상관없이 쓸 수 있다는 것이
     * 요금제의 약속이다(2026-09-28 결정). 예산은 사용자가 누르지 않은 호출(메신저 자동 분석)만 거른다.
     */
    private final AiCostBudgets budgets;

    public InterpretationQuota(InterpretationJobRepository jobs, QuotaPeriods periods, UserLimit monthlyLimit) {
        this(jobs, periods, monthlyLimit, AiCostBudgets.unlimited());
    }

    /** 모두에게 같은 상한. 요금제를 모르는 자리(테스트)에서 쓴다. */
    public InterpretationQuota(InterpretationJobRepository jobs, QuotaPeriods periods, int monthlyLimit) {
        this(jobs, periods, UserLimit.fixed(monthlyLimit), AiCostBudgets.unlimited());
    }

    /**
     * 남았는지만 본다. <b>이것으로 막지 않는다</b> — 세고 나서 저장하기까지 다른 요청이 끼어들 수
     * 있고, 그 창에서 통과하는 양은 부르는 쪽의 스레드 수만큼이다. 화면이 "52 / 60"을 그릴 때처럼
     * 값을 <b>보여 주는</b> 자리에 쓴다.
     *
     * <p>한때 이 창을 "한두 건이 더 통과할 수는 있지만 상한은 대략 그만큼을 뜻한다"로 적어 두고
     * 받아들였다. <b>느슨함 자체는 맞았지만 크기를 우리가 정하지 않았다</b> — 상한 3에 두 칸을 쓴
     * 사용자가 여덟을 한꺼번에 밀어 넣자 열 건이 통과했고, 스레드를 늘리면 그만큼 더 통과한다.
     * 넘는 양이 클라이언트가 정하는 값이면 그것은 상한이 아니다. 그래서 실제로 깎는 자리는
     * {@link #saveIfRemaining}으로 옮겼고, 거기서는 초과가 <b>0</b>이다.
     */
    /**
     * 이 사용자의 지금 한도 구간. <b>구간을 아는 유일한 자리가 여기라서</b> 여기서 내준다 — 부르는
     * 쪽이 {@link QuotaPeriods}를 따로 주입받으면 같은 사용자에게 두 구현이 답할 수 있고, 그때
     * "초기화됐다고 했는데 여전히 막힘"이 난다.
     */
    public QuotaPeriod periodOf(UUID userId) {
        return periods.of(userId);
    }

    public boolean hasRemaining(UUID userId) {
        return used(userId) < monthlyLimit.of(userId);
    }

    /**
     * 잡을 남길 수 없는 자리에서 먼저 막을 때 쓴다. 저장까지 함께 하는 자리에서는
     * {@link #saveIfRemaining}을 쓴다 — 이쪽만으로는 검사와 저장 사이가 열려 있다.
     */
    public void requireRemaining(UUID userId) {
        if (!hasRemaining(userId)) {
            throw exhausted();
        }
    }

    /**
     * 한도가 남아 있을 때만 잡을 저장한다. 남지 않았으면 <b>아무것도 쓰지 않고</b> 빈 값이다.
     *
     * <p>모델을 새로 부르는 잡이 생기는 자리는 전부 이것을 지난다 — 처음 보낸 것, 다시 보낸 것,
     * 보관함에서 푼 것. 세는 것과 쓰는 것이 갈라져 있으면 세 자리 모두 같은 구멍을 갖는다.
     *
     * <p>붙잡아 둘지 402를 낼지는 부르는 쪽이 정한다. 여기서는 "자리가 있었는지"만 답한다.
     */
    public Optional<InterpretationJob> saveIfRemaining(UUID userId, InterpretationJob job) {
        QuotaPeriod period = periods.of(userId);
        return jobs.saveIfWithinQuota(job, monthlyLimit.of(userId), period.startsAt(), period.resetsAt());
    }

    /**
     * 메신저에서 읽은 메시지의 잡. 횟수는 세지 않지만 <b>한 달 AI 비용 예산</b>은 본다 — 사용자가 보낸 요청과 합쳐 이번 달
     * 쓴 비용에 이 요청의 최악 비용까지 더해 예산을 넘으면, 또는 이미 본 메시지면 빈 값이다. 빈 값은 그 메시지를 이번
     * 달에는 읽지 않는다는 뜻이다(쌓아 두면 다음 달 초에 몰려온다).
     */
    public Optional<InterpretationJob> saveReceivedIfWithinBudget(UUID userId, InterpretationJob job) {
        QuotaPeriod period = periods.of(userId);
        return jobs.saveReceivedIfWithinBudget(job, period.startsAt(), period.resetsAt(), budgets.of(userId));
    }

    /** 다 썼다고 알리는 예외. 402의 문장을 만드는 곳이 하나여야 화면마다 다른 말을 하지 않는다. */
    public PlanLimitExceededException exhausted() {
        return new PlanLimitExceededException(PlanLimit.MONTHLY_INTERPRETATION_LIMIT, exhaustedMessage());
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

    public int limit(UUID userId) {
        return monthlyLimit.of(userId);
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

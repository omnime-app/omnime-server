package com.jaeychoi.omnime.support.common;

/**
 * 무료 상한에 걸렸다.
 *
 * <p><b>429가 아니다.</b> 429는 "짧은 시간에 너무 많이 보냈다"는 뜻이고 잠시 뒤 같은 요청이 통한다는
 * 약속이 붙어 있다. 여기서 막히는 것은 속도가 아니라 <b>자격</b>이다 — 연동 개수는 기다린다고 풀리지
 * 않고, 변환 횟수도 다음 달까지는 그대로다. 429는 앞으로 진짜 속도 제한이 생길 때를 위해 비워 둔다.
 *
 * <p>대신 402다. 무료 한도를 다 썼고 <b>구독이 그것을 푼다</b>는 것이 이 응답의 뜻이다.
 *
 * <p>{@link #limit()}을 함께 싣는 이유는 사용자가 할 일이 갈리기 때문이다. 연동은 하나를 빼거나
 * 구독해야 하고, 변환은 다음 달을 기다리거나 구독해야 한다 — 상태 코드 하나로는 그 둘을 가를 수 없다.
 */
public class PlanLimitExceededException extends DomainException {

    private final transient PlanLimit limit;

    public PlanLimitExceededException(PlanLimit limit, String message) {
        super(message);
        this.limit = limit;
    }

    public PlanLimit limit() {
        return limit;
    }
}

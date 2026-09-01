package com.jaeychoi.omnime.domain.interpretation.job;

/**
 * 요청이 빈손으로 끝난 이유. <b>사용자에게 무엇을 고쳐 말하라고 안내할 근거다.</b>
 *
 * <p>가르는 기준은 "사용자가 다르게 할 일이 있는가"이지 원인의 종류가 아니다. 같은 안내로 끝나는
 * 것을 굳이 나누면 문구만 늘고 사용자가 읽을 것이 늘어난다.
 *
 * <p><b>문구는 여기서 만들지 않는다.</b> 서버가 한국어 문장을 내려보내면 배포 없이 못 고치고, 화면의
 * 톤과 길이 제약은 클라이언트에 있다. 서버는 사실만 코드로 준다.
 */
public enum InterpretationFailureReason {

    /** 모델이 일정을 하나도 읽어 내지 못했다. 입력이 일정 얘기가 아니었을 가능성이 크다. */
    NOT_SCHEDULE_TALK,

    /**
     * 일정은 읽었는데 <b>시작 시각을 풀지 못해</b> 전부 버려졌다.
     *
     * <p>지시문이 {@code Never guess a date. Drop an event whose start you cannot resolve.}로 못박고
     * 있어 시각을 못 읽으면 그 건이 조용히 사라진다. 실제로 흔한 실패인데 "찾지 못했어요"로만 말하면
     * 사용자는 무엇을 고쳐 말해야 할지 알 수 없다 — 여기서 갈라야 "언제인지 알려주세요"가 나온다.
     */
    TIME_UNRESOLVED,

    /** 제공자 오류나 응답 파싱 실패. 사용자가 고칠 것이 없고 잠시 뒤 다시 보내는 것이 유일한 길이다. */
    PROVIDER_FAILED
}

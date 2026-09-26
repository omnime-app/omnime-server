package com.jaeychoi.omnime.support.common;

/**
 * 무료 사용자가 걸릴 수 있는 상한. <b>도메인 하나가 소유하지 않는 개념이라 여기 있다</b> — 연동은
 * {@code domain:integration}이, 변환 횟수는 {@code domain:interpretation}이 세지만, 사용자에게는
 * "무료 한도"라는 한 가지 이야기다.
 *
 * <p>열린 문자열이 아니라 열거인 이유는 화면이 이 값으로 안내 문구를 고르기 때문이다 — 늘어날 때
 * 어디를 고쳐야 하는지가 이 파일 하나로 보인다.
 */
public enum PlanLimit {
    /** 연동 개수. <b>기다린다고 풀리지 않는다</b> — 하나를 빼거나 구독해야 한다. */
    INTEGRATION_LIMIT,
    /** 연동 하나가 고를 수 있는 대화방 수. <b>기다린다고 풀리지 않는다</b> — 방을 하나 빼거나 구독해야 한다. */
    INTEGRATION_ROOM_LIMIT,
    /** 이번 달 AI 일정 변환 횟수. 달이 바뀌면 스스로 풀린다. */
    MONTHLY_INTERPRETATION_LIMIT,
    /** 동시에 공유 중일 수 있는 일정 수. <b>기다린다고 풀리지 않는다</b> — 다른 일정의 공유를 멈춰야 한다. */
    SHARED_SCHEDULE_LIMIT,
    /** 일정 하나에 켜 둘 수 있는 초대 링크 수. 켜 둔 링크를 끄거나 끝나기를 기다리면 풀린다. */
    SHARE_LINK_LIMIT,
    /**
     * 요금제가 허락하지 않는 공유 옵션 — 체크만 가능 권한, 보여 줄 것 고르기, 끄기 전까지 켜 두는 링크. <b>기다린다고 풀리지
     * 않는다.</b> 앱은 허락된 옵션만 그리므로 대개 옛 화면이나 그 사이 요금제가 바뀐 때다.
     */
    SHARE_OPTION_LIMIT
}

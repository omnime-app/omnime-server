package com.jaeychoi.omnime.domain.notification;

/**
 * 이 알림이 어떤 갈래인지. 보내는 쪽의 어휘다.
 *
 * <p>갈래를 나눈 기준은 <b>사용자가 그 알림을 어떻게 만나는가</b>다. 내가 부르지 않았는데 오는 것과
 * 내가 기다리고 있던 결과는, 둘 다 "AI가 찾은 일정"이지만 꺼 두고 싶은 이유가 서로 다르다.
 *
 * <p>수신 설정 자체는 {@code domain:user}가 들고 있고 이 모듈은 그 모듈을 알지 못한다. 둘을 잇는
 * 일은 {@link PushRecipientPolicy} 구현이 하고, 그 구현은 {@code app:api}에 있다.
 */
public enum NotificationCategory {

    /** 사용자가 글·사진·공유로 직접 요청한 분석의 결과. */
    REQUESTED_ANALYSIS,

    /** 일정 시작 전 알림. */
    EVENT_REMINDER,

    /** 한도에 막혀 보관함에 들어간 요청과 한도 관련 알림. */
    HELD_REQUEST,

    /** 함께하는 챌린지 — 누가 했는지, 모두 해냈는지, 저녁에 아직 남았는지. */
    SHARED_CHALLENGE,

    /**
     * 모임 — 가입 신청과 그 결과, 들어옴·내보냄·모임장 넘김, 삭제·되살림, 곧 끝남, 그리고 모임에 연동한 메신저에서 찾은 일정. 메신저
     * 연동이 모임에 붙으며(2026-10-05) 옛 "연동 일정" 갈래는 지웠다.
     */
    TEAM,

    /**
     * 이벤트·혜택 등 광고성 정보.
     *
     * <p>다른 갈래와 달리 <b>수신 동의가 먼저다.</b> 나머지는 취향이라 스위치 하나로 끝나지만, 이것은
     * 동의가 없으면 스위치가 켜져 있어도 보낼 수 없다. 동의는 채널과 무관한 의사표시라
     * {@code notification_settings.marketing_agreed_at}에 따로 있고, 이 갈래는 그중 푸시로도 받을지를
     * 정한다.
     */
    MARKETING
}

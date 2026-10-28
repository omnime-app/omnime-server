package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 그 사용자가 아직 있는지. 없는 계정이거나 탈퇴한 계정이면 아니다. 정지된 계정도 아니다 — 단 하나의 예외는
 * {@link #existsEvenIfSuspended}다.
 *
 * <p>사용자는 {@code domain:user}의 것이고 이 모듈은 그 모듈을 알지 못한다. 엮는 일은
 * {@code app:api}가 한다 —— {@link PushRecipientPolicy}와 같은 이유의 포트다.
 *
 * <p><b>수신 설정과 같은 물음이 아니다.</b> 설정은 "받기로 해 두었는가"이고 이것은 "받을 사람이
 * 아직 있는가"다. 설정 쪽은 행이 없으면 받는 것으로 보는데, 탈퇴는 그 기본값이 정확히 틀리는
 * 자리다 —— 정리가 설정 행을 지우면 오히려 발송이 열린다. 두 판정을 한 곳에 합치면 그 함정이
 * 그대로 남는다.
 *
 * <p><b>정리만으로는 부족해서 있는 포트다.</b> 탈퇴 정리가 기기 토큰을 지워도, 탈퇴가 커밋되는
 * 순간에 이미 발송 중이던 잡은 그 사이를 지나간다. 그 창은 지우기로 막을 수 없고 보내기 직전의
 * 확인만이 막는다.
 */
public interface ActiveUserChecker {

    /** 살아 있으면 {@code true}. 발송처럼 조용히 그만두어야 하는 자리가 쓴다. */
    boolean isActive(UUID userId);

    /**
     * 살아 있지 않으면 예외를 던진다. 없는 계정과 탈퇴한 계정을 구분해서 알리지 않는다 —— 형제
     * 엔드포인트들이 같은 토큰에 404를 주는 규칙을 그대로 따른다.
     */
    void requireActive(UUID userId);

    /**
     * 정지는 보지 않고 없는 계정·탈퇴한 계정만 거른다. <b>정지된 사람에게도 가야 하는 단 하나의 발송</b>인 문의 답변 알림만
     * 쓴다({@link SendPushNotification#sendEvenIfSuspended}) — 정지 사유를 물은 사람이 답이 온 것을 알 길이 그것뿐이다(기획
     * 2026-10-28). 다른 자리는 {@link #isActive}를 쓴다.
     */
    boolean existsEvenIfSuspended(UUID userId);
}

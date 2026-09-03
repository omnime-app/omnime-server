package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 그 사용자가 이 갈래의 푸시를 지금 받기로 해 두었는지.
 *
 * <p>수신 설정({@code notification_settings})은 {@code domain:user}의 것이고 이 모듈은 그 모듈을 알지
 * 못한다. 엮는 일은 {@code app:api}가 한다 — {@code ScheduleCategoryChecker}와 같은 이유의 포트다.
 *
 * <p>갈래를 함께 받는 이유는 마스터 스위치 하나로는 답할 수 없기 때문이다. 일정 시작 알림만 받고
 * 제안은 그만 받겠다는 것이 실제로 있는 요구고, 그것을 여기서 구별하지 못하면 설정 화면이
 * 거짓말이 된다.
 */
public interface PushRecipientPolicy {

    boolean acceptsPush(UUID userId, NotificationCategory category);
}

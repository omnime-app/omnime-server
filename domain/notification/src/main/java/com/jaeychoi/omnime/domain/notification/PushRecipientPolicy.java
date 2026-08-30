package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

/**
 * 그 사용자가 지금 푸시를 받기로 해 두었는지.
 *
 * <p>수신 설정({@code notification_settings.push_enabled})은 {@code domain:user}의 것이고 이 모듈은 그
 * 모듈을 알지 못한다. 엮는 일은 {@code app:api}가 한다 — {@code ScheduleCategoryChecker}와 같은 이유의
 * 포트다.
 */
public interface PushRecipientPolicy {

    boolean acceptsPush(UUID userId);
}

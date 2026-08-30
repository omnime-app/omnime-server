package com.jaeychoi.omnime.domain.notification;

/**
 * 토큰이 발급된 푸시 환경.
 *
 * <p>APNs는 개발 빌드가 받은 토큰과 배포 빌드가 받은 토큰을 서로 다른 호스트로 받는다. 개발 토큰을
 * 운영 호스트로 보내면 {@code BadDeviceToken}만 돌아오고 기기에는 아무 일도 일어나지 않는다 — 오류가
 * 사용자에게도 개발자에게도 보이지 않아 원인을 찾기 어렵다. 그래서 환경을 토큰마다 기록한다.
 */
public enum PushEnvironment {
    SANDBOX,
    PRODUCTION
}
